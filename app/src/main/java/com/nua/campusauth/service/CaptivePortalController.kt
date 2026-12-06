package com.nua.campusauth.service

import android.content.Context
import com.nua.campusauth.CampusAuthApp
import com.nua.campusauth.data.profile.SchoolProfile
import com.nua.campusauth.data.profile.SchoolProfiles
import com.nua.campusauth.shizuku.ShizukuHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 屏蔽系统认证弹窗（captive_portal_mode）控制器。
 *
 * 仅两种状态：
 * - MODE_OFF：不干预；切换时恢复系统默认(1)
 * - MODE_AUTO：连上校园网就设 0，断开校园网后 15 分钟倒计时，超时恢复 1
 *
 * 注意：Android 17 / OriginOS 等新 ROM 已移除或写保护该键，本功能在这些机型上
 * 无法生效（isSupported() 返回 false，UI 侧直接隐藏入口）。
 */
object CaptivePortalController {

    const val MODE_OFF = 0
    const val MODE_AUTO = 1

    private const val RESTORE_DELAY_MS = 15 * 60 * 1000L // 15 分钟

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var currentMode = MODE_OFF
    private var restoreJob: Job? = null

    // 系统是否支持通过 settings 改 captive_portal_mode（null=未检测）
    private var supported: Boolean? = null
    private var unsupportedLogged = false

    /** 当前系统是否支持屏蔽系统认证弹窗（探测一次后缓存） */
    fun isSupported(): Boolean {
        supported?.let { return it }
        val ok = ShizukuHelper.isCaptivePortalControllable()
        supported = ok
        return ok
    }

    /** 重新探测（Shizuku 授权状态变化后可调用） */
    fun resetSupportCache() {
        supported = null
        unsupportedLogged = false
    }

    /** 不支持时只记一次日志，避免刷屏 */
    private fun logUnsupportedOnce() {
        if (unsupportedLogged) return
        unsupportedLogged = true
        MonitorState.addLog(
            "屏蔽弹窗",
            "当前系统不支持修改 captive_portal_mode，该功能无法生效",
            com.nua.campusauth.data.model.LogLevel.ERROR,
        )
    }

    /** 切换到指定模式，并执行该模式的进入动作 */
    fun setMode(context: Context, mode: Int) {
        // vivo 机型走私有 vivoAutoLogin 开关，不碰 captive_portal_mode
        if (ShizukuHelper.isVivoDevice()) {
            currentMode = MODE_OFF
            applyVivoPortalBlock(context)
            return
        }
        currentMode = if (mode == MODE_AUTO) MODE_AUTO else MODE_OFF
        when (currentMode) {
            MODE_OFF -> {
                cancelRestore()
                restoreDefaultPortal(context)
            }
            MODE_AUTO -> {
                cancelRestore()
                // 切过去就立即生效（若当前已连校园网，立刻屏蔽），不必等断开重连一次
                applyCampusIfConnected(context, "已开启屏蔽系统认证弹窗")
            }
        }
    }

    fun getMode(): Int = currentMode

    /** 认证成功时调用（触发信号） */
    fun onAuthSuccess(context: Context) {
        if (currentMode != MODE_AUTO) return
        cancelRestore()
        if (!ShizukuHelper.hasPermission()) return
        if (!isSupported()) {
            logUnsupportedOnce()
            return
        }
        val ok = ShizukuHelper.setCaptivePortalMode(0)
        MonitorState.addLog(
            "屏蔽弹窗",
            if (ok) "认证成功，已屏蔽系统认证弹窗" else "屏蔽失败"
        )
    }

    /** 断开校园网时调用（启动 15 分钟恢复倒计时） */
    fun onCampusDisconnected(context: Context) {
        if (currentMode != MODE_AUTO) return
        cancelRestore()
        MonitorState.addLog("屏蔽弹窗", "已断开校园网，启动 15 分钟恢复倒计时")
        restoreJob = scope.launch {
            delay(RESTORE_DELAY_MS)
            if (ShizukuHelper.hasPermission()) {
                val ok = ShizukuHelper.setCaptivePortalMode(1)
                MonitorState.addLog(
                    "屏蔽弹窗",
                    if (ok) "断开校园网已超 15 分钟，已恢复系统认证弹窗" else "恢复失败"
                )
            }
        }
    }

