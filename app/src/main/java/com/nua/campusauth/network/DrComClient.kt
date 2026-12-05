package com.nua.campusauth.network

import com.nua.campusauth.data.model.AuthConfig
import com.nua.campusauth.data.model.AuthResult
import com.nua.campusauth.data.profile.SchoolProfile
import com.nua.campusauth.data.profile.SchoolProfiles
import okhttp3.HttpUrl
import org.json.JSONObject

/**
 * Dr.COM 网关请求拼装与 JSONP 响应解析器。
 * - 所有 Query 参数均通过 OkHttp [HttpUrl.Builder.addQueryParameter] 严格 URL 编码，
 *   防止密码中的 `!`、`@`、`#`、`&`、`+`、`%` 等特殊字符引起截断或认证失败。
 * - 成功/熔断关键词由 [SchoolProfile] 配置驱动，便于扩展多高校。
 */
object DrComClient {

    /** 构造经过标准 URL 编码的 Dr.COM 登录请求 URL */
    fun buildLoginHttpUrl(
        config: AuthConfig,
        localIp: String,
        profile: SchoolProfile = SchoolProfiles.default,
    ): HttpUrl {
        val port = config.gatewayPort.trim().toIntOrNull()
            ?: profile.gatewayPort.toIntOrNull()
            ?: 801
        val host = config.gatewayHost.trim().ifEmpty { profile.gatewayHost }
        val loginPath = config.loginPath.trim().ifEmpty { profile.loginPath }
        val jsVer = config.jsVersion.trim().ifEmpty { profile.jsVersion }
        val termType = config.terminalType.trim().ifEmpty { profile.terminalType }

        val builder = HttpUrl.Builder()
            .scheme("http")
            .host(host)
            .port(port)

        loginPath.split('/')
            .filter { it.isNotEmpty() }
            .forEach { segment -> builder.addPathSegment(segment) }

        return builder
            .addQueryParameter("callback", config.callback.trim().ifEmpty { profile.callback })
            .addQueryParameter("login_method", "1")
            .addQueryParameter("user_account", config.fullUserAccount)
            .addQueryParameter("user_password", config.password)
            .addQueryParameter("wlan_user_ip", localIp)
            .addQueryParameter("wlan_user_ipv6", "")
            .addQueryParameter("wlan_user_mac", "000000000000")
            .addQueryParameter("wlan_ac_ip", "")
            .addQueryParameter("wlan_ac_name", config.wlanAcName.trim())
            .addQueryParameter("jsVersion", jsVer)
            .addQueryParameter("terminal_type", termType)
            .addQueryParameter("lang", "zh-cn")
            .addQueryParameter("v", "10370")
            .addQueryParameter("lang", "zh")
            .build()
    }

    fun parseJsonp(
        raw: String,
        profile: SchoolProfile = SchoolProfiles.default,
    ): AuthResult {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) {
            return AuthResult(
                success = false,
                message = "网关响应格式异常：$raw",
                alreadyOnline = false,
                credentialError = false,
            )
        }
        return try {
            val json = JSONObject(raw.substring(start, end + 1))
            val resultValue = json.opt("result")
            val msg = json.optString("msg", "")
            val retCode = json.optInt("ret_code", 0)
            // result == 1 直接算成功；result == 0 但 msg 命中「已在线」也算成功（设备已在网，无需重复认证）
            val resultSuccess = when (resultValue) {
                1 -> true
                "1" -> true
                else -> false
            }
            val alreadyOnline = profile.alreadyOnlineKeywords.any { msg.contains(it) }
            val success = resultSuccess || alreadyOnline
            val credentialError = !success && (
                profile.credentialErrorKeywords.any { msg.contains(it) } ||
                    retCode in profile.credentialErrorRetCodes
                )
            AuthResult(
                success = success,
                message = msg,
                retCode = retCode,
                alreadyOnline = alreadyOnline,
                credentialError = credentialError,
            )
        } catch (e: Exception) {
            AuthResult(
                success = false,
                message = "解析网关响应失败：${e.message}",
                alreadyOnline = false,
                credentialError = false,
            )
        }
    }
}
