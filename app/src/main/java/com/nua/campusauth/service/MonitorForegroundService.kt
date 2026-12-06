package com.nua.campusauth.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import com.nua.campusauth.MainActivity
import com.nua.campusauth.R
import com.nua.campusauth.data.CampusAuthRepository
import com.nua.campusauth.data.SettingsStore
import com.nua.campusauth.data.model.AppSettings
import com.nua.campusauth.data.model.AuthConfig
import com.nua.campusauth.data.model.LogLevel
import com.nua.campusauth.data.model.VpnMode
import com.nua.campusauth.data.profile.SchoolProfiles
import com.nua.campusauth.network.NetworkBinder
import com.nua.campusauth.shizuku.ShizukuHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 前台监控服务：监听 Wi-Fi 网络事件，连上校园网后自动触发认证。
 * 常驻通知显示当前状态，支持通知栏"立即认证"。
 *
 * 省电策略：
 * - 主动回连仅在「Wi-Fi 刚连上」「VPN 刚关闭」「亮屏」事件触发，最多重试 2 次，不常驻无限轮询。
 * - VPN 轮询（2s）与 Wi-Fi 轮询兜底（8s）在息屏期间全部暂停，仅依赖 NetworkCallback 被动回调；
 *   亮屏瞬间立即恢复并补检一次，降低被厂商 ROM 判定异常耗电而强杀的风险。
 */
class MonitorForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val repository by lazy { CampusAuthRepository(this) }

    private var connectivityManager: ConnectivityManager? = null
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    private var vpnCallback: ConnectivityManager.NetworkCallback? = null

    private var currentWifiNetwork: Network? = null
    private var currentIp: String? = null
    private var authJob: Job? = null
    private var lastAuthTrigger = 0L
    private var vpnActive = false
    private var reconnectJob: Job? = null
    private var vpnPollJob: Job? = null
    private var wifiPollJob: Job? = null
    private var portalCloseJob: Job? = null
    private var vpnActionJob: Job? = null
    // 轮询兜底用：当前连接周期是否已认证成功 / 是否凭证错误（凭证错误必须熔断，禁止重试）
    private var authedCurrentNetwork = false
    private var credentialFailed = false
    private var lastAuthAttemptAt = 0L
    private var authRetryCount = 0
    private var lastWifiConnectAt = 0L
    // 已判定为「非校园网」的 Network 实例，不再重复探测
    private val nonCampusNetworks = mutableSetOf<Network>()
    // 已确认无需认证（已认证成功或已带外网）的 Network 实例
    private var authedNetwork: Network? = null
    private var screenOn = true
    private var screenReceiver: BroadcastReceiver? = null
    private var wifiStateReceiver: BroadcastReceiver? = null

    // VPN 状态记忆：开 VPN 前 Wi-Fi 原本是否处于连接状态（由本 App 主动关掉的才恢复）
    private var wifiWasOnBeforeVpn = false
    // 动态记忆断网前连接的 Wi-Fi SSID（优先真实读取，未读到时回退用户所选运营商默认 SSID）
    private var lastConnectedSsid = ""

    override fun onCreate() {
        super.onCreate()
        lastConnectedSsid = settingsStore().getLastConnectedSsid()
        MonitorState.setServiceRunning(true)
        MonitorState.setStatus("运行中")
        startForeground(NOTIFICATION_ID, buildNotification("运行中"))
        startWifiMonitor()
        startVpnMonitor()
        startVpnPolling()
        startWifiPolling()
        registerScreenReceiver()
        registerWifiStateReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 通知栏点击"立即认证"
        if (intent?.action == ACTION_AUTH_NOW) {
            triggerAuth("通知栏手动认证")
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        unregisterWifiMonitor()
        unregisterVpnMonitor()
        unregisterScreenReceiver()
        unregisterWifiStateReceiver()
        authJob?.cancel()
        reconnectJob?.cancel()
        vpnPollJob?.cancel()
        wifiPollJob?.cancel()
        portalCloseJob?.cancel()
        vpnActionJob?.cancel()
        scope.cancel()
        MonitorState.setServiceRunning(false)
        MonitorState.setStatus("已停止")
        super.onDestroy()
    }

    // ---------- 息屏/亮屏监听（省电：息屏暂停 VPN 轮询） ----------

    private fun registerScreenReceiver() {
        screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        screenOn = false
                        MonitorState.addLog("省电", "息屏，暂停 VPN 与 Wi-Fi 轮询")
                        vpnPollJob?.cancel()
                        vpnPollJob = null
                        wifiPollJob?.cancel()
                        wifiPollJob = null
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        screenOn = true
                        MonitorState.addLog("省电", "亮屏，恢复轮询并立即补检")
                        startVpnPolling()
                        startWifiPolling()
                        // 亮屏后触发一次主动回连检查
                        scheduleWifiReconnect("亮屏检查")
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        // 解锁完成，再补一次回连检查（确保真正可用）
                        if (screenOn) scheduleWifiReconnect("解锁检查")
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenReceiver, filter)
    }

    private fun unregisterScreenReceiver() {
        try {
            screenReceiver?.let { unregisterReceiver(it) }
        } catch (_: Exception) {
        }
        screenReceiver = null
    }

    // ---------- Wi-Fi 状态广播（加速认证触发） ----------

    /**
     * vivo 等 ROM 上 NetworkCallback 会被框架强制加 FOREGROUND 限制而不触发，
     * 认证只能靠 8s 轮询兜底，连上后最多要等 8 秒。这里监听
     * NETWORK_STATE_CHANGED_ACTION，连上瞬间立即补检，覆盖 DHCP 完成时点。
     */
    private fun registerWifiStateReceiver() {
        wifiStateReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != WifiManager.NETWORK_STATE_CHANGED_ACTION) return
                scope.launch {
                    // 短窗口 3 连检：覆盖「已关联但 DHCP 未完成」的短暂空窗
                    repeat(3) { i ->
                        if (i > 0) delay(600L)
                        pollWifiOnce()
                    }
                }
            }
        }
        registerReceiver(wifiStateReceiver, IntentFilter(WifiManager.NETWORK_STATE_CHANGED_ACTION))
    }

    private fun unregisterWifiStateReceiver() {
        try {
            wifiStateReceiver?.let { unregisterReceiver(it) }
        } catch (_: Exception) {
        }
        wifiStateReceiver = null
    }

    // ---------- Wi-Fi 监听 ----------

    private fun startWifiMonitor() {
        connectivityManager = getSystemService(ConnectivityManager::class.java)
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            // 框架默认会给请求加 FOREGROUND（只匹配"当前正在使用的网络"）。
            // 校园网未认证时系统常把默认网络切到移动数据，Wi-Fi 就不再是前台网络，
            // 回调会彻底不触发 → 自动认证停摆。必须去掉这个限制。
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_FOREGROUND)
            .build()

        wifiCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                currentWifiNetwork = network
                lastWifiConnectAt = System.currentTimeMillis()
                authedCurrentNetwork = false
                credentialFailed = false
                authRetryCount = 0
                MonitorState.addLog("Wi-Fi 已连接", "检测到 Wi-Fi 网络")
                MonitorState.setStatus("准备认证")
                // 新连接周期：重置防抖窗口。
                // 否则「断开后 10 秒内重连」（切 AP / 本 App 开关 Wi-Fi / 系统自动回连）
                // 会被防抖拦掉不认证，此时系统 captive portal 检测必然先弹浏览器。
                lastAuthTrigger = 0L
                // 抢在系统 captive portal 检测之前先屏蔽弹窗（免定位模式）
                CaptivePortalController.onWifiConnecting(this@MonitorForegroundService)
                // 等待 DHCP 完成拿到 IP，由 onLinkPropertiesChanged 触发认证
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                if (network != currentWifiNetwork) return
                val ip = NetworkBinder.getIpv4(this@MonitorForegroundService, network)
                if (ip != null) {
                    currentIp = ip
                    MonitorState.setLocalIp(ip)
                    MonitorState.addLog("获取 IP", "本机 IPv4：$ip")
                    scope.launch(Dispatchers.IO) { updateLiveWifiSsid(network) }
                    scheduleAuth("Wi-Fi 就绪自动认证")
                    // 免定位模式异网秒恢复：连上 Wi-Fi 后检查是否校园网
                    CaptivePortalController.onWifiConnected(this@MonitorForegroundService)
                }
            }

            override fun onLost(network: Network) {
                if (network == currentWifiNetwork) {
                    currentWifiNetwork = null
                    currentIp = null
                    authedCurrentNetwork = false
                    credentialFailed = false
                    authRetryCount = 0
                    authedNetwork = null
                    nonCampusNetworks.clear()
                    MonitorState.setLocalIp(null)
                    MonitorState.setConnectedSsid(null)
                    MonitorState.setStatus("Wi-Fi 已断开")
                    MonitorState.addLog("Wi-Fi 已断开", "等待重新连接")
                    // 信号联动：断开校园网 → 免定位模式启动恢复倒计时
                    CaptivePortalController.onCampusDisconnected(this@MonitorForegroundService)
                    // 主动回连：事件驱动，最多重试 2 次（非无限轮询）
                    scheduleWifiReconnect("Wi-Fi 断开")
                }
            }
        }

        connectivityManager?.registerNetworkCallback(request, wifiCallback!!)
        MonitorState.addLog("网络检测", "已开启 Wi-Fi 连接状态检测")
    }

    private fun unregisterWifiMonitor() {
        try {
            wifiCallback?.let { connectivityManager?.unregisterNetworkCallback(it) }
        } catch (_: Exception) {
        }
        wifiCallback = null
    }

    // ---------- Wi-Fi 轮询兜底 ----------

    /**
     * 轮询兜底：NetworkCallback 在部分 ROM 上会漏事件（校园网未认证时系统把默认网络
     * 切到移动数据，Wi-Fi 不再是前台网络，回调可能完全不触发）。这里定期主动查一次。
     * 启动时立即跑一轮，亮屏恢复时同样立刻补检。
     */
    private fun startWifiPolling() {
        wifiPollJob?.cancel()
        wifiPollJob = scope.launch {
            while (true) {
                pollWifiOnce()
                delay(WIFI_POLL_MS)
            }
        }
    }

    /** 单次轮询检查：零权限过滤（VALIDATED + 网关 TCP 探测），避免在非校园网刷失败日志 */
    private fun pollWifiOnce() {
        if (vpnActive) return
        val network = NetworkBinder.getWifiNetwork(this) ?: return
        if (network in nonCampusNetworks) return
        if (authedNetwork == network) return

        // 1) 已经有外网（系统探测通过）→ 不需要认证
        val caps = connectivityManager?.getNetworkCapabilities(network)
        if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) {
            authedNetwork = network
            return
        }

        // 2) 回调漏了：补记连接状态
        if (currentWifiNetwork == null) {
            val ip = NetworkBinder.getIpv4(this, network) ?: return
            currentWifiNetwork = network
            currentIp = ip
            lastWifiConnectAt = System.currentTimeMillis()
            authedCurrentNetwork = false
            credentialFailed = false
            authRetryCount = 0
            MonitorState.setLocalIp(ip)
            MonitorState.addLog("轮询兜底", "Wi-Fi 已连接但回调未触发（IP $ip）")
            scope.launch(Dispatchers.IO) { updateLiveWifiSsid(network) }
        }

        // 3) 守卫：已认证 / 凭证错误熔断 / 重试次数 / 最小间隔
        if (authedCurrentNetwork || credentialFailed) return
        if (authRetryCount >= MAX_AUTH_RETRY) return
        if (System.currentTimeMillis() - lastAuthAttemptAt < AUTH_RETRY_MS) return

        // 4) 网关可达性探测：不可达时再核对一次已知校园网 SSID（覆盖分校区网关 IP 不同的情况）
        if (!isGatewayReachable(network)) {
            val config = loadConfig()
            val profile = SchoolProfiles.byId(config.schoolId)
            val liveSsid = MonitorState.connectedSsid.value ?: resolveCurrentWifiSsid(network)
            val isKnownCampus = profile.matchesSsid(liveSsid) ||
                loadSettings().campusSsid.let { it.isNotBlank() && it.equals(liveSsid, ignoreCase = true) }
            if (!isKnownCampus) {
                nonCampusNetworks.add(network)
                MonitorState.addLog("轮询兜底", "网关不可达，判定为非校园网，跳过认证")
                return
            }
        }

        authRetryCount++
        triggerAuth(if (authRetryCount == 1) "轮询兜底自动认证" else "轮询重试认证")
    }

    /** 用 Wi-Fi 网卡对网关做一次短超时 TCP 探测，判断当前网络是否可能为校园网 */
    private fun isGatewayReachable(network: Network): Boolean {
        val config = loadConfig()
        val port = config.gatewayPort.toIntOrNull() ?: return true  // 端口配置异常时不拦截
        return try {
            val socket = network.socketFactory.createSocket()
            socket.connect(java.net.InetSocketAddress(config.gatewayHost, port), GATEWAY_PROBE_TIMEOUT_MS)
            socket.close()
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * 认证成功后把系统自动弹出的认证页关掉（无感增强能力，授权即启用）。
     *
     * 严格限制：只对确认为系统认证页的窗口动手，绝不对用户正在使用的普通浏览器
     * 发返回键或强杀。vivo 上只移除带 AUTHENTICATION action 的系统认证任务。
     *
     * 认证成功瞬间系统认证页可能还没抢到前台，这里做短窗口复查（0 / 700 / 1500ms）。
     */
    private fun closePortalPageIfNeeded() {
        val settings = loadSettings()
        if (!settings.autoClosePortalEnabled || !ShizukuHelper.hasPermission()) return
        if (System.currentTimeMillis() - lastWifiConnectAt > PORTAL_CLOSE_WINDOW_MS) return

        portalCloseJob?.cancel()
        portalCloseJob = scope.launch {
            repeat(3) { attempt ->
                if (attempt > 0) delay(PORTAL_RECHECK_DELAYS[attempt])
                if (tryClosePortalPageOnce()) return@launch
            }
        }
    }

    /** 单次关闭尝试：vivo 认证任务移除 → 标准 captiveportallogin force-stop */
    private fun tryClosePortalPageOnce(): Boolean {
        // 1) vivo：只关带 AUTHENTICATION action 的浏览器认证任务（不动正常浏览）
        if (closeVivoAuthTaskIfPresent()) return true
        // 2) 标准 Android CaptivePortalLogin
        return closeCaptivePortalLoginIfPresent()
    }

    private fun closeVivoAuthTaskIfPresent(): Boolean {
        val focus = ShizukuHelper.exec("dumpsys window | grep mCurrentFocus") ?: ""
        val focusIsVivo = focus.contains("com.vivo.browser", ignoreCase = true)

        val recents = ShizukuHelper.exec("dumpsys activity recents") ?: return false
        val blocks = recents.split(Regex("""\* Recent #\d+"""))
        for (block in blocks) {
            if (!block.contains("AUTHENTICATION")) continue
            if (!block.contains("com.vivo.browser")) continue
            val taskId = Regex("""taskId=(\d+)""").find(block)?.groupValues?.get(1) ?: continue
            val onScreen = block.contains("isPerceptible=true") ||
                block.contains("mHasBeenVisible=true") || focusIsVivo
            if (!onScreen) continue
            ShizukuHelper.exec("cmd activity stack remove $taskId")
            MonitorState.addLog("关闭认证页", "已关闭 vivo 系统认证页（任务 $taskId）")
            return true
        }
        return false
    }

    private fun closeCaptivePortalLoginIfPresent(): Boolean {
        val focus = ShizukuHelper.exec("dumpsys window | grep mCurrentFocus") ?: return false
        // 形如：mCurrentFocus=Window{xxx u0 com.android.captiveportallogin/.CaptivePortalLoginActivity type=1}
        val matched = Regex("u0 ([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)").find(focus) ?: return false
        val pkg = matched.groupValues[1]
        val activity = matched.groupValues[2]
        if (pkg == packageName) return false

        val isPortalPage = pkg.contains("captiveportallogin", ignoreCase = true) ||
            activity.contains("CaptivePortal", ignoreCase = true)
        if (!isPortalPage) return false

        ShizukuHelper.exec("am force-stop $pkg")
        MonitorState.addLog("关闭认证页", "已关闭系统认证页（$pkg）")
        return true
    }

    // ---------- VPN 监听（NetworkCallback + 轮询双重保险） ----------

    private fun startVpnMonitor() {
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .build()

        vpnCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onVpnStateChanged(true)
            }

            override fun onLost(network: Network) {
                onVpnStateChanged(false)
            }
        }

        connectivityManager?.registerNetworkCallback(request, vpnCallback!!)
        MonitorState.addLog("网络检测", "已开启 VPN 状态检测")
    }

    /** 主动轮询：每 2 秒检查一次 VPN 状态，覆盖 NetworkCallback 漏检的情况 */
    private fun startVpnPolling() {
        vpnPollJob?.cancel()
        vpnPollJob = scope.launch {
            while (true) {
                val active = NetworkBinder.isVpnActive(this@MonitorForegroundService)
                onVpnStateChanged(active)
                delay(VPN_POLL_MS)
            }
        }
    }

    /** VPN 状态统一处理（带去重，且串行切到 IO 协程避免阻塞网络回调线程） */
    private fun onVpnStateChanged(active: Boolean) {
        if (active == vpnActive) return
        vpnActive = active
        val previousJob = vpnActionJob
        vpnActionJob = scope.launch(Dispatchers.IO) {
            previousJob?.join()
            if (active) {
                MonitorState.addLog("VPN 已开启", "检测到 VPN 连接")
                handleVpnOn()
            } else {
                MonitorState.addLog("VPN 已关闭", "VPN 连接已断开")
                handleVpnOff()
            }
        }
    }

    private fun unregisterVpnMonitor() {
        try {
            vpnCallback?.let { connectivityManager?.unregisterNetworkCallback(it) }
        } catch (_: Exception) {
        }
        vpnCallback = null
    }

    /** VPN 开启时：记忆当前连接的 Wi-Fi SSID 并断开 Wi-Fi */
    private fun handleVpnOn() {
        val settings = loadSettings()
        if (!settings.vpnDisconnectEnabled) return

        // 记录开 VPN 前 Wi-Fi 是否处于「已连接」状态（用于关 VPN 时决定是否恢复）。
        // 必须按"是否连着网络"判断，不能只看 Wi-Fi 开关：纯流量下开 VPN 时 Wi-Fi 开关
        // 可能本来就是开的，关闭 VPN 后不该误把它当作"被我断掉的"去回连。
        val wifiNet = currentWifiNetwork ?: NetworkBinder.getWifiNetwork(this@MonitorForegroundService)
        wifiWasOnBeforeVpn = wifiNet != null
        if (wifiWasOnBeforeVpn) {
            val detectedSsid = resolveCurrentWifiSsid(wifiNet)
                ?.takeIf { it.isNotBlank() }
            if (detectedSsid != null) {
                lastConnectedSsid = detectedSsid
                settingsStore().setLastConnectedSsid(detectedSsid)
                MonitorState.addLog("VPN 断网", "已记录断网前 Wi-Fi：$detectedSsid")
            } else {
                // 不把预设兜底名写进记忆，避免把教学楼等默认名当成真实宿舍 Wi-Fi 覆写记忆
                MonitorState.addLog("VPN 断网", "未获取到当前 SSID，稍后将自动识别附近校园网")
            }
        }

        if (isAutoVpnModeAvailable(settings)) {
            val ok = ShizukuHelper.disableWifi()
            MonitorState.addLog(
                "VPN 断网",
                if (ok) "已自动关闭 Wi-Fi" else "关闭 Wi-Fi 失败"
            )
            if (!ok) wifiWasOnBeforeVpn = false  // 关闭失败就不记忆，避免误恢复
        } else {
            // 提醒模式：发通知提醒用户手动断开 Wi-Fi
            MonitorState.addLog("VPN 断网", "提醒模式：请手动断开 Wi-Fi")
            if (settings.preferredVpnMode == VpnMode.AUTO) {
                MonitorState.addLog("临时回退", "无感增强未运行，本次按提醒模式处理")
            }
            openWifiPanel()
        }
    }

    /** VPN 关闭时：自动模式静默恢复 Wi-Fi；提醒模式发通知提醒手动恢复 */
    private fun handleVpnOff() {
        val settings = loadSettings()
        if (!settings.vpnRestoreEnabled) return

        // 提醒模式（无感增强不可用）：只能发通知提醒，无法静默操作
        if (!isAutoVpnModeAvailable(settings)) {
            if (wifiWasOnBeforeVpn) {
                wifiWasOnBeforeVpn = false
                showWifiRestoreNotification()
            }
            return
        }

        // 状态记忆：只有开 VPN 前 Wi-Fi 原本是连着的（由本 App 主动关掉的），才恢复
        if (!wifiWasOnBeforeVpn) {
            MonitorState.addLog("VPN 恢复", "开 VPN 前 Wi-Fi 未连接，跳过恢复（不擅自开 Wi-Fi）")
            wifiWasOnBeforeVpn = false
            return
        }
        wifiWasOnBeforeVpn = false

        val ok = ShizukuHelper.enableWifi()
        MonitorState.addLog("VPN 恢复", if (ok) "已自动开启 Wi-Fi" else "开启 Wi-Fi 失败")
        if (!ok) return

        // 事件驱动的主动回连（最多 2 次重试），不再常驻轮询
        scheduleWifiReconnect("VPN 关闭")
    }

    /** 提醒模式下关 VPN 后，发通知提醒用户可手动重新开启 Wi-Fi */
    private fun showWifiRestoreNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        val wifiSettingsIntent = Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(
            this,
            WIFI_REMINDER_NOTIFICATION_ID,
            wifiSettingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, REMINDER_CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("VPN 已关闭，可重新连接 Wi-Fi")
            .setContentText("点击前往 Wi-Fi 设置重新连接校园网")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(Notification.PRIORITY_HIGH)
            .build()
        nm.notify(WIFI_REMINDER_NOTIFICATION_ID, notification)
        MonitorState.addLog("VPN 恢复", "已发通知提醒手动恢复 Wi-Fi")
    }

    private fun openWifiPanel() {
        // vivo 等国产 ROM 上 Settings.Panel.ACTION_WIFI 不可靠（不抛异常但也不弹面板），
        // 且 Android 10+ 后台启动 Activity 受限。统一改为发高优先级通知，点击直达 Wi-Fi 设置。
        showWifiReminderNotification()
    }

    /** 提醒模式（无 Shizuku）下发高优先级通知，引导用户手动关闭 Wi-Fi */
    private fun showWifiReminderNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        // 点击跳转到系统 Wi-Fi 设置页（ACTION_WIFI_SETTINGS 全 ROM 通用，比 Settings.Panel 稳定）
        val wifiSettingsIntent = Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(
            this,
            WIFI_REMINDER_NOTIFICATION_ID,
            wifiSettingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, REMINDER_CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("VPN 已开启，请关闭 Wi-Fi")
            .setContentText("点击前往 Wi-Fi 设置手动断开，避免流量走校园网")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(Notification.PRIORITY_HIGH)
            .build()
        nm.notify(WIFI_REMINDER_NOTIFICATION_ID, notification)
        MonitorState.addLog("VPN 断网", "已发通知提醒手动关闭 Wi-Fi")
    }

    /**
     * 事件驱动的主动回连：仅在特定事件后触发，最多重试 2 次（间隔 3~5 秒），
     * 不再常驻无限轮询，避免离校后纯流量下反复通过 Shizuku 触发 connect-network 耗电。
     */
    private fun scheduleWifiReconnect(reason: String) {
        val settings = loadSettings()
        if (!isAutoVpnModeAvailable(settings)) return
        val config = loadConfig()
        val hasAnyCandidate = settings.campusSsid.isNotBlank() ||
            lastConnectedSsid.isNotBlank() ||
            settingsStore().getLastConnectedSsid().isNotBlank() ||
            SchoolProfiles.byId(config.schoolId).let { it.presetSsids.isNotEmpty() || it.ssidPrefixes.isNotEmpty() }
        if (!hasAnyCandidate) return
        // VPN 开启时不要回连 Wi-Fi（避免刚断又连）
        if (vpnActive) return

        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            // 最多重试 2 次：优先从当前周围扫描到的已知校园网中选（兼容教学楼与不同宿舍动态切换）
            repeat(2) { attempt ->
                if (attempt == 0) {
                    ShizukuHelper.startWifiScan()
                }
                delay(if (attempt == 0) 2500 else 4000)
                if (currentWifiNetwork != null || vpnActive) return@launch

                val latestSettings = loadSettings()
                val latestConfig = loadConfig()
                val target = resolveReconnectTarget(latestSettings, latestConfig)
                    ?: return@launch
                MonitorState.addLog(
                    "主动回连",
                    "$reason：第 ${attempt + 1} 次尝试连接 ${target.first}",
                )
                val ok = if (target.second) {
                    ShizukuHelper.connectWifi(target.first)
                } else {
                    // 已保存且为 WPA2/WPA3 等加密网络时，不覆写为 open，触发系统扫描自动回连
                    ShizukuHelper.startWifiScan()
                }
                MonitorState.addLog(
                    "主动回连",
                    when {
                        !target.second -> "检测到已保存加密网络 ${target.first}，已触发自动连接"
                        ok -> "已发起连接 ${target.first}"
                        else -> "连接 ${target.first} 失败"
                    },
                )
                delay(1500)
            }
        }
    }

    /**
     * 智能解析当前应回连的目标 `(ssid, isOpenOrUnencrypted)`：
     * 1. 若扫描结果里存在候选网络（用户配置宿舍 > 最近记忆 > 手机已保存同校前缀网 > 教学楼/运营商默认），
     *    优先选当前物理环境真的搜得到的那个，避免在宿舍误连教学楼 `CUZ-STU`。
     * 2. 若扫描列表暂空，依次按 用户配置 > 最近记忆 > 已保存开放校园网 > 模板默认 回退。
     */
    private fun resolveReconnectTarget(settings: AppSettings, config: AuthConfig): Pair<String, Boolean>? {
        val profile = SchoolProfiles.byId(config.schoolId)
        val exactSeeds = buildList {
            if (settings.campusSsid.isNotBlank()) add(settings.campusSsid.trim())
            if (lastConnectedSsid.isNotBlank()) add(lastConnectedSsid.trim())
            val stored = settingsStore().getLastConnectedSsid().trim()
            if (stored.isNotBlank()) add(stored)
            addAll(profile.presetSsids)
        }.distinctBy { it.lowercase() }

        val savedNetworks = ShizukuHelper.listMatchingSavedNetworks(exactSeeds, profile.ssidPrefixes)
        val candidates = buildList {
            addAll(exactSeeds)
            savedNetworks.forEach { add(it.ssid) }
        }.distinctBy { it.lowercase() }

        if (candidates.isEmpty()) return null

        val visibleSsids = ShizukuHelper.listVisibleSsids()
        val chosenSsid = if (visibleSsids.isNotEmpty()) {
            candidates.firstOrNull { cand ->
                visibleSsids.any { it.equals(cand, ignoreCase = true) }
            } ?: visibleSsids.firstOrNull { profile.matchesSsid(it) }
        } else {
            null
        } ?: candidates.firstOrNull { cand ->
            // 扫描为空时：优先用户明确配置或真实记忆，再选已保存的本校园网，最后模板默认
            cand.equals(settings.campusSsid.trim(), ignoreCase = true) ||
                cand.equals(lastConnectedSsid.trim(), ignoreCase = true) ||
                savedNetworks.any { it.ssid.equals(cand, ignoreCase = true) }
        } ?: resolveFallbackSsid(settings, config).ifBlank { null }
            ?: return null

        val savedInfo = savedNetworks.firstOrNull { it.ssid.equals(chosenSsid, ignoreCase = true) }
        val isOpen = savedInfo?.isOpen ?: true
        return chosenSsid to isOpen
    }

    private fun updateLiveWifiSsid(network: Network?) {
        val ssid = resolveCurrentWifiSsid(network)
        if (!ssid.isNullOrBlank()) {
            MonitorState.setConnectedSsid(ssid)
            if (!vpnActive) {
                lastConnectedSsid = ssid
                settingsStore().setLastConnectedSsid(ssid)
            }
        }
    }

    private fun resolveCurrentWifiSsid(network: Network?): String? {
        if (ShizukuHelper.hasPermission()) {
            val fromShizuku = ShizukuHelper.getCurrentSsid()
            if (!fromShizuku.isNullOrBlank()) return fromShizuku
        }
        return NetworkBinder.getWifiSsid(this, network)
    }

    private fun resolveFallbackSsid(settings: AppSettings, config: AuthConfig): String {
        val ispDefault = SchoolProfiles.byId(config.schoolId).defaultSsidForCarrier(config.carrier)
        return settings.campusSsid.trim().ifBlank { ispDefault }
    }

    private fun settingsStore(): SettingsStore =
        (application as com.nua.campusauth.CampusAuthApp).settingsStore

    private fun loadSettings(): AppSettings = settingsStore().load()

    /**
     * 自动模式当前是否真正可用：用户偏好为自动模式，且无感增强（Shizuku）运行并已授权。
     *
     * 偏好与可用性分开判断：手机重启后 Shizuku 需重新启动，此时运行期临时回退为提醒模式，
     * 但不覆写用户偏好，待无感增强恢复后自动回到自动模式。
     */
    private fun isAutoVpnModeAvailable(settings: AppSettings): Boolean =
        settings.preferredVpnMode == VpnMode.AUTO && ShizukuHelper.hasPermission()

    // ---------- 认证触发（含防抖） ----------

    private fun scheduleAuth(reason: String) {
        // 防抖：同一连接周期内 10 秒内不重复触发
        val now = System.currentTimeMillis()
        if (now - lastAuthTrigger < DEBOUNCE_MS) {
            MonitorState.addLog("防抖", "10 秒内已认证过，跳过")
            return
        }
        lastAuthTrigger = now
        triggerAuth(reason)
    }

    private fun triggerAuth(reason: String) {
        val config = loadConfig()
        if (config.account.isBlank() || config.password.isBlank()) {
            MonitorState.addLog("自动认证跳过", "未配置账号密码，请在 App 内填写", LogLevel.ERROR)
            MonitorState.setStatus("待配置")
            return
        }
        // VPN 开启时 Wi-Fi 通常已被断开，此时绑定 Wi-Fi 网卡会 EPERM，直接跳过
        if (vpnActive) {
            MonitorState.addLog("自动认证跳过", "VPN 开启中，跳过认证", LogLevel.ERROR)
            return
        }
        if (currentWifiNetwork == null) {
            MonitorState.addLog("自动认证跳过", "当前未连接 Wi-Fi", LogLevel.ERROR)
            return
        }

        // 取消上一次未完成的认证
        authJob?.cancel()
        lastAuthAttemptAt = System.currentTimeMillis()
        authJob = scope.launch {
            MonitorState.addLog(reason, "开始认证，账号：${config.account}")
            MonitorState.setStatus("认证中…")
            updateNotification("认证中…")

            val result = repository.authenticate(config) { action, message ->
                MonitorState.addLog(action, message)
            }

            when {
                result.success -> {
                    // 状态大字只放状态词，IP 由下方网络摘要行展示，
                    // 否则 46sp 大字里带上 IP 会换行成两行。
                    MonitorState.setStatus("已认证")
                    authedCurrentNetwork = true
                    authedNetwork = currentWifiNetwork
                    MonitorState.addLog("认证成功", result.displayMessage, LogLevel.SUCCESS)
                    updateNotification("已认证${currentIp?.let { " $it" } ?: ""}")
                    // 信号联动：认证成功 → 免定位模式屏蔽系统弹窗
                    CaptivePortalController.onAuthSuccess(this@MonitorForegroundService)
                    // 无感增强：把系统已经弹出来的认证页关掉
                    closePortalPageIfNeeded()
                }
                result.credentialError -> {
                    credentialFailed = true
                    MonitorState.setStatus("凭证错误")
                    MonitorState.addLog("凭证错误·已停止", result.message, LogLevel.ERROR)
                    updateNotification("凭证错误，请检查账号密码")
                }
                else -> {
                    MonitorState.setStatus("认证失败")
                    MonitorState.addLog("认证失败", result.message, LogLevel.ERROR)
                    updateNotification("认证失败")
                }
            }
        }
    }

    private fun loadConfig(): AuthConfig {
        val store = (application as com.nua.campusauth.CampusAuthApp).configStore
        return store.load()
    }

    // ---------- 通知 ----------

    private fun buildNotification(statusText: String): Notification {
        createChannel()
        val contentIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val authIntent = PendingIntent.getService(
            this, 1,
            Intent(this, MonitorForegroundService::class.java).setAction(ACTION_AUTH_NOW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("静连")
            .setContentText(statusText)
            .setContentIntent(contentIntent)
            .addAction(0, "立即认证", authIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(statusText: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(statusText))
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val stealth = loadSettings().stealthMode
            // 前台服务常驻通知：无感模式用 MIN（完全不显示），否则 LOW（静默但可见）
            val monitorChannel = NotificationChannel(
                CHANNEL_ID,
                "静连运行状态",
                if (stealth) NotificationManager.IMPORTANCE_MIN
                else NotificationManager.IMPORTANCE_LOW,
            )
            nm.createNotificationChannel(monitorChannel)
            // VPN 断网/恢复提醒：高优先级，弹横幅引起注意
            val reminderChannel = NotificationChannel(
                REMINDER_CHANNEL_ID,
                "VPN 断网提醒",
                NotificationManager.IMPORTANCE_HIGH,
            )
            reminderChannel.description = "提醒模式下 VPN 开启/关闭时的 Wi-Fi 操作提醒"
            nm.createNotificationChannel(reminderChannel)
        }
    }

    companion object {
        const val ACTION_AUTH_NOW = "com.nua.campusauth.AUTH_NOW"
        private const val CHANNEL_ID = "campus_auth_monitor"
        private const val REMINDER_CHANNEL_ID = "campus_auth_reminder"
        private const val NOTIFICATION_ID = 1001
        private const val WIFI_REMINDER_NOTIFICATION_ID = 1002
        private const val DEBOUNCE_MS = 10_000L
        private const val VPN_POLL_MS = 2_000L
        private const val WIFI_POLL_MS = 8_000L
        private const val AUTH_RETRY_MS = 30_000L
        private const val MAX_AUTH_RETRY = 3
        private const val PORTAL_CLOSE_WINDOW_MS = 20_000L
        private const val GATEWAY_PROBE_TIMEOUT_MS = 300
        private val PORTAL_RECHECK_DELAYS = longArrayOf(0L, 700L, 1500L)

        fun start(context: Context) {
            val intent = Intent(context, MonitorForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MonitorForegroundService::class.java))
        }
    }
}
