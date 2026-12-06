package com.nua.campusauth.probe

import com.nua.campusauth.data.profile.SchoolProfiles
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * 第三步：自动厂商指纹识别与 Dr.COM ePortal 配置草稿生成器。
 */
object VendorFingerprintAnalyzer {

    data class AnalysisOutcome(
        val vendor: DetectedVendor,
        val draftSchoolProfile: JSONObject?,
        val interactiveHint: String = "",
    )

    fun analyze(
        probeResult: HttpProbeResult?,
        capturedRequests: List<CapturedRequestRecord>,
        interactiveHints: PageInteractiveHints,
    ): AnalysisOutcome {
        val redirectUrl = probeResult?.redirectUrl.orEmpty()
        val combinedSignal = buildString {
            append(redirectUrl).append('\n')
            append(probeResult?.htmlSnippet.orEmpty()).append('\n')
            capturedRequests.forEach { r ->
                append(r.url).append('\n')
                append(r.body).append('\n')
                append(r.responseSnippet).append('\n')
            }
        }

        // 1. 图形验证码 / 短信验证码 / 微信扫码特征检测（优先级高于未知，若页面明确要求交互验证则直接警示）
        val interactiveUrlSignal = capturedRequests.any { req ->
            val u = req.url.lowercase()
            u.contains("captcha") || u.contains("verifycode") || u.contains("validcode") ||
                u.contains("smscode") || u.contains("wxlogin")
        }
        if (interactiveHints.isUnsupportedInteractive || interactiveUrlSignal) {
            val detail = interactiveHints.reason.ifBlank { "检测到验证码/扫码请求特征" }
            return AnalysisOutcome(
                vendor = DetectedVendor.UNSUPPORTED_INTERACTIVE,
                draftSchoolProfile = null,
                interactiveHint = detail,
            )
        }

        // 2. Dr.COM ePortal：命中 /eportal/portal/login、a79.htm、dr1003 或 user_account
        val isDrcomEportal = combinedSignal.contains("/eportal/portal/login", ignoreCase = true) ||
            combinedSignal.contains("a79.htm", ignoreCase = true) ||
            combinedSignal.contains("dr1003", ignoreCase = true) ||
            combinedSignal.contains("user_account", ignoreCase = true)
        if (isDrcomEportal) {
            val draft = buildDrcomEportalDraft(probeResult, capturedRequests)
            return AnalysisOutcome(
                vendor = DetectedVendor.DRCOM_EPORTAL,
                draftSchoolProfile = draft,
            )
        }

        // 3. Dr.COM 传统网页版：命中 POST 字段 DDDDD、upass、0MKKey
        val isDrcomLegacy = capturedRequests.any { req ->
            val payload = "${req.url}\n${req.body}"
            payload.contains("DDDDD", ignoreCase = false) ||
                payload.contains("upass", ignoreCase = true) ||
                payload.contains("0MKKey", ignoreCase = false)
        } || (
            combinedSignal.contains("DDDDD", ignoreCase = false) &&
                combinedSignal.contains("0MKKey", ignoreCase = false)
            )
        if (isDrcomLegacy) {
            return AnalysisOutcome(
                vendor = DetectedVendor.DRCOM_LEGACY,
                draftSchoolProfile = null,
            )
        }

        // 4. 锐捷 ePortal：命中 eportal/InterFace.do 或 queryString
        val isRuijie = combinedSignal.contains("eportal/InterFace.do", ignoreCase = true) ||
            combinedSignal.contains("InterFace.do", ignoreCase = true) ||
            combinedSignal.contains("queryString=", ignoreCase = true)
        if (isRuijie) {
            return AnalysisOutcome(
                vendor = DetectedVendor.RUIJIE,
                draftSchoolProfile = null,
            )
        }

        // 5. 深澜 Srun：命中 /cgi-bin/get_challenge 或 /cgi-bin/srun_portal
        val isSrun = combinedSignal.contains("/cgi-bin/get_challenge", ignoreCase = true) ||
            combinedSignal.contains("/cgi-bin/srun_portal", ignoreCase = true)
        if (isSrun) {
            return AnalysisOutcome(
                vendor = DetectedVendor.SRUN,
                draftSchoolProfile = null,
            )
        }

        return AnalysisOutcome(
            vendor = DetectedVendor.UNKNOWN,
            draftSchoolProfile = null,
        )
    }

