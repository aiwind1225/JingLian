package com.nua.campusauth.data.model

import com.nua.campusauth.data.profile.SchoolProfiles

/**
 * 自动化设置（非敏感，普通 SharedPreferences 存储即可）。
 */
data class AppSettings(
    val autoAuthEnabled: Boolean = true,          // 校园网自动认证总开关
    val vpnDisconnectEnabled: Boolean = true,     // 开启 VPN 时断开 Wi-Fi
    val vpnRestoreEnabled: Boolean = true,        // 关闭 VPN 时恢复 Wi-Fi
    val preferredVpnMode: VpnMode = VpnMode.NOTIFY, // VPN 联动方式偏好（自动模式需无感增强）
    val autoClosePortalEnabled: Boolean = true,   // 认证成功后自动关闭系统认证页（需无感增强）
    val captiveMode: Int = 0,                     // 屏蔽系统认证弹窗：0关闭 1开启（仅支持的机型可用）
    val restoreWifiSsid: String = "",             // 恢复 Wi-Fi 后指定连接的 SSID（可选）
    val campusSsid: String = SchoolProfiles.default.defaultSsidForCarrier("@njxy"), // 默认随运营商联动
    val stealthMode: Boolean = false,             // 无感模式：通知降至最低，不常驻状态栏（有被系统杀风险）
    val autoCheckUpdate: Boolean = true,          // 启动时每日静默检查一次 GitHub Releases 新版本
)
