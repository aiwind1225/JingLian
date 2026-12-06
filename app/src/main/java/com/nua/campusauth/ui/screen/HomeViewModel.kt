package com.nua.campusauth.ui.screen

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nua.campusauth.data.CampusAuthRepository
import com.nua.campusauth.data.model.AuthConfig
import com.nua.campusauth.data.model.LogLevel
import com.nua.campusauth.data.model.VpnMode
import com.nua.campusauth.data.profile.SchoolProfiles
import com.nua.campusauth.network.InstallLaunchResult
import com.nua.campusauth.network.UpdateCheckState
import com.nua.campusauth.network.UpdateChecker
import com.nua.campusauth.network.UpdateDownloadState
import com.nua.campusauth.service.CaptivePortalController
import com.nua.campusauth.service.MonitorForegroundService
import com.nua.campusauth.service.MonitorState
import com.nua.campusauth.shizuku.ShizukuHelper
import com.nua.campusauth.ui.theme.ThemeMode
import com.nua.campusauth.util.KeepAliveHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import rikka.shizuku.Shizuku
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val account: String = "",
    val carrier: String = "@njxy",
    val password: String = "",
    val autoAuthEnabled: Boolean = true,
    val vpnDisconnectEnabled: Boolean = true,
    val vpnRestoreEnabled: Boolean = true,
    val preferredVpnMode: VpnMode = VpnMode.NOTIFY,  // 用户偏好（自动模式需无感增强）
    val autoClosePortalEnabled: Boolean = true,      // 认证后自动关闭系统认证页
    val captiveMode: Int = 0,           // 屏蔽系统认证弹窗：0关闭 1开启
    val campusSsid: String = SchoolProfiles.default.defaultSsidForCarrier("@njxy"),
    val shizukuRunning: Boolean = false,
    val shizukuGranted: Boolean = false,
    val shizukuInstalled: Boolean = false,
    // 当前系统是否支持通过 settings 修改 captive_portal_mode（部分高版本 ROM 已移除该键）
    val captivePortalSupported: Boolean = true,
    val stealthMode: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    // 首次启动引导
    val onboardingCompleted: Boolean = true,
    // 后台保活状态
    val batteryIgnored: Boolean = false,
    val notificationGranted: Boolean = true,
    // 卸载前还原
    val restoring: Boolean = false,
    val restored: Boolean = false,
    // 高级网关配置（多高校兼容）
    val gatewayHost: String = SchoolProfiles.default.gatewayHost,
    val gatewayPort: String = SchoolProfiles.default.gatewayPort,
    val loginPath: String = SchoolProfiles.default.loginPath,
    val referer: String = SchoolProfiles.default.referer,
    val callback: String = SchoolProfiles.default.callback,
    val accountPrefix: String = SchoolProfiles.default.accountPrefix,
    val wlanAcName: String = SchoolProfiles.default.wlanAcName,
    val jsVersion: String = SchoolProfiles.default.jsVersion,
    val terminalType: String = SchoolProfiles.default.terminalType,
    val schoolId: String = SchoolProfiles.default.schoolId,
    val srunAcId: String = SchoolProfiles.default.srunAcId,
    // 应用内更新检查、推送弹窗与下载安装状态
    val autoCheckUpdate: Boolean = true,
    val updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    val showUpdateDialog: Boolean = false,
    val updateDownloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val updateInstallNeedsPermission: Boolean = false,
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as com.nua.campusauth.CampusAuthApp
    private val configStore = app.configStore
    private val settingsStore = app.settingsStore
    private val repository = CampusAuthRepository(application)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** 用户点过置灰的「自动模式」，等待授权完成后自动切换 */
    private var pendingAutoMode = false
    private var updateDownloadJob: Job? = null

    // 共享状态（日志/状态/本地IP/实时SSID），来自前台服务
    val monitorLogs = MonitorState.logs
    val monitorStatus = MonitorState.status
    val monitorLocalIp = MonitorState.localIp
    val monitorConnectedSsid = MonitorState.connectedSsid
    val serviceRunning = MonitorState.serviceRunning

    init {
        // 从加密存储加载账号配置
        val saved = configStore.load()
        // 从普通存储加载自动化设置
        val settings = settingsStore.load()
        _uiState.update {
            it.copy(
                account = saved.account,
                carrier = saved.carrier,
                password = saved.password,
                autoAuthEnabled = settings.autoAuthEnabled,
                vpnDisconnectEnabled = settings.vpnDisconnectEnabled,
                vpnRestoreEnabled = settings.vpnRestoreEnabled,
                preferredVpnMode = settings.preferredVpnMode,
                autoClosePortalEnabled = settings.autoClosePortalEnabled,
                captiveMode = settings.captiveMode,
                campusSsid = settings.campusSsid,
                gatewayHost = saved.gatewayHost,
                gatewayPort = saved.gatewayPort,
                loginPath = saved.loginPath,
                referer = saved.referer,
                callback = saved.callback,
                accountPrefix = saved.accountPrefix,
                wlanAcName = saved.wlanAcName,
                jsVersion = saved.jsVersion,
                terminalType = saved.terminalType,
                schoolId = saved.schoolId,
                srunAcId = saved.srunAcId,
                stealthMode = settings.stealthMode,
                autoCheckUpdate = settings.autoCheckUpdate,
                themeMode = app.themeStore.load(),
                onboardingCompleted = app.onboardingStore.isCompleted(),
            )
        }
        refreshShizukuState()
        refreshKeepAliveState()
        // 恢复屏蔽弹窗模式到控制器
        CaptivePortalController.setMode(getApplication(), settings.captiveMode)
        // 监听 Shizuku binder 变化（服务端启动/停止）
        Shizuku.addBinderReceivedListenerSticky {
            refreshShizukuState()
        }
        // 监听授权结果
        Shizuku.addRequestPermissionResultListener { _, _ ->
            refreshShizukuState()
        }
        // 启动时每日静默检查一次新版本（已完成引导且开启自动检查更新时）
        if (app.onboardingStore.isCompleted() && settings.autoCheckUpdate) {
            maybeAutoCheckUpdate()
        }
    }

    fun refreshShizukuState() {
        val running = ShizukuHelper.isRunning()
        val granted = ShizukuHelper.hasPermission()
        _uiState.update {
            it.copy(
                shizukuRunning = running,
                shizukuGranted = granted,
                shizukuInstalled = ShizukuHelper.isInstalled(getApplication()),
                // 仅在 Shizuku 已授权时探测才有意义
                captivePortalSupported = granted && CaptivePortalController.isSupported(),
            )
        }
        // 用户点过置灰的「自动模式」→ 引导页完成授权后自动选中自动模式
        if (pendingAutoMode && running && granted) {
            pendingAutoMode = false
            if (_uiState.value.preferredVpnMode != VpnMode.AUTO) {
                _uiState.update { it.copy(preferredVpnMode = VpnMode.AUTO) }
                persistSettings()
                MonitorState.addLog("VPN 联动", "无感增强已就绪，已切换为自动模式")
            }
        }
        // vivo：授权就绪后立即从源头屏蔽系统认证弹窗（阻止 vivo 浏览器自动拉起认证页）
        if (granted) {
            CaptivePortalController.applyVivoPortalBlock(getApplication())
        }
    }

    /**
     * 用户点击了置灰的「自动模式（推荐）」：不改变选中态，记下意愿并交由 UI 弹出激活引导。
     * 授权完成后 refreshShizukuState() 会自动把模式切到自动模式。
     */
    fun requestAutoMode() {
        pendingAutoMode = true
        refreshShizukuState()
    }

    fun requestShizukuPermission() {
        ShizukuHelper.requestPermission()
        refreshShizukuState()
    }

    /** 完成首次引导：持久化标记并进入主界面 */
    fun completeOnboarding() {
        app.onboardingStore.markCompleted()
        _uiState.update { it.copy(onboardingCompleted = true) }
        MonitorState.addLog("引导完成", "已进入主界面")
        if (_uiState.value.autoCheckUpdate) {
            maybeAutoCheckUpdate()
        }
    }

    /** 刷新后台保活相关状态（从系统设置页返回时调用） */
    fun refreshKeepAliveState() {
        val ctx = getApplication<Application>()
        val canInstall = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            ctx.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
        _uiState.update {
            it.copy(
                batteryIgnored = KeepAliveHelper.isIgnoringBatteryOptimizations(ctx),
                notificationGranted = KeepAliveHelper.isNotificationGranted(ctx),
                updateInstallNeedsPermission = if (canInstall) false else it.updateInstallNeedsPermission,
            )
        }
    }

    /** 重置还原状态（重新打开还原弹窗时） */
    fun resetRestoreState() {
        _uiState.update { it.copy(restoring = false, restored = false) }
    }

    /**
     * 卸载前还原：把 captive_portal_mode 还原为 1，停止前台服务。
     * 完成后用户可安心卸载，无系统残留。
     */
    fun restoreSystemDefaults() {
        _uiState.update { it.copy(restoring = true, restored = false) }
        viewModelScope.launch {
            // 1. 还原系统认证弹窗设置（系统不支持时内部会跳过并记录日志）
            CaptivePortalController.restoreDefaultPortal(getApplication())
            // 2. 停止前台服务
            MonitorForegroundService.stop(getApplication())
            MonitorState.addLog("还原系统设置", "已停止前台服务，可安心卸载")

            _uiState.update { it.copy(restoring = false, restored = true) }
        }
    }

    /** 打开 Shizuku 下载页（未安装）或启动 Shizuku App（已安装未运行） */
    fun guideShizuku() {
        if (!ShizukuHelper.isInstalled(getApplication())) {
            ShizukuHelper.openShizukuMirror(getApplication())
        } else if (!ShizukuHelper.isRunning()) {
            ShizukuHelper.openShizukuApp(getApplication())
        }
        refreshShizukuState()
    }

    /** 切换无感模式（通知降至最低），切换后重启前台服务使渠道生效 */
    fun onStealthModeChange(value: Boolean) {
        _uiState.update { it.copy(stealthMode = value) }
        persistSettings()
        // 重启前台服务以重新创建通知渠道（无感 vs 可见）
        if (MonitorState.serviceRunning.value) {
            MonitorForegroundService.stop(getApplication())
            MonitorForegroundService.start(getApplication())
        }
    }

    fun onAccountChange(value: String) = _uiState.update { it.copy(account = value) }

    fun onSchoolChange(schoolId: String) {
        val nextProfile = SchoolProfiles.byId(schoolId)
        _uiState.update { state ->
            val oldProfile = SchoolProfiles.byId(state.schoolId)
            val matchedCarrier = nextProfile.matchIspByCarrier(state.carrier)?.suffix
            val nextCarrier = matchedCarrier ?: (
                nextProfile.ispOptions.firstOrNull { it.id == nextProfile.defaultIspId }?.suffix
                    ?: nextProfile.ispOptions.firstOrNull()?.suffix.orEmpty()
                )
            val nextSsid = if (nextProfile.ssidPrefixes.isNotEmpty()) {
                // 如浙传（教学楼 CUZ-STU + 各宿舍 CUZ-楼号-寝室）：不强行锁定为教学楼 SSID；
                // 若当前填的就是本校 SSID 则保留，否则置空交给用户选填宿舍 Wi-Fi 或自动按 CUZ- 识别。
                if (nextProfile.matchesSsid(state.campusSsid)) state.campusSsid else ""
            } else {
                val shouldSyncSsid = state.campusSsid.isBlank() ||
                    oldProfile.matchesSsid(state.campusSsid) ||
                    oldProfile.presetSsids.any { it.equals(state.campusSsid, ignoreCase = true) }
                if (shouldSyncSsid) {
                    nextProfile.defaultSsidForCarrier(nextCarrier)
                } else {
                    state.campusSsid
                }
            }
            state.copy(
                schoolId = nextProfile.schoolId,
                carrier = nextCarrier,
                campusSsid = nextSsid,
                gatewayHost = nextProfile.gatewayHost,
                gatewayPort = nextProfile.gatewayPort,
                loginPath = nextProfile.loginPath,
                referer = nextProfile.referer,
                callback = nextProfile.callback,
                accountPrefix = nextProfile.accountPrefix,
                wlanAcName = nextProfile.wlanAcName,
                jsVersion = nextProfile.jsVersion,
                terminalType = nextProfile.terminalType,
                srunAcId = nextProfile.srunAcId,
            )
        }
    }

    fun onCarrierChange(value: String) {
        _uiState.update { state ->
            val profile = SchoolProfiles.byId(state.schoolId)
            val nextSsid = if (profile.ssidPrefixes.isNotEmpty()) {
                // 多前缀学校（如浙传各宿舍共用运营商）切运营商时不覆写已填宿舍 SSID
                state.campusSsid
            } else {
                val shouldSyncSsid = state.campusSsid.isBlank() ||
                    profile.presetSsids.any { it.equals(state.campusSsid, ignoreCase = true) }
                if (shouldSyncSsid) {
                    profile.defaultSsidForCarrier(value)
                } else {
                    state.campusSsid
                }
            }
            state.copy(carrier = value, campusSsid = nextSsid)
        }
    }

    fun onPasswordChange(value: String) = _uiState.update { it.copy(password = value) }

    // 高级网关配置变更
    fun onGatewayHostChange(value: String) = _uiState.update { it.copy(gatewayHost = value) }
    fun onGatewayPortChange(value: String) = _uiState.update { it.copy(gatewayPort = value) }
    fun onLoginPathChange(value: String) = _uiState.update { it.copy(loginPath = value) }
    fun onRefererChange(value: String) = _uiState.update { it.copy(referer = value) }
    fun onCallbackChange(value: String) = _uiState.update { it.copy(callback = value) }
    fun onAccountPrefixChange(value: String) = _uiState.update { it.copy(accountPrefix = value) }
    fun onWlanAcNameChange(value: String) = _uiState.update { it.copy(wlanAcName = value) }
    fun onSrunAcIdChange(value: String) = _uiState.update { it.copy(srunAcId = value) }

    fun resetGatewayToSchoolDefaults() {
        val currentSchoolId = _uiState.value.schoolId
        onSchoolChange(currentSchoolId)
        MonitorState.addLog("恢复默认参数", "已重置为${SchoolProfiles.byId(currentSchoolId).schoolName}默认网关参数")
    }

    /** 切换外观主题（跟随系统/浅色/深色） */
    fun onThemeModeChange(mode: ThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        app.themeStore.save(mode)
    }

    /** 导出配置为 JSON 字符串（用于复制分享） */
    fun exportConfigJson(): String = _uiState.value.toAuthConfig().toJson()

    /** 从 JSON 导入配置，成功返回 true */
    fun importConfigJson(json: String): Boolean {
        return try {
            val config = AuthConfig.fromJson(json)
            _uiState.update {
                it.copy(
                    account = config.account,
                    carrier = config.carrier,
                    password = config.password,
                    gatewayHost = config.gatewayHost,
                    gatewayPort = config.gatewayPort,
                    loginPath = config.loginPath,
                    referer = config.referer,
                    callback = config.callback,
                    accountPrefix = config.accountPrefix,
                    wlanAcName = config.wlanAcName,
                    jsVersion = config.jsVersion,
                    terminalType = config.terminalType,
                    schoolId = config.schoolId,
                    srunAcId = config.srunAcId,
                )
            }
            MonitorState.addLog("导入配置", "已导入网关配置")
            true
        } catch (e: Exception) {
            MonitorState.addLog("导入配置", e.message ?: "导入失败", LogLevel.ERROR)
            false
        }
    }

    private fun HomeUiState.toAuthConfig() = AuthConfig(
        account = account,
        carrier = carrier,
        password = password,
        gatewayHost = gatewayHost,
        gatewayPort = gatewayPort,
        loginPath = loginPath,
        referer = referer,
        callback = callback,
        accountPrefix = accountPrefix,
        wlanAcName = wlanAcName,
        jsVersion = jsVersion,
        terminalType = terminalType,
        schoolId = schoolId,
        srunAcId = srunAcId,
    )

    fun onCampusSsidChange(value: String) {
        _uiState.update { it.copy(campusSsid = value) }
        persistSettings()
    }

    fun onVpnDisconnectChange(value: Boolean) {
        _uiState.update { it.copy(vpnDisconnectEnabled = value) }
        persistSettings()
    }

    fun onVpnRestoreChange(value: Boolean) {
        _uiState.update { it.copy(vpnRestoreEnabled = value) }
        persistSettings()
    }

    /** 用户主动选择 VPN 联动方式（提醒模式 / 自动模式） */
    fun onVpnModeChange(mode: VpnMode) {
        pendingAutoMode = false
        _uiState.update { it.copy(preferredVpnMode = mode) }
        persistSettings()
    }

    fun onAutoClosePortalChange(value: Boolean) {
        _uiState.update { it.copy(autoClosePortalEnabled = value) }
        persistSettings()
    }
    fun onCaptiveModeChange(mode: Int) {
        _uiState.update { it.copy(captiveMode = mode) }
        persistSettings()
        CaptivePortalController.setMode(getApplication(), mode)
    }

    fun restoreDefaultPortal() {
        CaptivePortalController.restoreDefaultPortal(getApplication())
    }

    /** 校园网自动认证开关：控制前台服务启停 */
    fun onAutoAuthChange(value: Boolean) {
        _uiState.update { it.copy(autoAuthEnabled = value) }
        persistSettings()
        if (value) {
            MonitorForegroundService.start(getApplication())
        } else {
            MonitorForegroundService.stop(getApplication())
        }
    }

    /** 保存配置（加密落盘账号，同时同步运营商默认 SSID 并应用弹窗规则） */
    fun saveConfig() {
        val state = _uiState.value
        configStore.save(state.toAuthConfig())
        persistSettings()
        if (state.shizukuGranted) {
            CaptivePortalController.applyVivoPortalBlock(getApplication())
        }
        MonitorState.addLog("保存配置", "已加密保存账号信息")
    }

    /** 立即登录：调用真实认证引擎 */
    fun login() = viewModelScope.launch {
        val state = _uiState.value
        if (state.account.isBlank()) {
            MonitorState.addLog("认证中止", "请先填写学号", LogLevel.ERROR)
            return@launch
        }
        if (state.password.isBlank()) {
            MonitorState.addLog("认证中止", "请先填写密码", LogLevel.ERROR)
            return@launch
        }

        MonitorState.setStatus("认证中…")
        MonitorState.addLog("立即登录", "开始认证，账号：${state.account}")

        val config = state.toAuthConfig().copy(
            account = state.account.trim(),
            carrier = state.carrier.trim(),
        )

        val result = repository.authenticate(config) { action, message ->
            MonitorState.addLog(action, message)
        }

        when {
            result.success -> {
                MonitorState.setStatus("已认证")
                CaptivePortalController.onAuthSuccess(getApplication())
            }
            result.credentialError -> {
                MonitorState.setStatus("凭证错误")
                MonitorState.addLog("结果", "凭证错误，已停止重试：${result.message}", LogLevel.ERROR)
            }
            else -> {
                MonitorState.setStatus("认证失败")
                MonitorState.addLog("结果", "认证失败：${result.message}", LogLevel.ERROR)
            }
        }
    }

    fun clearLogs() = MonitorState.clearLogs()

    fun copyLogs(): String = MonitorState.copyLogs()

    /** 启动时静默检查新版本：版本变化时立即检查，同版本冷却 10 分钟；发现未忽略的新版自动弹窗推送 */
    private fun maybeAutoCheckUpdate() {
        val ctx = getApplication<Application>()
        val currentVer = com.nua.campusauth.AppMeta.versionName(ctx)
        val lastVer = settingsStore.getLastUpdateCheckAppVersion()
        val now = System.currentTimeMillis()
        if (currentVer == lastVer && now - settingsStore.getLastUpdateCheckMs() < UPDATE_CHECK_INTERVAL_MS) {
            return
        }
        viewModelScope.launch {
            val result = UpdateChecker.checkLatest(ctx)
            when (result) {
                is UpdateCheckState.Available -> {
                    settingsStore.setLastUpdateCheckMs(now)
                    settingsStore.setLastUpdateCheckAppVersion(currentVer)
                    val ignored = settingsStore.getIgnoredUpdateVersion()
                    _uiState.update {
                        it.copy(
                            updateCheckState = result,
                            showUpdateDialog = result.latestVersion != ignored,
                        )
                    }
                }
                is UpdateCheckState.UpToDate -> {
                    settingsStore.setLastUpdateCheckMs(now)
                    settingsStore.setLastUpdateCheckAppVersion(currentVer)
                    _uiState.update { it.copy(updateCheckState = result) }
                }
                else -> {
                    // 静默检查失败或未发版时不弹窗、不刷错误，也不占冷却时间
                }
            }
        }
    }

    /** 手动检查更新（或用户主动打开更新弹窗） */
    fun checkForUpdates() {
        val current = _uiState.value.updateCheckState
        if (current is UpdateCheckState.Checking) return
        if (current is UpdateCheckState.Available) {
            _uiState.update { it.copy(showUpdateDialog = true) }
            return
        }
        _uiState.update { it.copy(updateCheckState = UpdateCheckState.Checking) }
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val result = UpdateChecker.checkLatest(ctx)
            if (result is UpdateCheckState.Available || result is UpdateCheckState.UpToDate) {
                settingsStore.setLastUpdateCheckMs(System.currentTimeMillis())
                settingsStore.setLastUpdateCheckAppVersion(com.nua.campusauth.AppMeta.versionName(ctx))
            }
            _uiState.update {
                it.copy(
                    updateCheckState = result,
                    showUpdateDialog = result is UpdateCheckState.Available,
                    updateDownloadState = UpdateDownloadState.Idle,
                    updateInstallNeedsPermission = false,
                )
            }
        }
    }

    fun onAutoCheckUpdateChange(enabled: Boolean) {
        _uiState.update { it.copy(autoCheckUpdate = enabled) }
        persistSettings()
    }

    fun dismissUpdateDialog() {
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun ignoreCurrentUpdate(version: String) {
        settingsStore.setIgnoredUpdateVersion(version)
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun startUpdateDownload() {
        val available = _uiState.value.updateCheckState as? UpdateCheckState.Available ?: return
        if (available.apkDownloadUrl.isBlank()) return
        updateDownloadJob?.cancel()
        _uiState.update {
            it.copy(
                updateDownloadState = UpdateDownloadState.Downloading(0L, available.apkSizeBytes),
                updateInstallNeedsPermission = false,
            )
        }
        updateDownloadJob = viewModelScope.launch {
            try {
                val file = UpdateChecker.downloadApk(
                    context = getApplication(),
                    apkUrl = available.apkDownloadUrl,
                    expectedBytes = available.apkSizeBytes,
                ) { done, total ->
                    _uiState.update {
                        it.copy(updateDownloadState = UpdateDownloadState.Downloading(done, total))
                    }
                }
                _uiState.update { it.copy(updateDownloadState = UpdateDownloadState.Ready(file)) }
                installDownloadedUpdate()
            } catch (_: CancellationException) {
                _uiState.update { it.copy(updateDownloadState = UpdateDownloadState.Idle) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        updateDownloadState = UpdateDownloadState.Error(
                            "下载失败：${e.message ?: "请检查网络或改用浏览器下载"}"
                        )
                    )
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update { it.copy(updateDownloadState = UpdateDownloadState.Idle) }
    }

    fun installDownloadedUpdate() {
        val ready = _uiState.value.updateDownloadState as? UpdateDownloadState.Ready ?: return
        when (val result = UpdateChecker.installApk(getApplication(), ready.apkFile)) {
            InstallLaunchResult.Launched -> {
                _uiState.update { it.copy(updateInstallNeedsPermission = false) }
            }
            InstallLaunchResult.NeedsPermission -> {
                _uiState.update { it.copy(updateInstallNeedsPermission = true) }
            }
            is InstallLaunchResult.Error -> {
                _uiState.update {
                    it.copy(updateDownloadState = UpdateDownloadState.Error(result.message))
                }
            }
        }
    }

    companion object {
        private const val UPDATE_CHECK_INTERVAL_MS = 10L * 60 * 1000
    }

    private fun persistSettings() {
        val s = _uiState.value
        settingsStore.save(
            com.nua.campusauth.data.model.AppSettings(
                autoAuthEnabled = s.autoAuthEnabled,
                vpnDisconnectEnabled = s.vpnDisconnectEnabled,
                vpnRestoreEnabled = s.vpnRestoreEnabled,
                preferredVpnMode = s.preferredVpnMode,
                autoClosePortalEnabled = s.autoClosePortalEnabled,
                captiveMode = s.captiveMode,
                campusSsid = s.campusSsid,
                stealthMode = s.stealthMode,
                autoCheckUpdate = s.autoCheckUpdate,
            )
        )
    }
}
