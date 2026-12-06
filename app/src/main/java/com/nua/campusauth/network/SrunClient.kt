package com.nua.campusauth.network

import com.nua.campusauth.data.CampusAuthRepository.LogCallback
import com.nua.campusauth.data.model.AuthConfig
import com.nua.campusauth.data.model.AuthResult
import com.nua.campusauth.data.profile.SchoolProfile
import kotlinx.coroutines.delay
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.Inet4Address
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/**
 * 深澜（Srun）校园网认证协议客户端（srun_bx1 / get_challenge + srun_portal）。
 *
 * 流程：
 * 1. 动态解析当前网关与 ac_id（支持教学楼与宿舍不同 ac_id 自动识别，默认回退配置值）
 * 2. 查询 rad_user_info 检查是否已在线
 * 3. 请求 get_challenge 获取一次性 challenge token
 * 4. 计算 HMAC-MD5(password, token)、XXTEA+自定义Base64 {SRBX1} info、SHA-1 chksum
 * 5. 提交 srun_portal 登录，命中错误码（如 E2553/E2531/E2806）立即熔断不重试
 * 6. 若学校模板配置了代拨接口（如 /v1/srun_portal_diallog），登录后自动触发代拨
 */
object SrunClient {

    private const val SRUN_B64_ALPHA =
        "LVoJPiCN2R8G90yg+hmFHuacZ1OWMnrsSTXkYpUq/3dlbfKwv6xztjI7DeBE45QA"
    private const val SRUN_N = "200"
    private const val SRUN_TYPE = "1"
    private const val ENC_VER = "srun_bx1"
    private const val PROBE_204_URL = "http://connect.rom.miui.com/generate_204"

    private val AC_ID_QUERY_REGEX = Regex("""(?:[?&])ac_id=(\d+)""", RegexOption.IGNORE_CASE)
    private val INDEX_AC_ID_REGEX = Regex("""/index_(\d+)\.html?""", RegexOption.IGNORE_CASE)
    private val HTML_REDIRECT_REGEX = Regex(
        """(?:content=["'][^"']*url=|location(?:\.href)?\s*=\s*['"]|window\.location\.replace\(['"])([^'"\s>]+)""",
        RegexOption.IGNORE_CASE,
    )

    data class PortalTarget(
        val host: String,
        val port: Int,
        val acId: String,
    )

    suspend fun authenticate(
        client: OkHttpClient,
        config: AuthConfig,
        localIp: String,
        profile: SchoolProfile,
        log: LogCallback,
    ): AuthResult {
        val fullUser = config.fullUserAccount
        val target = resolvePortalTarget(client, config, profile, log)
        val baseReferer = config.referer.trim().ifEmpty {
            if (target.port == 80) "http://${target.host}/" else "http://${target.host}:${target.port}/"
        }

        // 先检查是否已在线，避免重复提交认证
        if (checkAlreadyOnline(client, target, localIp, baseReferer)) {
            log.onLog("认证成功", "终端已在线")
            return AuthResult(
                success = true,
                message = "终端已在线",
                alreadyOnline = true,
                credentialError = false,
            )
        }

        log.onLog("发送认证", "深澜网关 ${target.host}:${target.port}（ac_id=${target.acId}）")

        val retryDelays = longArrayOf(0L, 150L, 300L, 600L, 1000L)
        var lastNetworkError: String? = null

        for (attempt in retryDelays.indices) {
            if (attempt > 0) {
                log.onLog("快速重试", "第 ${attempt + 1} 次尝试")
                delay(retryDelays[attempt])
            }
            try {
                val callback = generateCallback(config.callback.ifBlank { profile.callback })
                val challengeResp = fetchChallenge(
                    client = client,
                    target = target,
                    callback = callback,
                    username = fullUser,
                    ip = localIp,
                    referer = baseReferer,
                )
                val token = challengeResp.first
                val effectiveIp = challengeResp.second.ifBlank { localIp }
                if (token.isBlank()) {
                    return AuthResult(
                        success = false,
                        message = "获取认证 challenge 失败",
                        alreadyOnline = false,
                        credentialError = false,
                    )
                }

                val loginUrl = buildLoginHttpUrl(
                    target = target,
                    callback = callback,
                    username = fullUser,
                    password = config.password,
                    ip = effectiveIp,
                    token = token,
                )
                val loginRequest = Request.Builder()
                    .url(loginUrl)
                    .header("Referer", baseReferer)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .get()
                    .build()

                val body = client.newCall(loginRequest).execute().use { resp ->
                    resp.body?.string().orEmpty()
                }
                log.onLog("网关响应", body.take(200))

                val result = parseLoginJsonp(body, profile)
                when {
                    result.credentialError -> {
                        log.onLog("凭证错误·已停止", result.message)
                        return result
                    }
                    result.success -> {
                        if (!result.alreadyOnline && profile.srunDiallogPath.isNotBlank()) {
                            triggerDiallog(client, target, fullUser, profile.srunDiallogPath, baseReferer, log)
                        }
                        log.onLog("认证成功", result.displayMessage)
                        return result
                    }
                    else -> {
                        log.onLog("认证失败", result.message)
                        return result
                    }
                }
            } catch (e: IOException) {
                lastNetworkError = e.message ?: "网络异常"
                log.onLog("网络异常", "第 ${attempt + 1} 次：$lastNetworkError")
            }
        }

        return AuthResult(
            success = false,
            message = "网络异常（已重试）：$lastNetworkError",
            alreadyOnline = false,
            credentialError = false,
        )
    }

