package com.nua.campusauth.probe

import org.json.JSONArray
import org.json.JSONObject

/**
 * 校园网认证厂商/协议指纹枚举。
 */
enum class DetectedVendor(
    val displayName: String,
    val summary: String,
) {
    DRCOM_EPORTAL(
        displayName = "Dr.COM ePortal",
        summary = "识别为 Dr.COM ePortal 协议，已自动解析登录参数并生成配置草稿。",
    ),
    DRCOM_LEGACY(
        displayName = "Dr.COM 传统网页版",
        summary = "识别为 Dr.COM 传统表单 POST 协议（含 DDDDD / upass / 0MKKey）。",
    ),
    RUIJIE(
        displayName = "锐捷 ePortal",
        summary = "识别为锐捷 ePortal 认证协议（含 eportal/InterFace.do 或 queryString）。",
    ),
    SRUN(
        displayName = "深澜 Srun",
        summary = "识别为深澜 Srun 挑战认证协议（含 get_challenge / srun_portal）。",
    ),
    UNSUPPORTED_INTERACTIVE(
        displayName = "含交互验证 / 扫码",
        summary = "该校可能包含验证码/扫码认证，暂不适合纯静默自动登录。",
    ),
    UNKNOWN(
        displayName = "未知协议",
        summary = "暂未命中常见指纹，已保留脱敏抓包样本供后续人工分析适配。",
    ),
}

/**
 * 单条原始网络请求/表单提交记录（尚未做展示/导出前裁剪，内存临时保存）。
 */
data class CapturedRequestRecord(
    val timestampMs: Long,
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String = "",
    val responseSnippet: String = "",
    val source: String = "WEBVIEW",
)

/**
 * 脱敏后用于导出诊断报告的请求条目。
 */
data class SanitizedRequestEntry(
    val method: String,
    val sanitizedUrl: String,
    val sanitizedBody: String,
    val responseSnippet: String,
    val headers: Map<String, String> = emptyMap(),
    val source: String = "WEBVIEW",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("method", method)
        put("sanitizedUrl", sanitizedUrl)
        if (sanitizedBody.isNotBlank()) put("sanitizedBody", sanitizedBody)
        if (responseSnippet.isNotBlank()) put("responseSnippet", responseSnippet)
        if (headers.isNotEmpty()) {
            put("headers", JSONObject().apply {
                headers.forEach { (k, v) -> put(k, v) }
            })
        }
    }
}

/**
 * HTTP Probe 第一阶段探测结果。
 */
data class HttpProbeResult(
    val probeTargetUrl: String = "",
    val statusCode: Int = 0,
    val alreadyOnline: Boolean = false,
    val redirectUrl: String? = null,
    val gatewayIp: String? = null,
    val localWifiIp: String? = null,
    val ssid: String? = null,
    val queryParams: Map<String, String> = emptyMap(),
    val htmlSnippet: String = "",
    val error: String? = null,
)

/**
 * 页面交互特征检测（验证码、短信验证码、微信/扫码登录）。
 */
data class PageInteractiveHints(
    val hasCaptcha: Boolean = false,
    val hasSmsCode: Boolean = false,
    val hasQrLogin: Boolean = false,
    val reason: String = "",
) {
    val isUnsupportedInteractive: Boolean
        get() = hasCaptcha || hasSmsCode || hasQrLogin
}

/**
 * 精简诊断报告（控制 JSON 输出在 2~5 KB 之间，便于提交适配）。
 */
data class ProbeDiagnosticReport(
    val appVersion: String,
    val detectedVendor: DetectedVendor,
    val ssid: String,
    val localWifiIp: String,
    val probeRedirectUrl: String,
    val capturedRequests: List<SanitizedRequestEntry>,
    val draftSchoolProfile: JSONObject?,
    val interactiveHint: String = "",
) {
    fun toPrettyJson(maxBytes: Int = 4600): String {
        val base = buildJson(capturedRequests, responseLimit = 400)
        val formatted = base.toString(2)
        if (formatted.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            return formatted
        }
        // 超出上限时逐步收紧响应片段长度与条数，确保整体始终控制在 2~5 KB 以内
        val tighter = buildJson(capturedRequests.take(10), responseLimit = 180).toString(2)
        if (tighter.toByteArray(Charsets.UTF_8).size <= maxBytes) {
            return tighter
        }
        return buildJson(capturedRequests.take(8), responseLimit = 80).toString(2)
    }

    private fun buildJson(entries: List<SanitizedRequestEntry>, responseLimit: Int): JSONObject {
        return JSONObject().apply {
            put("appVersion", appVersion)
            put("detectedVendor", detectedVendor.name)
            put("ssid", ssid)
            put("localWifiIp", localWifiIp)
            put("probeRedirectUrl", probeRedirectUrl)
            if (interactiveHint.isNotBlank()) {
                put("interactiveHint", interactiveHint)
            }
            put("capturedRequests", JSONArray().apply {
                entries.forEach { entry ->
                    val trimmed = if (entry.responseSnippet.length > responseLimit) {
                        entry.copy(responseSnippet = entry.responseSnippet.take(responseLimit) + "…")
                    } else {
                        entry
                    }
                    put(trimmed.toJson())
                }
            })
            put("draftSchoolProfile", draftSchoolProfile ?: JSONObject.NULL)
        }
    }
}
