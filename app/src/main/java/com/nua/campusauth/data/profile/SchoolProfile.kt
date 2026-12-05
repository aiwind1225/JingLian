package com.nua.campusauth.data.profile

/**
 * 运营商 / 接入方式预设条目。
 *
 * @param id 唯一标识（telecom / cmcc / unicom / campus）
 * @param displayName 界面展示名称（如「中国电信」「中国移动」）
 * @param suffix 拼接在学号后的完整后缀（含 @，如 "@njxy"；无后缀为空串 ""）
 * @param defaultSsid 该运营商默认对应的校园网 SSID（如 "NUA-@f-Young"）
 */
data class IspOption(
    val id: String,
    val displayName: String,
    val suffix: String,
    val defaultSsid: String,
)

/**
 * 高校认证配置模板（为后续多高校扩展预留配置化数据结构）。
 * 网关参数、登录协议字段、运营商列表以及结果判断关键词均通过此配置驱动。
 */
data class SchoolProfile(
    val schoolId: String,
    val schoolName: String,
    val gatewayHost: String,
    val gatewayPort: String,
    val loginPath: String,
    val probePath: String,
    val referer: String,
    val callback: String,
    val accountPrefix: String,
    val wlanAcName: String,
    val jsVersion: String,
    val terminalType: String,
    val ispOptions: List<IspOption>,
    val defaultIspId: String,
    val alreadyOnlineKeywords: List<String>,
    val credentialErrorKeywords: List<String>,
    val credentialErrorRetCodes: Set<Int>,
) {
    /** 所有预设校园网 SSID（去重且非空），用于无定位权限环境下的多 SSID 识别 */
    val presetSsids: List<String>
        get() = ispOptions.map { it.defaultSsid }.filter { it.isNotBlank() }.distinct()

    /** 根据当前后缀匹配对应的预设运营商（自定义后缀或未命中返回 null） */
    fun matchIspByCarrier(carrier: String): IspOption? {
        val normalized = SchoolProfiles.normalizeSuffix(carrier)
        return ispOptions.firstOrNull { it.suffix.equals(normalized, ignoreCase = true) }
    }

    /** 根据当前后缀获取默认回连 SSID（未命中返回默认电信/首项 SSID） */
    fun defaultSsidForCarrier(carrier: String): String {
        val matched = matchIspByCarrier(carrier)
        if (matched != null) return matched.defaultSsid
        return ispOptions.firstOrNull { it.id == defaultIspId }?.defaultSsid
            ?: ispOptions.firstOrNull()?.defaultSsid.orEmpty()
    }
}

/**
 * 南京艺术学院（NUA）默认 Dr.COM 配置模板。
 * 移动（NUA-CMCC）与电信（NUA-@f-Young）共用同一套 Dr.COM 4.2.1 网关。
 */
object NuaDefaultProfile {
    val profile = SchoolProfile(
        schoolId = "nua",
        schoolName = "南京艺术学院",
        gatewayHost = "10.255.255.2",
        gatewayPort = "801",
        loginPath = "/eportal/portal/login",
        probePath = "/a79.htm",
        referer = "http://10.255.255.2/",
        callback = "dr1003",
        accountPrefix = ",1,",
        wlanAcName = "nua_me60",
        jsVersion = "4.2.1",
        terminalType = "2",
        ispOptions = listOf(
            IspOption(
                id = "telecom",
                displayName = "中国电信",
                suffix = "@njxy",
                defaultSsid = "NUA-@f-Young",
            ),
            IspOption(
                id = "cmcc",
                displayName = "中国移动",
                suffix = "@cmcc",
                defaultSsid = "NUA-CMCC",
            ),
            IspOption(
                id = "unicom",
                displayName = "中国联通",
                suffix = "@unicom",
                defaultSsid = "NUA-Unicom",
            ),
            IspOption(
                id = "campus",
                displayName = "校园网 / 无后缀",
                suffix = "",
                defaultSsid = "NUA",
            ),
        ),
        defaultIspId = "telecom",
        // 严格只认「已在线」，防止把「运营商账号在线数超出限制」误判为成功
        alreadyOnlineKeywords = listOf("已在线"),
        credentialErrorKeywords = listOf("密码错误", "账号错误"),
        credentialErrorRetCodes = setOf(1),
    )
}

/** 配置模板注册与辅助工具 */
object SchoolProfiles {
    val default: SchoolProfile get() = NuaDefaultProfile.profile

    /**
     * 规范化运营商后缀：
     * - 空或空白 -> ""
     * - 兼容旧版未带 @ 的写法（如 "njxy" -> "@njxy"）
     * - 已带 @ 的保持不变（如 "@cmcc" -> "@cmcc"）
     */
    fun normalizeSuffix(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("@")) trimmed else "@$trimmed"
    }
}