    /**
     * Wi-Fi 刚开始连接（NetworkCallback.onAvailable）：抢先屏蔽。
     *
     * 系统的 captive portal 检测在 Wi-Fi 关联完成后的几百毫秒内就会发起，
     * 若等到拿到 IP / 认证成功才设 0，浏览器早已弹出。
     */
    fun onWifiConnecting(context: Context) {
        // vivo 机型：走私有 vivoAutoLogin 开关（与 captive_portal_mode 无关，授权即启用）
        if (ShizukuHelper.isVivoDevice()) {
            applyVivoPortalBlock(context)
            return
        }
        if (currentMode != MODE_AUTO) return
        if (!ShizukuHelper.hasPermission()) return
        if (!isSupported()) {
            logUnsupportedOnce()
            return
        }
        if (ShizukuHelper.getCaptivePortalMode() == 0) return

        val ok = ShizukuHelper.setCaptivePortalMode(0)
        MonitorState.addLog(
            "屏蔽弹窗",
            if (ok) "Wi-Fi 连接中，已抢先屏蔽系统认证弹窗" else "抢先屏蔽失败",
        )
    }

    /**
     * 连上新 Wi-Fi 并拿到 IP 后调用：按实际 SSID 决定保持屏蔽还是恢复。
     * 校园网 → 保持 0（并取消任何恢复倒计时）；非校园网 → 立即恢复 1。
     */
    fun onWifiConnected(context: Context) {
        if (currentMode != MODE_AUTO) return
        if (!ShizukuHelper.hasPermission()) return
        if (!isSupported()) {
            logUnsupportedOnce()
            return
        }

        val profile = loadActiveProfile(context)
        val campusSsids = loadCampusSsids(context)
        if (campusSsids.isEmpty() && profile.ssidPrefixes.isEmpty()) return

        val currentSsid = ShizukuHelper.getCurrentSsid()
        val isCampus = isCampusSsid(currentSsid, campusSsids, profile)

        if (isCampus) {
            cancelRestore()
            if (ShizukuHelper.getCaptivePortalMode() != 0) {
                val ok = ShizukuHelper.setCaptivePortalMode(0)
                MonitorState.addLog(
                    "屏蔽弹窗",
                    if (ok) "已连接校园网 $currentSsid，保持屏蔽" else "屏蔽失败",
                )
            }
        } else if (ShizukuHelper.getCaptivePortalMode() == 0) {
            // 非校园网：立即恢复系统认证弹窗（校外酒店/商场 Wi-Fi 仍需弹窗）
            cancelRestore()
            val ok = ShizukuHelper.setCaptivePortalMode(1)
            MonitorState.addLog(
                "屏蔽弹窗",
                if (ok) "检测到非校园网（${currentSsid ?: "未知"}），已立即恢复系统认证弹窗" else "恢复失败",
            )
        }
    }

    /** 按当前实际连接的 SSID 应用屏蔽状态（切换模式时立即生效用） */
    private fun applyCampusIfConnected(context: Context, prefix: String) {
        if (!ShizukuHelper.hasPermission()) {
            MonitorState.addLog("屏蔽弹窗", "$prefix（Shizuku 未授权，暂不生效）")
            return
        }
        if (!isSupported()) {
            logUnsupportedOnce()
            return
        }
        val profile = loadActiveProfile(context)
        val campusSsids = loadCampusSsids(context)
        if (campusSsids.isEmpty() && profile.ssidPrefixes.isEmpty()) {
            MonitorState.addLog("屏蔽弹窗", "$prefix（未配置校园网 SSID）")
            return
        }
        val currentSsid = ShizukuHelper.getCurrentSsid()
        val isCampus = isCampusSsid(currentSsid, campusSsids, profile)

        if (isCampus) {
            val ok = ShizukuHelper.setCaptivePortalMode(0)
            MonitorState.addLog(
                "屏蔽弹窗",
                if (ok) "$prefix，已连接校园网 $currentSsid，立即屏蔽系统认证弹窗" else "屏蔽失败",
            )
        } else {
            MonitorState.addLog("屏蔽弹窗", "$prefix（当前未连校园网，连上后自动屏蔽）")
        }
    }

    private fun loadActiveProfile(context: Context): SchoolProfile {
        val app = context.applicationContext as CampusAuthApp
        val config = app.configStore.load()
        return SchoolProfiles.byId(config.schoolId)
    }

