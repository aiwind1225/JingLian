package com.nua.campusauth.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.nua.campusauth.data.model.AuthConfig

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

    fun load(): AuthConfig = AuthConfig(
        account = prefs.getString(KEY_ACCOUNT, "") ?: "",
        carrier = prefs.getString(KEY_CARRIER, "njxy") ?: "njxy",
        password = prefs.getString(KEY_PASSWORD, "") ?: "",
        gatewayHost = prefs.getString(KEY_GATEWAY_HOST, "10.255.255.2") ?: "10.255.255.2",
        gatewayPort = prefs.getString(KEY_GATEWAY_PORT, "801") ?: "801",
        loginPath = prefs.getString(KEY_LOGIN_PATH, "/eportal/portal/login") ?: "/eportal/portal/login",
        referer = prefs.getString(KEY_REFERER, "http://10.255.255.2/") ?: "http://10.255.255.2/",
        callback = prefs.getString(KEY_CALLBACK, "dr1003") ?: "dr1003",
        accountPrefix = prefs.getString(KEY_ACCOUNT_PREFIX, ",1,") ?: ",1,",
    )

    fun save(config: AuthConfig) {
        prefs.edit()
            .putString(KEY_ACCOUNT, config.account)
            .putString(KEY_CARRIER, config.carrier)
            .putString(KEY_PASSWORD, config.password)
            .putString(KEY_GATEWAY_HOST, config.gatewayHost)
            .putString(KEY_GATEWAY_PORT, config.gatewayPort)
            .putString(KEY_LOGIN_PATH, config.loginPath)
            .putString(KEY_REFERER, config.referer)
            .putString(KEY_CALLBACK, config.callback)
            .putString(KEY_ACCOUNT_PREFIX, config.accountPrefix)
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
    }
}