    /**
     * 从捕获到的 Dr.COM ePortal 登录请求与跳转 URL 中自动解析参数，生成 SchoolProfile 草稿 JSON。
     * 注意：提取前缀/后缀模板时剥离真实学号，防止草稿含明文隐私。
     */
    private fun buildDrcomEportalDraft(
        probeResult: HttpProbeResult?,
        capturedRequests: List<CapturedRequestRecord>,
    ): JSONObject {
        val loginReq = capturedRequests.lastOrNull { req ->
            req.url.contains("/eportal/portal/login", ignoreCase = true)
        } ?: capturedRequests.lastOrNull { req ->
            req.url.contains("user_account", ignoreCase = true) ||
                req.body.contains("user_account", ignoreCase = true)
        }

        val loginHttpUrl = loginReq?.url?.toHttpUrlOrNull()
        val redirectHttpUrl = probeResult?.redirectUrl?.toHttpUrlOrNull()
        val baseHttpUrl = loginHttpUrl ?: redirectHttpUrl

        val gatewayHost = baseHttpUrl?.host ?: probeResult?.gatewayIp.orEmpty()
        val gatewayPort = baseHttpUrl?.port?.toString() ?: "801"
        val loginPath = loginHttpUrl?.encodedPath?.ifBlank { "/eportal/portal/login" }
            ?: "/eportal/portal/login"

        // 解析 Query 与 Form Body 参数
        val allParams = linkedMapOf<String, String>()
        redirectHttpUrl?.let { u ->
            for (i in 0 until u.querySize) {
                allParams[u.queryParameterName(i)] = u.queryParameterValue(i).orEmpty()
            }
        }
        loginHttpUrl?.let { u ->
            for (i in 0 until u.querySize) {
                allParams[u.queryParameterName(i)] = u.queryParameterValue(i).orEmpty()
            }
        }
        if (loginReq != null && loginReq.body.contains("=")) {
            parseFormEncoded(loginReq.body).forEach { (k, v) ->
                if (v.isNotBlank() || k !in allParams) allParams[k] = v
            }
        }

        val callback = allParams["callback"]?.ifBlank { "dr1003" } ?: "dr1003"
        val wlanAcName = allParams["wlan_ac_name"] ?: allParams["wlanacname"] ?: ""
        val terminalType = allParams["terminal_type"]?.ifBlank { "2" } ?: "2"
        val jsVersion = allParams["jsVersion"]?.ifBlank { "4.2.1" } ?: "4.2.1"

        val rawUserAccount = allParams["user_account"].orEmpty()
        val (accountPrefix, detectedSuffix) = extractAccountTemplate(rawUserAccount)

        val referer = loginReq?.headers?.entries
            ?.firstOrNull { it.key.equals("referer", ignoreCase = true) }
            ?.value
            ?: if (gatewayHost.isNotBlank()) "http://$gatewayHost/" else ""

        val gatewayUrl = if (gatewayHost.isNotBlank()) {
            "http://$gatewayHost:$gatewayPort$loginPath"
        } else {
            ""
        }

        val probePath = if (capturedRequests.any { it.url.contains("a79.htm", ignoreCase = true) } ||
            probeResult?.redirectUrl?.contains("a79.htm", ignoreCase = true) == true
        ) {
            "/a79.htm"
        } else {
            "/"
        }

        val ssid = probeResult?.ssid.orEmpty()
        val ispArray = JSONArray().apply {
            if (detectedSuffix.isNotEmpty() || ssid.isNotEmpty()) {
                put(
                    JSONObject().apply {
                        put("id", "detected")
                        put("displayName", "探测到的接入方式")
                        put("suffix", detectedSuffix)
                        put("defaultSsid", ssid)
                    },
                )
            }
        }

        return JSONObject().apply {
            put("gatewayUrl", gatewayUrl)
            put("campusSsid", ssid)
            put("gatewayHost", gatewayHost)
            put("gatewayPort", gatewayPort)
            put("loginPath", loginPath)
            put("probePath", probePath)
            put("referer", referer)
            put("callback", callback)
            put("accountPrefix", accountPrefix)
            put("accountSuffixTemplate", detectedSuffix)
            put("accountTemplate", "$accountPrefix{username}$detectedSuffix")
            put("wlanAcName", wlanAcName)
            put("terminalType", terminalType)
            put("jsVersion", jsVersion)
            put("ispOptions", ispArray)
        }
    }

    /**
     * 从类似 `,1,B260000000@cmcc` 的参数中仅提取前缀 `,1,` 与后缀 `@cmcc`，丢弃真实学号。
     */
    internal fun extractAccountTemplate(rawUserAccount: String): Pair<String, String> {
        if (rawUserAccount.isBlank()) return ",1," to ""
        val decoded = runCatching {
            java.net.URLDecoder.decode(rawUserAccount, "UTF-8")
        }.getOrDefault(rawUserAccount).trim()

        val prefixMatch = Regex("^(,[0-9]+,)(.*)$").find(decoded)
        val prefix = prefixMatch?.groupValues?.get(1) ?: ""
        val rest = prefixMatch?.groupValues?.get(2) ?: decoded

        val atIdx = rest.indexOf('@')
        val suffix = if (atIdx >= 0) {
            SchoolProfiles.normalizeSuffix(rest.substring(atIdx))
        } else {
            ""
        }
        return prefix to suffix
    }

    private fun parseFormEncoded(body: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        body.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = runCatching { java.net.URLDecoder.decode(pair.substring(0, idx), "UTF-8") }
                    .getOrDefault(pair.substring(0, idx))
                val v = runCatching { java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }
                    .getOrDefault(pair.substring(idx + 1))
                map[k] = v
            }
        }
        return map
    }
}
