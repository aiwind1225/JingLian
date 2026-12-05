package com.nua.campusauth.data

import android.content.Context
import android.content.SharedPreferences
import com.nua.campusauth.data.model.AppSettings
import com.nua.campusauth.data.model.VpnMode

/**
 * 自动化设置存储（非敏感，普通 SharedPreferences）。
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("campus_auth_settings", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        // 兼容旧版本：老用户若开过「Shizuku 极客模式」，迁移为「自动模式」偏好
        val legacyGeek = prefs.getBoolean(KEY_GEEK_MODE_LEGACY, false)
        val preferredVpnMode = if (prefs.contains(KEY_VPN_MODE)) {
            VpnMode.fromName(prefs.getString(KEY_VPN_MODE, null))
        } else {
            if (legacyGeek) VpnMode.AUTO else VpnMode.NOTIFY
        }

        return AppSettings(
            autoAuthEnabled = prefs.getBoolean(KEY_AUTO_AUTH, true),
            vpnDisconnectEnabled = prefs.getBoolean(KEY_VPN_DISCONNECT, true),
            vpnRestoreEnabled = prefs.getBoolean(KEY_VPN_RESTORE, true),
            preferredVpnMode = preferredVpnMode,
            autoClosePortalEnabled = prefs.getBoolean(KEY_AUTO_CLOSE_PORTAL, true),
            captiveMode = prefs.getInt(KEY_CAPTIVE_MODE, 0),
            restoreWifiSsid = prefs.getString(KEY_RESTORE_SSID, "") ?: "",
            campusSsid = prefs.getString(KEY_CAMPUS_SSID, "NUA-@f-Young") ?: "NUA-@f-Young",
            stealthMode = prefs.getBoolean(KEY_STEALTH_MODE, false),
            autoCheckUpdate = prefs.getBoolean(KEY_AUTO_CHECK_UPDATE, true),
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_AUTO_AUTH, settings.autoAuthEnabled)
            .putBoolean(KEY_VPN_DISCONNECT, settings.vpnDisconnectEnabled)
            .putBoolean(KEY_VPN_RESTORE, settings.vpnRestoreEnabled)
            .putString(KEY_VPN_MODE, settings.preferredVpnMode.name)
            .putBoolean(KEY_AUTO_CLOSE_PORTAL, settings.autoClosePortalEnabled)
            .putInt(KEY_CAPTIVE_MODE, settings.captiveMode)
            .putString(KEY_RESTORE_SSID, settings.restoreWifiSsid)
            .putString(KEY_CAMPUS_SSID, settings.campusSsid)
            .putBoolean(KEY_STEALTH_MODE, settings.stealthMode)
            .putBoolean(KEY_AUTO_CHECK_UPDATE, settings.autoCheckUpdate)
            .apply()
    }

    fun getLastUpdateCheckMs(): Long = prefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)

    fun setLastUpdateCheckMs(ms: Long) {
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK_MS, ms).apply()
    }

    fun getIgnoredUpdateVersion(): String = prefs.getString(KEY_IGNORED_UPDATE_VERSION, "") ?: ""

    fun setIgnoredUpdateVersion(version: String) {
        prefs.edit().putString(KEY_IGNORED_UPDATE_VERSION, version).apply()
    }

    fun getLastUpdateCheckAppVersion(): String =
        prefs.getString(KEY_LAST_UPDATE_CHECK_APP_VERSION, "") ?: ""

    fun setLastUpdateCheckAppVersion(version: String) {
        prefs.edit().putString(KEY_LAST_UPDATE_CHECK_APP_VERSION, version).apply()
    }

    /** 记录开启 VPN 断网前当前连接的 Wi-Fi SSID，供关闭 VPN 后动态回连 */
    fun getLastConnectedSsid(): String =
        prefs.getString(KEY_LAST_CONNECTED_SSID, "") ?: ""

    fun setLastConnectedSsid(ssid: String) {
        prefs.edit().putString(KEY_LAST_CONNECTED_SSID, ssid).apply()
    }

    companion object {
        private const val KEY_AUTO_AUTH = "auto_auth"
        private const val KEY_VPN_DISCONNECT = "vpn_disconnect"
        private const val KEY_VPN_RESTORE = "vpn_restore"
        private const val KEY_VPN_MODE = "preferred_vpn_mode"
        private const val KEY_AUTO_CLOSE_PORTAL = "auto_close_portal"
        private const val KEY_GEEK_MODE_LEGACY = "geek_mode"
        private const val KEY_CAPTIVE_MODE = "captive_mode"
        private const val KEY_RESTORE_SSID = "restore_ssid"
        private const val KEY_CAMPUS_SSID = "campus_ssid"
        private const val KEY_STEALTH_MODE = "stealth_mode"
        private const val KEY_AUTO_CHECK_UPDATE = "auto_check_update"
        private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_ms"
        private const val KEY_IGNORED_UPDATE_VERSION = "ignored_update_version"
        private const val KEY_LAST_UPDATE_CHECK_APP_VERSION = "last_update_check_app_version"
        private const val KEY_LAST_CONNECTED_SSID = "last_connected_ssid"
    }
}