    /**
     * 动态解析当前网络的深澜网关地址和 ac_id（适配同一学校教学楼/宿舍可能不同 ac_id 的场景）。
     */
    private fun resolvePortalTarget(
        client: OkHttpClient,
        config: AuthConfig,
        profile: SchoolProfile,
        log: LogCallback,
    ): PortalTarget {
        val defaultHost = config.gatewayHost.trim().ifEmpty { profile.gatewayHost }
        val defaultPort = config.gatewayPort.trim().toIntOrNull()
            ?: profile.gatewayPort.toIntOrNull()
            ?: 80
        val defaultAcId = config.srunAcId.trim().ifEmpty {
            profile.srunAcId.ifBlank { "1" }
        }

        val probeClient = client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(900, TimeUnit.MILLISECONDS)
            .readTimeout(900, TimeUnit.MILLISECONDS)
            .build()

        // 1) 优先非重定向探测 204（与内置协议探测同源，能准确拿到真实入口 URL 与 ac_id）
        val redirectUrl = probeRedirect(probeClient, PROBE_204_URL)
            ?: probeRedirect(
                probeClient,
                if (defaultPort == 80) "http://$defaultHost/" else "http://$defaultHost:$defaultPort/",
            )

        if (!redirectUrl.isNullOrBlank()) {
            val parsedAcId = extractAcId(redirectUrl)
            val parsedUri = runCatching { android.net.Uri.parse(redirectUrl) }.getOrNull()
            val redirectHost = parsedUri?.host?.trim().orEmpty()
            val redirectPort = parsedUri?.port?.takeIf { it > 0 } ?: 80

            // 仅当未手动改过网关且重定向目标为内网 IP 时，才自动采用重定向网关
            val useRedirectHost = defaultHost == profile.gatewayHost && isPrivateIpv4(redirectHost)
            val finalHost = if (useRedirectHost) redirectHost else defaultHost
            val finalPort = if (useRedirectHost) redirectPort else defaultPort
            val finalAcId = parsedAcId ?: defaultAcId

            if (parsedAcId != null && parsedAcId != defaultAcId) {
                log.onLog("动态识别", "检测到当前网络 ac_id=$parsedAcId（网关 $finalHost）")
            }
            return PortalTarget(finalHost, finalPort, finalAcId)
        }

        return PortalTarget(defaultHost, defaultPort, defaultAcId)
    }

