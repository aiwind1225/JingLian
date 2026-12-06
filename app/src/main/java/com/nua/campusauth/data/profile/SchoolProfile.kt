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

/** 认证协议类型 */
enum class AuthProtocol {
    DRCOM_EPORTAL,
    SRUN,
}

/**
 * 高校认证配置模板（为后续多高校扩展预留配置化数据结构）。
 * 网关参数、登录协议字段、运营商列表以及结果判断关键词均通过此配置驱动。
 */
data class SchoolProfile(
    val schoolId: String,
    val schoolName: String,
    val shortName: String = schoolName,
    val protocol: AuthProtocol = AuthProtocol.DRCOM_EPORTAL,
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
    val srunAcId: String = "",
    val srunDiallogPath: String = "",
    val ssidPrefixes: List<String> = emptyList(),
    val defaultDisplaySsid: String = "",
    val ispOptions: List<IspOption>,
    val defaultIspId: String,
    val alreadyOnlineKeywords: List<String>,
    val credentialErrorKeywords: List<String>,
    val credentialErrorRetCodes: Set<Int>,
    val credentialErrorCodes: Set<String> = emptySet(),
) {
    /** 所有预设校园网 SSID（去重且非空），用于无定位权限环境下的多 SSID 识别 */
    val presetSsids: List<String>
        get() = ispOptions.map { it.defaultSsid }.filter { it.isNotBlank() }.distinct()

    /** 判断实际连接的 SSID 是否属于该高校校园网（精确匹配预设或命中前缀，如 CUZ-） */
    fun matchesSsid(ssid: String?): Boolean {
        val candidate = ssid?.trim().orEmpty()
        if (candidate.isEmpty()) return false
        if (presetSsids.any { it.equals(candidate, ignoreCase = true) }) return true
        return ssidPrefixes.any { prefix ->
            prefix.isNotBlank() && candidate.startsWith(prefix, ignoreCase = true)
        }
    }

    /** 根据当前后缀匹配对应的预设运营商（自定义后缀或未命中返回 null） */
    fun matchIspByCarrier(carrier: String): IspOption? {
        val normalized = SchoolProfiles.normalizeSuffix(carrier)
        return ispOptions.firstOrNull { it.suffix.equals(normalized, ignoreCase = true) }
    }

    /** 根据当前后缀获取默认回连 SSID（未命中返回默认/首项 SSID） */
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
        shortName = "南艺",
        protocol = AuthProtocol.DRCOM_EPORTAL,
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

/**
 * 浙江传媒学院（CUZ）深澜（Srun）配置模板。
 * 教学楼统一 SSID 为 `CUZ-STU`，宿舍为 `CUZ-<楼号>-<寝室号>`，均命中 `CUZ-` 前缀。
 */
object CuzDefaultProfile {
    val profile = SchoolProfile(
        schoolId = "cuz",
        schoolName = "浙江传媒学院",
        shortName = "浙传",
        protocol = AuthProtocol.SRUN,
        gatewayHost = "10.1.254.72",
        gatewayPort = "80",
        loginPath = "/cgi-bin/srun_portal",
        probePath = "/v1/srun_portal_detect",
        referer = "http://10.1.254.72/",
        callback = "jQuery",
        accountPrefix = "",
        wlanAcName = "",
        jsVersion = "",
        terminalType = "",
        srunAcId = "12",
        srunDiallogPath = "/v1/srun_portal_diallog",
        ssidPrefixes = listOf("CUZ-"),
        defaultDisplaySsid = "CUZ-*（教学楼 / 宿舍）",
        ispOptions = listOf(
            IspOption(
                id = "cmcc",
                displayName = "中国移动",
                suffix = "@cmcc",
                defaultSsid = "CUZ-STU",
            ),
            IspOption(
                id = "telecom",
                displayName = "中国电信",
                suffix = "@chinanet",
                defaultSsid = "CUZ-STU",
            ),
            IspOption(
                id = "unicom",
                displayName = "中国联通",
                suffix = "@unicom",
                defaultSsid = "CUZ-STU",
            ),
            IspOption(
                id = "student",
                displayName = "CUZ-XS",
                suffix = "@student",
                defaultSsid = "CUZ-STU",
            ),
            IspOption(
                id = "teacher",
                displayName = "CUZ-JS",
                suffix = "@teacher",
                defaultSsid = "CUZ-STU",
            ),
        ),
        defaultIspId = "cmcc",
        alreadyOnlineKeywords = listOf("已在线", "already online", "E2620"),
        credentialErrorKeywords = listOf(
            "Password is error",
            "User not found",
            "Products is not found",
            "密码错误",
            "用户不存在",
            "找不到符合条件的产品",
        ),
        credentialErrorRetCodes = emptySet(),
        credentialErrorCodes = setOf("E2553", "E2531", "E2806", "E2532", "E2901"),
    )
}

/** 配置模板注册与辅助工具 */
object SchoolProfiles {
    val default: SchoolProfile get() = NuaDefaultProfile.profile

    val all: List<SchoolProfile> = listOf(
        NuaDefaultProfile.profile,
        CuzDefaultProfile.profile,
    )

    fun byId(schoolId: String?): SchoolProfile {
        val trimmed = schoolId?.trim().orEmpty()
        return all.firstOrNull { it.schoolId.equals(trimmed, ignoreCase = true) } ?: default
    }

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
