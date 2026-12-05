package com.nua.campusauth.data.model

import org.json.JSONObject

/**
 * 认证配置。默认值直接采用南艺（南京艺术学院）实测验证过的真实参数。
 */
data class AuthConfig(
    val account: String = "",                // 学号/账号（不含 ,1, 前缀和 @后缀）
    val carrier: String = "njxy",            // 运营商后缀，空串表示不带后缀
    val password: String = "",               // 密码（明文，仅存于加密存储）
    val gatewayHost: String = "10.255.255.2",  // 网关 IP
    val gatewayPort: String = "801",           // 网关端口
    val loginPath: String = "/eportal/portal/login", // 登录接口路径
    val referer: String = "http://10.255.255.2/",   // Referer 头
    val callback: String = "dr1003",          // JSONP 回调名
    val accountPrefix: String = ",1,",        // 账号前缀（Dr.COM login_method=1）
) {
    /** 完整网关基地址，如 http://10.255.255.2:801 */
    val gatewayBase: String get() = "http://$gatewayHost:$gatewayPort"

    /** 序列化为 JSON（用于「复制/导入配置」，password 一并导出便于完整迁移） */
    fun toJson(): String = JSONObject().apply {
        put("account", account)
        put("carrier", carrier)
        put("password", password)
        put("gatewayHost", gatewayHost)
        put("gatewayPort", gatewayPort)
        put("loginPath", loginPath)
        put("referer", referer)
        put("callback", callback)
        put("accountPrefix", accountPrefix)
    }.toString()

    /** 拼接后的完整登录 URL（含动态 wlan_user_ip） */
    fun buildLoginUrl(localIp: String): String {
        // 账号部分：,1,学号@运营商 —— 逗号编码为 %2C，@ 编码为 %40（与抓包一致）
        val fullAccount = buildString {
            append(accountPrefix.replace(",", "%2C"))
            append(account)
            if (carrier.isNotBlank()) append("%40").append(encodeURIComponent(carrier))
        }
        return buildString {
            append(gatewayBase)
            append(loginPath)
            append("?callback=").append(callback)
            append("&login_method=1")
            append("&user_account=").append(fullAccount)
            append("&user_password=").append(encodeURIComponent(password))
            append("&wlan_user_ip=").append(localIp)
            append("&wlan_user_ipv6=")
            append("&wlan_user_mac=000000000000")
            append("&wlan_ac_ip=")
            append("&wlan_ac_name=")
            append("&jsVersion=4.2.1")
            append("&terminal_type=2")
            append("&lang=zh-cn")
            append("&v=10370")
            append("&lang=zh")
        }
    }

    /**
     * 模拟 JavaScript 的 encodeURIComponent：
     * 保留 A-Z a-z 0-9 - _ . ! ~ * ' ( )，其余字符按 UTF-8 字节做 %XX 编码。
     * 这样含 ! 等符号的密码与浏览器提交行为一致，避免网关校验失败。
     */
    private fun encodeURIComponent(value: String): String {
        val unreserved = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()"
        val bytes = value.toByteArray(Charsets.UTF_8)
        return buildString(bytes.size) {
            for (byte in bytes) {
                val ch = byte.toInt() and 0xFF
                val c = ch.toChar()
                if (ch < 128 && c in unreserved) {
                    append(c)
                } else {
                    append('%')
                    append(HEX[ch ushr 4])
                    append(HEX[ch and 0x0F])
                }
            }
        }
    }

    companion object {
        private const val HEX = "0123456789ABCDEF"

        /** 从 JSON 字符串解析配置（导入），缺失字段用默认值兜底 */
        fun fromJson(json: String): AuthConfig {
            return try {
                val obj = JSONObject(json)
                AuthConfig(
                    account = obj.optString("account", ""),
                    carrier = obj.optString("carrier", "njxy"),
                    password = obj.optString("password", ""),
                    gatewayHost = obj.optString("gatewayHost", "10.255.255.2"),
                    gatewayPort = obj.optString("gatewayPort", "801"),
                    loginPath = obj.optString("loginPath", "/eportal/portal/login"),
                    referer = obj.optString("referer", "http://10.255.255.2/"),
                    callback = obj.optString("callback", "dr1003"),
                    accountPrefix = obj.optString("accountPrefix", ",1,"),
                )
            } catch (e: Exception) {
                throw IllegalArgumentException("配置 JSON 解析失败：${e.message}")
            }
        }
    }
}
