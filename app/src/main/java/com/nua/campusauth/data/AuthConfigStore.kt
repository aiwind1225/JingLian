package com.nua.campusauth.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.nua.campusauth.data.model.AuthConfig
import com.nua.campusauth.data.profile.SchoolProfiles

/**
 * 配置存储层：使用 EncryptedSharedPreferences 加密落盘，
 * 账号密码等敏感信息不进入普通 SharedPreferences。
 */
class AuthConfigStore(context: Context) {

    private val prefs: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        prefs = EncryptedSharedPreferences.create(
            context,
            "campus_auth_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun load(): AuthConfig {
        val savedSchoolId = prefs.getString(KEY_SCHOOL_ID, SchoolProfiles.default.schoolId)
        val def = SchoolProfiles.byId(savedSchoolId)
        val defaultSuffix = def.ispOptions.firstOrNull { it.id == def.defaultIspId }?.suffix
            ?: def.ispOptions.firstOrNull()?.suffix
            ?: "@njxy"
        // 向下兼容：旧版保存过 "njxy"（不带 @）或未保存过时，均迁移规范为 "@njxy"；
        // 若用户明确保存过空串 ""（无后缀），则保留 ""。
        val rawCarrier = prefs.getString(KEY_CARRIER, defaultSuffix) ?: defaultSuffix
        return AuthConfig(
            account = prefs.getString(KEY_ACCOUNT, "") ?: "",
            carrier = SchoolProfiles.normalizeSuffix(rawCarrier),
            password = prefs.getString(KEY_PASSWORD, "") ?: "",
            gatewayHost = prefs.getString(KEY_GATEWAY_HOST, def.gatewayHost) ?: def.gatewayHost,
            gatewayPort = prefs.getString(KEY_GATEWAY_PORT, def.gatewayPort) ?: def.gatewayPort,
            loginPath = prefs.getString(KEY_LOGIN_PATH, def.loginPath) ?: def.loginPath,
            referer = prefs.getString(KEY_REFERER, def.referer) ?: def.referer,
            callback = prefs.getString(KEY_CALLBACK, def.callback) ?: def.callback,
            accountPrefix = prefs.getString(KEY_ACCOUNT_PREFIX, def.accountPrefix) ?: def.accountPrefix,
            wlanAcName = prefs.getString(KEY_WLAN_AC_NAME, def.wlanAcName) ?: def.wlanAcName,
            jsVersion = prefs.getString(KEY_JS_VERSION, def.jsVersion) ?: def.jsVersion,
            terminalType = prefs.getString(KEY_TERMINAL_TYPE, def.terminalType) ?: def.terminalType,
            schoolId = def.schoolId,
            srunAcId = prefs.getString(KEY_SRUN_AC_ID, def.srunAcId) ?: def.srunAcId,
        )
    }

    fun save(config: AuthConfig) {
        prefs.edit()
            .putString(KEY_ACCOUNT, config.account)
            .putString(KEY_CARRIER, config.normalizedSuffix)
            .putString(KEY_PASSWORD, config.password)
            .putString(KEY_GATEWAY_HOST, config.gatewayHost)
            .putString(KEY_GATEWAY_PORT, config.gatewayPort)
            .putString(KEY_LOGIN_PATH, config.loginPath)
            .putString(KEY_REFERER, config.referer)
            .putString(KEY_CALLBACK, config.callback)
            .putString(KEY_ACCOUNT_PREFIX, config.accountPrefix)
            .putString(KEY_WLAN_AC_NAME, config.wlanAcName)
            .putString(KEY_JS_VERSION, config.jsVersion)
            .putString(KEY_TERMINAL_TYPE, config.terminalType)
            .putString(KEY_SCHOOL_ID, config.schoolId)
            .putString(KEY_SRUN_AC_ID, config.srunAcId)
            .apply()
    }

    companion object {
        private const val KEY_ACCOUNT = "account"
        private const val KEY_CARRIER = "carrier"
        private const val KEY_PASSWORD = "password"
        private const val KEY_GATEWAY_HOST = "gateway_host"
        private const val KEY_GATEWAY_PORT = "gateway_port"
        private const val KEY_LOGIN_PATH = "login_path"
        private const val KEY_REFERER = "referer"
        private const val KEY_CALLBACK = "callback"
        private const val KEY_ACCOUNT_PREFIX = "account_prefix"
        private const val KEY_WLAN_AC_NAME = "wlan_ac_name"
        private const val KEY_JS_VERSION = "js_version"
        private const val KEY_TERMINAL_TYPE = "terminal_type"
        private const val KEY_SCHOOL_ID = "school_id"
        private const val KEY_SRUN_AC_ID = "srun_ac_id"
    }
}
