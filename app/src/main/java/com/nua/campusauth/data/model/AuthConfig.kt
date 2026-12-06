package com.nua.campusauth.data.model

import com.nua.campusauth.data.profile.SchoolProfile
import com.nua.campusauth.data.profile.SchoolProfiles
import com.nua.campusauth.network.DrComClient
import okhttp3.HttpUrl
import org.json.JSONObject

/**
 * 认证配置。默认值来自 [SchoolProfiles.default]（南艺默认配置模板）。
 */
data class AuthConfig(
    val account: String = "",                                            // 学号/账号（不含 ,1, 前缀和 @后缀）
    val carrier: String = "@njxy",                                       // 运营商后缀（如 @njxy / @cmcc / @unicom，空串表示无后缀）
    val password: String = "",                                           // 密码（明文，仅存于加密存储）
    val gatewayHost: String = SchoolProfiles.default.gatewayHost,        // 网关 IP
    val gatewayPort: String = SchoolProfiles.default.gatewayPort,        // 网关端口
    val loginPath: String = SchoolProfiles.default.loginPath,            // 登录接口路径
    val referer: String = SchoolProfiles.default.referer,                // Referer 头
    val callback: String = SchoolProfiles.default.callback,              // JSONP 回调名
    val accountPrefix: String = SchoolProfiles.default.accountPrefix,    // 账号前缀（Dr.COM login_method=1）
    val wlanAcName: String = SchoolProfiles.default.wlanAcName,          // AC 设备名（如 nua_me60，可配置或留空）
    val jsVersion: String = SchoolProfiles.default.jsVersion,            // 网关 JS 版本标识（4.2.1）
    val terminalType: String = SchoolProfiles.default.terminalType,      // 终端类型（2=移动端）
    val schoolId: String = SchoolProfiles.default.schoolId,              // 所属高校模板 ID
    val srunAcId: String = SchoolProfiles.default.srunAcId,              // 深澜认证 ac_id（如 12）
) {
    /** 完整网关基地址，如 http://10.255.255.2:801（80 端口省略 :80） */
    val gatewayBase: String
        get() = if (gatewayPort.trim() == "80" || gatewayPort.isBlank()) {
            "http://$gatewayHost"
        } else {
            "http://$gatewayHost:$gatewayPort"
        }

    /** 规范化后的后缀（确保非空后缀带 @，兼容旧版 "njxy" 与新版 "@njxy"） */
    val normalizedSuffix: String get() = SchoolProfiles.normalizeSuffix(carrier)

    /** 完整拼接后的 user_account（Dr.COM 如 ",1,B260000000@cmcc"，Srun 如 "264901131@cmcc"） */
    val fullUserAccount: String get() = "$accountPrefix${account.trim()}$normalizedSuffix"

    /** 界面展示用账号摘要（如 "B260000000 · @cmcc"，无后缀时仅显示学号） */
    val displayAccount: String
        get() {
            val trimmed = account.trim()
            if (trimmed.isEmpty()) return ""
            return if (normalizedSuffix.isNotEmpty()) "$trimmed · $normalizedSuffix" else trimmed
        }

    /** 序列化为 JSON（用于「复制/导入配置」，password 一并导出便于完整迁移） */
    fun toJson(): String = JSONObject().apply {
        put("account", account)
        put("carrier", normalizedSuffix)
        put("password", password)
        put("gatewayHost", gatewayHost)
        put("gatewayPort", gatewayPort)
        put("loginPath", loginPath)
        put("referer", referer)
        put("callback", callback)
        put("accountPrefix", accountPrefix)
        put("wlanAcName", wlanAcName)
        put("jsVersion", jsVersion)
        put("terminalType", terminalType)
        put("schoolId", schoolId)
        put("srunAcId", srunAcId)
    }.toString()

    /** 构建严格 URL 编码后的登录请求 URL */
    fun buildLoginHttpUrl(localIp: String, profile: SchoolProfile = SchoolProfiles.byId(schoolId)): HttpUrl =
        DrComClient.buildLoginHttpUrl(this, localIp, profile)

    fun buildLoginUrl(localIp: String, profile: SchoolProfile = SchoolProfiles.byId(schoolId)): String =
        buildLoginHttpUrl(localIp, profile).toString()

    companion object {
        /** 从 JSON 字符串解析配置（导入），缺失字段使用所属学校默认模板兜底，兼容旧格式 */
        fun fromJson(json: String): AuthConfig {
            return try {
                val obj = JSONObject(json)
                val parsedSchoolId = obj.optString("schoolId", SchoolProfiles.default.schoolId)
                val def = SchoolProfiles.byId(parsedSchoolId)
                val defaultSuffix = def.ispOptions.firstOrNull { it.id == def.defaultIspId }?.suffix
                    ?: def.ispOptions.firstOrNull()?.suffix
                    ?: "@njxy"
                val rawCarrier = if (obj.has("carrier")) obj.optString("carrier", "") else defaultSuffix
                AuthConfig(
                    account = obj.optString("account", ""),
                    carrier = SchoolProfiles.normalizeSuffix(rawCarrier),
                    password = obj.optString("password", ""),
                    gatewayHost = obj.optString("gatewayHost", def.gatewayHost),
                    gatewayPort = obj.optString("gatewayPort", def.gatewayPort),
                    loginPath = obj.optString("loginPath", def.loginPath),
                    referer = obj.optString("referer", def.referer),
                    callback = obj.optString("callback", def.callback),
                    accountPrefix = obj.optString("accountPrefix", def.accountPrefix),
                    wlanAcName = obj.optString("wlanAcName", def.wlanAcName),
                    jsVersion = obj.optString("jsVersion", def.jsVersion),
                    terminalType = obj.optString("terminalType", def.terminalType),
                    schoolId = def.schoolId,
                    srunAcId = obj.optString("srunAcId", def.srunAcId),
                )
            } catch (e: Exception) {
                throw IllegalArgumentException("配置 JSON 解析失败：${e.message}")
            }
        }
    }
}