    private fun probeRedirect(probeClient: OkHttpClient, url: String): String? {
        return try {
            val req = Request.Builder().url(url).get().build()
            probeClient.newCall(req).execute().use { resp ->
                if (resp.code in 300..399) {
                    val loc = resp.header("Location")?.trim()
                    if (!loc.isNullOrBlank()) return resolveRelativeUrl(url, loc)
                }
                val body = resp.body?.string().orEmpty()
                val htmlMatch = HTML_REDIRECT_REGEX.find(body)?.groupValues?.getOrNull(1)?.trim()
                if (!htmlMatch.isNullOrBlank()) return resolveRelativeUrl(url, htmlMatch)
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveRelativeUrl(baseUrl: String, location: String): String {
        if (location.startsWith("http://", true) || location.startsWith("https://", true)) {
            return location
        }
        return runCatching { java.net.URI(baseUrl).resolve(location).toString() }.getOrDefault(location)
    }

    internal fun extractAcId(url: String): String? {
        AC_ID_QUERY_REGEX.find(url)?.groupValues?.getOrNull(1)?.let { return it }
        INDEX_AC_ID_REGEX.find(url)?.groupValues?.getOrNull(1)?.let { return it }
        return null
    }

    private fun isPrivateIpv4(host: String): Boolean {
        if (host.isBlank()) return false
        return try {
            val addr = java.net.InetAddress.getByName(host)
            addr is Inet4Address && addr.isSiteLocalAddress
        } catch (_: Exception) {
            false
        }
    }

    private fun checkAlreadyOnline(
        client: OkHttpClient,
        target: PortalTarget,
        ip: String,
        referer: String,
    ): Boolean {
        return try {
            val ts = System.currentTimeMillis()
            val url = HttpUrl.Builder()
                .scheme("http")
                .host(target.host)
                .port(target.port)
                .addPathSegments("cgi-bin/rad_user_info")
                .addQueryParameter("callback", generateCallback("jQuery"))
                .addQueryParameter("ip", ip)
                .addQueryParameter("_", ts.toString())
                .build()
            val req = Request.Builder()
                .url(url)
                .header("Referer", referer)
                .header("X-Requested-With", "XMLHttpRequest")
                .get()
                .build()
            val body = client.newCall(req).execute().use { it.body?.string().orEmpty() }
            val json = extractJsonObject(body) ?: return false
            val err = json.optString("error", "")
            val user = json.optString("user_name", "")
            err.equals("ok", ignoreCase = true) && user.isNotBlank()
        } catch (_: Exception) {
            false
        }
    }

    private fun fetchChallenge(
        client: OkHttpClient,
        target: PortalTarget,
        callback: String,
        username: String,
        ip: String,
        referer: String,
    ): Pair<String, String> {
        val ts = System.currentTimeMillis()
        val url = HttpUrl.Builder()
            .scheme("http")
            .host(target.host)
            .port(target.port)
            .addPathSegments("cgi-bin/get_challenge")
            .addQueryParameter("callback", callback)
            .addQueryParameter("username", username)
            .addQueryParameter("ip", ip)
            .addQueryParameter("_", ts.toString())
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Referer", referer)
            .header("X-Requested-With", "XMLHttpRequest")
            .get()
            .build()

        val body = client.newCall(req).execute().use { it.body?.string().orEmpty() }
        val json = extractJsonObject(body)
            ?: throw IOException("challenge 响应异常：${body.take(120)}")
        val challenge = json.optString("challenge", "")
        val clientIp = json.optString("client_ip", "")
        return challenge to clientIp
    }

    internal fun buildLoginHttpUrl(
        target: PortalTarget,
        callback: String,
        username: String,
        password: String,
        ip: String,
        token: String,
    ): HttpUrl {
        val hmd5 = hmacMd5Hex(password, token)
        val infoJson = buildInfoJson(
            username = username,
            password = password,
            ip = ip,
            acId = target.acId,
        )
        val info = encodeInfo(infoJson, token)
        val chkstr = buildString {
            append(token).append(username)
            append(token).append(hmd5)
            append(token).append(target.acId)
            append(token).append(ip)
            append(token).append(SRUN_N)
            append(token).append(SRUN_TYPE)
            append(token).append(info)
        }
        val chksum = sha1Hex(chkstr)
        val ts = System.currentTimeMillis()

        return HttpUrl.Builder()
            .scheme("http")
            .host(target.host)
            .port(target.port)
            .addPathSegments("cgi-bin/srun_portal")
            .addQueryParameter("callback", callback)
            .addQueryParameter("action", "login")
            .addQueryParameter("username", username)
            .addQueryParameter("password", "{MD5}$hmd5")
            .addQueryParameter("os", "AndroidOS")
            .addQueryParameter("name", "Smartphones/PDAs/Tablets")
            .addQueryParameter("double_stack", "0")
            .addQueryParameter("chksum", chksum)
            .addQueryParameter("info", info)
            .addQueryParameter("ac_id", target.acId)
            .addQueryParameter("ip", ip)
            .addQueryParameter("n", SRUN_N)
            .addQueryParameter("type", SRUN_TYPE)
            .addQueryParameter("_", ts.toString())
            .build()
    }

    private fun triggerDiallog(
        client: OkHttpClient,
        target: PortalTarget,
        username: String,
        diallogPath: String,
        referer: String,
        log: LogCallback,
    ) {
        try {
            val builder = HttpUrl.Builder()
                .scheme("http")
                .host(target.host)
                .port(target.port)
            diallogPath.split('/').filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
            val url = builder.addQueryParameter("username", username).build()

            val req = Request.Builder()
                .url(url)
                .header("Referer", referer)
                .header("X-Requested-With", "XMLHttpRequest")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return
                val body = resp.body?.string().orEmpty()
                val json = extractJsonObject(body) ?: return
                val msg = json.optString("message", "")
                if (msg.isNotBlank()) {
                    log.onLog("运营商代拨", msg)
                }
            }
        } catch (_: Exception) {
            // 部分学校没有代拨接口，静默跳过即可
        }
    }

    internal fun parseLoginJsonp(raw: String, profile: SchoolProfile): AuthResult {
        val json = extractJsonObject(raw) ?: return AuthResult(
            success = false,
            message = "网关响应格式异常：$raw",
            alreadyOnline = false,
            credentialError = false,
        )

        val ecode = json.optString("ecode", "").trim()
        val error = json.optString("error", "").trim()
        val res = json.optString("res", "").trim()
        val errorMsg = json.optString("error_msg", "").trim()
        val sucMsg = json.optString("suc_msg", "").trim()
        val accessToken = json.optString("access_token", "").trim()
        val serverFlag = if (json.has("ServerFlag")) json.optInt("ServerFlag", -1) else -1

        val isExplicitError = error.equals("login_error", ignoreCase = true) ||
            res.equals("login_error", ignoreCase = true) ||
            (ecode.isNotEmpty() && ecode != "0")

        val rawSuccess = !isExplicitError && (
            error.equals("ok", ignoreCase = true) ||
                res.equals("ok", ignoreCase = true) ||
                sucMsg.isNotEmpty() ||
                accessToken.isNotEmpty() ||
                serverFlag == 0
            )

        val displayMsg = when {
            errorMsg.isNotEmpty() -> errorMsg
            sucMsg.isNotEmpty() -> sucMsg
            rawSuccess -> "认证成功"
            error.isNotEmpty() -> error
            else -> raw.take(120)
        }

        val alreadyOnline = profile.alreadyOnlineKeywords.any {
            displayMsg.contains(it, ignoreCase = true) || ecode.equals(it, ignoreCase = true)
        }
        val success = rawSuccess || alreadyOnline
        val credentialError = !success && (
            ecode in profile.credentialErrorCodes ||
                profile.credentialErrorKeywords.any { displayMsg.contains(it, ignoreCase = true) }
            )

        return AuthResult(
            success = success,
            message = displayMsg,
            retCode = ecode.removePrefix("E").toIntOrNull() ?: 0,
            alreadyOnline = alreadyOnline,
            credentialError = credentialError,
        )
    }

    private fun extractJsonObject(raw: String): JSONObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull()
    }

    private fun generateCallback(prefix: String): String {
        val base = prefix.trim().ifEmpty { "jQuery" }
        val randDigits = buildString {
            repeat(16) { append(Random.nextInt(10)) }
        }
        return "${base}1124${randDigits}_${System.currentTimeMillis()}"
    }

    internal fun buildInfoJson(
        username: String,
        password: String,
        ip: String,
        acId: String,
    ): String {
        return buildString {
            append("{\"username\":\"").append(escapeJson(username))
            append("\",\"password\":\"").append(escapeJson(password))
            append("\",\"ip\":\"").append(escapeJson(ip))
            append("\",\"acid\":\"").append(escapeJson(acId))
            append("\",\"enc_ver\":\"").append(ENC_VER).append("\"}")
        }
    }

    private fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    internal fun hmacMd5Hex(message: String, key: String): String {
        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacMD5"))
        return bytesToHex(mac.doFinal(message.toByteArray(Charsets.UTF_8)))
    }

    internal fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
        return bytesToHex(digest.digest(input.toByteArray(Charsets.UTF_8)))
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    /**
     * 深澜 `{SRBX1}` 加密：XXTEA 变形（xEncode） + 自定义码表 Base64。
     */
    internal fun encodeInfo(infoJson: String, token: String): String {
        val encrypted = xEncodeBytes(
            strBytes = infoJson.toByteArray(Charsets.UTF_8),
            keyBytes = token.toByteArray(Charsets.UTF_8),
        )
        return "{SRBX1}${customBase64Encode(encrypted)}"
    }

    private fun xEncodeBytes(strBytes: ByteArray, keyBytes: ByteArray): ByteArray {
        if (strBytes.isEmpty()) return ByteArray(0)
        val v = packLittleEndianInts(strBytes, appendLength = true)
        var k = packLittleEndianInts(keyBytes, appendLength = false)
        if (k.size < 4) k = k.copyOf(4)

        val n = v.size - 1
        var z = v[n]
        var y: Int
        val c = 0x9E3779B9.toInt()
        var q = 6 + 52 / (n + 1)
        var d = 0
        while (q-- > 0) {
            d += c
            val e = (d ushr 2) and 3
            var p = 0
            while (p < n) {
                y = v[p + 1]
                var m = (z ushr 5) xor (y shl 2)
                m += ((y ushr 3) xor (z shl 4)) xor (d xor y)
                m += k[(p and 3) xor e] xor z
                v[p] = v[p] + m
                z = v[p]
                p++
            }
            y = v[0]
            var m = (z ushr 5) xor (y shl 2)
            m += ((y ushr 3) xor (z shl 4)) xor (d xor y)
            m += k[(p and 3) xor e] xor z
            v[n] = v[n] + m
            z = v[n]
        }

        val out = ByteArray(v.size * 4)
        for (i in v.indices) {
            val word = v[i]
            val offset = i * 4
            out[offset] = (word and 0xFF).toByte()
            out[offset + 1] = ((word ushr 8) and 0xFF).toByte()
            out[offset + 2] = ((word ushr 16) and 0xFF).toByte()
            out[offset + 3] = ((word ushr 24) and 0xFF).toByte()
        }
        return out
    }

    private fun packLittleEndianInts(bytes: ByteArray, appendLength: Boolean): IntArray {
        val intCount = (bytes.size + 3) ushr 2
        val result = IntArray(if (appendLength) intCount + 1 else intCount)
        var i = 0
        while (i < bytes.size) {
            val idx = i ushr 2
            val shift = (i and 3) shl 3
            result[idx] = result[idx] or ((bytes[i].toInt() and 0xFF) shl shift)
            i++
        }
        if (appendLength) {
            result[intCount] = bytes.size
        }
        return result
    }

    internal fun customBase64Encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(SRUN_B64_ALPHA[(triple ushr 18) and 0x3F])
            sb.append(SRUN_B64_ALPHA[(triple ushr 12) and 0x3F])
            sb.append(if (hasB1) SRUN_B64_ALPHA[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (hasB2) SRUN_B64_ALPHA[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }
}