    private fun isCampusSsid(
        currentSsid: String?,
        campusSsids: List<String>,
        profile: SchoolProfile,
    ): Boolean {
        if (currentSsid.isNullOrBlank()) return false
        if (campusSsids.any { it.equals(currentSsid, ignoreCase = true) }) return true
        return profile.matchesSsid(currentSsid)
    }

    /** 汇总候选校园网 SSID（当前记忆 SSID + 用户设置 SSID + 当前运营商默认 SSID + 预设各运营商 SSID） */
    private fun loadCampusSsids(context: Context): List<String> {
        val app = context.applicationContext as CampusAuthApp
        val settings = app.settingsStore.load()
        val config = app.configStore.load()
        val profile = SchoolProfiles.byId(config.schoolId)
        val lastSsid = app.settingsStore.getLastConnectedSsid()
        val carrierDefault = profile.defaultSsidForCarrier(config.carrier)
        return buildList {
            if (lastSsid.isNotBlank()) add(lastSsid)
            if (settings.campusSsid.isNotBlank()) add(settings.campusSsid)
            if (carrierDefault.isNotBlank()) add(carrierDefault)
            addAll(profile.presetSsids)
        }.distinct()
    }

    /** 手动恢复系统默认弹窗（兜底按钮 / 卸载前还原） */
    fun restoreDefaultPortal(context: Context) {
        // vivo 机型：还原私有 vivoAutoLogin 开关
        if (ShizukuHelper.isVivoDevice()) {
            restoreVivoPortalBlock(context)
            return
        }
        if (!ShizukuHelper.hasPermission()) return
        if (!isSupported()) {
            logUnsupportedOnce()
            return
        }
        val ok = ShizukuHelper.setCaptivePortalMode(1)
        MonitorState.addLog(
            "屏蔽弹窗",
            if (ok) "已恢复系统默认认证弹窗" else "恢复失败"
        )
    }

    private fun cancelRestore() {
        restoreJob?.cancel()
        restoreJob = null
    }

    /**
     * vivo 专用：把校园网的私有开关 vivoAutoLogin 设为 0，从源头禁止系统
     * 在检测到 portal 后自动拉起 com.vivo.browser 认证弹窗。授权即启用，幂等。
     */
    fun applyVivoPortalBlock(context: Context) {
        if (!ShizukuHelper.isVivoDevice()) return
        if (!ShizukuHelper.hasPermission()) return
        val profile = loadActiveProfile(context)
        val candidates = loadCampusSsids(context)
        if (candidates.isEmpty() && profile.ssidPrefixes.isEmpty()) return

        val currentSsid = ShizukuHelper.getCurrentSsid()
        val targets = if (isCampusSsid(currentSsid, candidates, profile)) {
            val netId = currentSsid?.let { ShizukuHelper.findNetworkId(it) }
            if (netId != null) listOf(netId to currentSsid) else emptyList()
        } else {
            ShizukuHelper.findMatchingNetworkIds(candidates, profile.ssidPrefixes)
        }

        for ((netId, ssid) in targets) {
            if (ShizukuHelper.getAutoLoginVariable(netId) == 0) continue
            val ok = ShizukuHelper.setAutoLoginVariable(netId, 0)
            MonitorState.addLog(
                "屏蔽弹窗",
                if (ok) "已阻止系统自动拉起认证页（vivo 私有开关，$ssid / 网络 $netId）" else "阻止系统认证弹窗失败",
            )
        }
    }

    /** vivo 专用：把校园网的 vivoAutoLogin 还原为默认 2（卸载前还原用） */
    fun restoreVivoPortalBlock(context: Context) {
        if (!ShizukuHelper.isVivoDevice()) return
        if (!ShizukuHelper.hasPermission()) return
        val profile = loadActiveProfile(context)
        val candidates = loadCampusSsids(context)
        val targets = ShizukuHelper.findMatchingNetworkIds(candidates, profile.ssidPrefixes)
        for ((netId, ssid) in targets) {
            if (ShizukuHelper.getAutoLoginVariable(netId) != 0) continue
            val ok = ShizukuHelper.setAutoLoginVariable(netId, 2)
            MonitorState.addLog(
                "还原系统设置",
                if (ok) "已恢复系统认证弹窗（vivo 私有开关，$ssid / 网络 $netId）" else "恢复系统认证弹窗失败",
            )
        }
    }
}
