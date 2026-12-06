package com.nua.campusauth.probe

import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * 协议探测隐私脱敏器（纯内存态，不落盘）。
 *
 * 执行两重强脱敏：
 * 1. 所有页面 `<input type="password">` 实际输入值及其 URL 编码变体替换为 `***REDACTED***`；
 * 2. URL Query / POST Body / JSON 中的常见密码键名强制替换为 `***REDACTED***`；
 * 3. 可选开启「同时隐藏学号/账号」（默认开启），将输入账号与常见账号字段替换为 `***USER***`。
 */
class ProbeSanitizer {

    companion object {
        const val REDACTED_PASSWORD = "***REDACTED***"
        const val REDACTED_USER = "***USER***"

        // 常见密码键名（URL Query / Form / JSON）
        private val PASSWORD_KEY_PATTERN = Regex(
            pattern = "(?i)(?:^|[?&\\s,;])(user_password|user_pwd|userpwd|login_pwd|login_password|pass_word|password|passwd|upass|upwd|pwd|pass)=([^&#\\s]*)"
        )
        private val PASSWORD_JSON_PATTERN = Regex(
            pattern = "(?i)\"([^\"]*(?:user_password|password|passwd|upass|upwd|pwd|pass)[^\"]*)\"\\s*:\\s*\"([^\"]*)\""
        )

        // 常见账号/学号键名
        private val ACCOUNT_KEY_PATTERN = Regex(
            pattern = "(?i)(?:^|[?&\\s,;])(user_account|user_id|userid|username|account|login_user|DDDDD|stuid|uname|user|uid)=([^&#\\s]*)"
        )
        private val ACCOUNT_JSON_PATTERN = Regex(
            pattern = "(?i)\"(user_account|user_id|userid|username|account|login_user|DDDDD|stuid|uname|user|uid)\"\\s*:\\s*\"([^\"]*)\""
        )

        private val SENSITIVE_HEADER_KEYS = setOf("authorization", "cookie", "set-cookie", "x-auth-token")
    }

    // 使用 inputKey -> value 映射记录，避免逐字打字时把 1~2 位短字符存成全局替换词
    private val passwordByInput = ConcurrentHashMap<String, String>()
    private val accountByInput = ConcurrentHashMap<String, String>()

    fun recordPasswordInput(inputKey: String, value: String) {
        if (value.isBlank()) {
            passwordByInput.remove(inputKey)
        } else {
            passwordByInput[inputKey] = value
        }
    }

    fun recordAccountInput(inputKey: String, value: String) {
        if (value.isBlank()) {
            accountByInput.remove(inputKey)
        } else {
            accountByInput[inputKey] = value
        }
    }

    fun clear() {
        passwordByInput.clear()
        accountByInput.clear()
    }

    /** 对任意文本（URL、Body、Response）执行双重脱敏 */
    fun sanitize(text: String, hideAccount: Boolean): String {
        if (text.isEmpty()) return ""
        var out = text

        // 第一重（键值正则）：覆盖短密码、空/编码前后常见参数
        out = PASSWORD_KEY_PATTERN.replace(out) { m ->
            val rawMatch = m.value
            val eqIdx = rawMatch.indexOf('=')
            rawMatch.substring(0, eqIdx + 1) + REDACTED_PASSWORD
        }
        out = PASSWORD_JSON_PATTERN.replace(out) { m ->
            "\"${m.groupValues[1]}\":\"$REDACTED_PASSWORD\""
        }

        if (hideAccount) {
            out = ACCOUNT_KEY_PATTERN.replace(out) { m ->
                val rawMatch = m.value
                val eqIdx = rawMatch.indexOf('=')
                val prefix = rawMatch.substring(0, eqIdx + 1)
                val key = m.groupValues[1]
                val rawVal = m.groupValues[2]
                prefix + maskAccountValue(key, rawVal)
            }
            out = ACCOUNT_JSON_PATTERN.replace(out) { m ->
                val key = m.groupValues[1]
                val rawVal = m.groupValues[2]
                "\"$key\":\"${maskAccountValue(key, rawVal)}\""
            }
        }

        // 第二重（内存实际输入值精确替换）：最长优先，防子串残留或密码出现在非常规字段名里
        val pwdTokens = passwordByInput.values
            .map { it.trim() }
            .filter { it.length >= 3 }
            .flatMap { variantsFor(it) }
            .distinct()
            .sortedByDescending { it.length }
        for (token in pwdTokens) {
            if (out.contains(token)) {
                out = out.replace(token, REDACTED_PASSWORD)
            }
        }

        if (hideAccount) {
            val accTokens = accountByInput.values
                .map { it.trim() }
                .filter { it.length >= 4 }
                .flatMap { variantsFor(it) }
                .distinct()
                .sortedByDescending { it.length }
            for (token in accTokens) {
                if (out.contains(token)) {
                    out = out.replace(token, REDACTED_USER)
                }
            }
        }

        return out
    }

    fun sanitizeHeaders(headers: Map<String, String>, hideAccount: Boolean): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        headers.forEach { (k, v) ->
            val lower = k.lowercase()
            if (lower in SENSITIVE_HEADER_KEYS) {
                result[k] = REDACTED_PASSWORD
            } else if (lower in setOf("referer", "origin", "content-type", "host", "x-requested-with")) {
                result[k] = sanitize(v, hideAccount)
            }
        }
        return result
    }

    fun sanitizeRecord(record: CapturedRequestRecord, hideAccount: Boolean): SanitizedRequestEntry {
        return SanitizedRequestEntry(
            method = record.method.uppercase(),
            sanitizedUrl = sanitize(record.url, hideAccount),
            sanitizedBody = sanitize(record.body, hideAccount),
            responseSnippet = sanitize(record.responseSnippet, hideAccount),
            headers = sanitizeHeaders(record.headers, hideAccount),
            source = record.source,
        )
    }

    /** 保留 Dr.COM 前缀/运营商后缀结构（如 `,1,***USER***@cmcc` 或 `%2C1%2C***USER***%40cmcc`），隐藏学号 */
    private fun maskAccountValue(key: String, rawVal: String): String {
        if (rawVal.isBlank()) return ""
        val decoded = runCatching {
            java.net.URLDecoder.decode(rawVal, "UTF-8")
        }.getOrDefault(rawVal)

        if (key.equals("user_account", ignoreCase = true) ||
            key.equals("DDDDD", ignoreCase = true) ||
            key.equals("username", ignoreCase = true)
        ) {
            val prefixMatch = Regex("^(,[0-9]+,)(.*)$").find(decoded)
            val prefix = prefixMatch?.groupValues?.get(1).orEmpty()
            val rest = prefixMatch?.groupValues?.get(2) ?: decoded
            val atIdx = rest.indexOf('@')
            return if (atIdx >= 0) {
                val suffix = rest.substring(atIdx)
                "$prefix$REDACTED_USER$suffix"
            } else {
                "$prefix$REDACTED_USER"
            }
        }
        return REDACTED_USER
    }

    private fun variantsFor(raw: String): List<String> {
        val encoded = runCatching { URLEncoder.encode(raw, "UTF-8") }.getOrDefault(raw)
        val encodedSpace = encoded.replace("+", "%20")
        return listOf(raw, encoded, encodedSpace).distinct()
    }
}
