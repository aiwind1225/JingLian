package com.nua.campusauth.probe

/**
 * 第五步：将抓包记录脱敏、去重并裁剪为 2~5 KB 精简诊断报告。
 */
object ProbeReportBuilder {

    private val HIGH_VALUE_URL_KEYWORDS = listOf(
        "login", "auth", "portal", "eportal", "interface", "srun",
        "cgi-bin", "get_challenge", "a79.htm", "dr1003", "user_account",
    )

    fun build(
        appVersion: String,
        probeResult: HttpProbeResult?,
        capturedRequests: List<CapturedRequestRecord>,
        interactiveHints: PageInteractiveHints,
        sanitizer: ProbeSanitizer,
        hideAccount: Boolean,
    ): ProbeDiagnosticReport {
        val outcome = VendorFingerprintAnalyzer.analyze(
            probeResult = probeResult,
            capturedRequests = capturedRequests,
            interactiveHints = interactiveHints,
        )

        // 先脱敏，再按 (method + sanitizedUrl + sanitizedBody) 去重并保留响应最全的一条
        val deduped = linkedMapOf<String, Pair<CapturedRequestRecord, SanitizedRequestEntry>>()
        capturedRequests.forEach { raw ->
            val sanitized = sanitizer.sanitizeRecord(raw, hideAccount = hideAccount)
            val key = "${sanitized.method}|${sanitized.sanitizedUrl}|${sanitized.sanitizedBody}"
            val existing = deduped[key]
            if (existing == null ||
                sanitized.responseSnippet.length >= existing.second.responseSnippet.length
            ) {
                deduped[key] = raw to sanitized
            }
        }

        // 按重要度 + 时间倒序保留最关键的 10~15 条（先筛选高价值认证/POST/XHR/FORM，再按最新倒序）
        val sortedEntries = deduped.values
            .sortedWith(
                compareByDescending<Pair<CapturedRequestRecord, SanitizedRequestEntry>> { (raw, sanitized) ->
                    scorePriority(raw, sanitized)
                }.thenByDescending { (raw, _) -> raw.timestampMs },
            )
            .take(12)
            .sortedByDescending { (raw, _) -> raw.timestampMs }
            .map { it.second }

        val sanitizedRedirectUrl = sanitizer.sanitize(
            probeResult?.redirectUrl.orEmpty(),
            hideAccount = hideAccount,
        )

        return ProbeDiagnosticReport(
            appVersion = appVersion,
            detectedVendor = outcome.vendor,
            ssid = probeResult?.ssid.orEmpty(),
            localWifiIp = probeResult?.localWifiIp.orEmpty(),
            probeRedirectUrl = sanitizedRedirectUrl,
            capturedRequests = sortedEntries,
            draftSchoolProfile = outcome.draftSchoolProfile,
            interactiveHint = outcome.interactiveHint,
        )
    }

    private fun scorePriority(raw: CapturedRequestRecord, sanitized: SanitizedRequestEntry): Int {
        var score = 0
        if (raw.source in setOf("FETCH", "XHR", "FORM")) score += 40
        if (sanitized.method == "POST") score += 30
        if (sanitized.sanitizedBody.isNotBlank()) score += 20
        val lower = sanitized.sanitizedUrl.lowercase()
        if (HIGH_VALUE_URL_KEYWORDS.any { lower.contains(it) }) score += 25
        if (sanitized.responseSnippet.isNotBlank()) score += 10
        return score
    }
}
