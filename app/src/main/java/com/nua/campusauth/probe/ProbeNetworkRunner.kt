package com.nua.campusauth.probe

import android.content.Context
import com.nua.campusauth.network.NetworkBinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 第一步：通过 Wi-Fi 网卡 socketFactory 发起不自动跳转的 HTTP Probe，
 * 捕获学校网关返回的 302 Location 或 HTML script/meta 跳转目标。
 */
object ProbeNetworkRunner {

    private val DEFAULT_PROBE_URLS = listOf(
        "http://connect.rom.miui.com/generate_204",
        "http://1.1.1.1",
    )

    private val META_REFRESH_REGEX = Regex(
        pattern = """(?is)<meta[^>]+http-equiv\s*=\s*["']?refresh["']?[^>]+content\s*=\s*["'][^"']*url\s*=\s*([^"'>\s]+)"""
    )

    private val JS_REDIRECT_REGEX = Regex(
        pattern = """(?is)(?:window\.|top\.|self\.)?location(?:\.href)?\s*=\s*["']([^"']+)["']|location\.replace\(\s*["']([^"']+)["']\s*\)"""
    )

    suspend fun probePortalEntry(
        context: Context,
        manualUrl: String? = null,
    ): HttpProbeResult = withContext(Dispatchers.IO) {
        val wifiNetwork = NetworkBinder.getWifiNetwork(context)
            ?: return@withContext HttpProbeResult(
                error = "未检测到已连接的 Wi-Fi 网络，请先连接校园网 Wi-Fi",
            )

        val localIp = NetworkBinder.getIpv4(context, wifiNetwork)
        val ssid = NetworkBinder.getWifiSsid(context, wifiNetwork)

        val client = OkHttpClient.Builder()
            .socketFactory(wifiNetwork.socketFactory)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .build()

        val targets = if (!manualUrl.isNullOrBlank()) {
            listOf(normalizeUserUrl(manualUrl))
        } else {
            DEFAULT_PROBE_URLS
        }

        var lastError: String? = null
        for (target in targets) {
            val httpUrl = target.toHttpUrlOrNull()
            if (httpUrl == null) {
                lastError = "网址格式无效：$target"
                continue
            }
            try {
                val request = Request.Builder()
                    .url(httpUrl)
                    .header("User-Agent", "Dalvik/2.1.0 (Linux; U; Android)")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    val code = response.code
                    val body = if (code in 300..399 || code == 204) "" else response.body?.string().orEmpty()

                    // 204：已具备外网能力（除非用户手动输入特定门户页）
                    if (code == 204 && manualUrl.isNullOrBlank()) {
                        return@withContext HttpProbeResult(
                            probeTargetUrl = target,
                            statusCode = 204,
                            alreadyOnline = true,
                            localWifiIp = localIp,
                            ssid = ssid,
                        )
                    }

                    // 301/302/303/307/308：优先读取 Location 头
                    if (code in 300..399) {
                        val rawLoc = response.header("Location")?.trim().orEmpty()
                        val resolved = if (rawLoc.isNotEmpty()) {
                            response.request.url.resolve(rawLoc)?.toString() ?: rawLoc
                        } else {
                            ""
                        }
                        if (resolved.isNotEmpty()) {
                            return@withContext buildRedirectResult(
                                probeTarget = target,
                                statusCode = code,
                                resolvedUrl = resolved,
                                localIp = localIp,
                                ssid = ssid,
                                htmlSnippet = "",
                            )
                        }
                    }

                    // 200 HTML：检测 <meta refresh> 或 <script> location 跳转
                    val extracted = extractHtmlRedirect(body)
                    if (!extracted.isNullOrBlank()) {
                        val resolved = response.request.url.resolve(extracted)?.toString() ?: extracted
                        return@withContext buildRedirectResult(
                            probeTarget = target,
                            statusCode = code,
                            resolvedUrl = resolved,
                            localIp = localIp,
                            ssid = ssid,
                            htmlSnippet = body.take(1500),
                        )
                    }

                    // 如果是手动指定 URL 且直接返回 200 HTML（无跳转，即本身就是登录页），直接加载它
                    if (!manualUrl.isNullOrBlank() && code in 200..299) {
                        return@withContext buildRedirectResult(
                            probeTarget = target,
                            statusCode = code,
                            resolvedUrl = response.request.url.toString(),
                            localIp = localIp,
                            ssid = ssid,
                            htmlSnippet = body.take(1500),
                        )
                    }

                    // 默认 probe 目标返回 200 且自带认证页 HTML（部分网关透明代理直接吐登录页）
                    if (code == 200 && body.isNotBlank() &&
                        (body.contains("<form", ignoreCase = true) ||
                            body.contains("login", ignoreCase = true) ||
                            body.contains("portal", ignoreCase = true))
                    ) {
                        return@withContext buildRedirectResult(
                            probeTarget = target,
                            statusCode = code,
                            resolvedUrl = target,
                            localIp = localIp,
                            ssid = ssid,
                            htmlSnippet = body.take(1500),
                        )
                    }

                    lastError = "目标 $target 返回 HTTP $code 且未包含跳转地址"
                }
            } catch (e: Exception) {
                lastError = "请求 $target 失败：${e.message ?: e.javaClass.simpleName}"
            }
        }

        HttpProbeResult(
            probeTargetUrl = targets.lastOrNull().orEmpty(),
            localWifiIp = localIp,
            ssid = ssid,
            error = lastError ?: "未探测到认证跳转入口，可尝试手动输入认证页网址",
        )
    }

    private fun buildRedirectResult(
        probeTarget: String,
        statusCode: Int,
        resolvedUrl: String,
        localIp: String?,
        ssid: String?,
        htmlSnippet: String,
    ): HttpProbeResult {
        val parsed = resolvedUrl.toHttpUrlOrNull()
        val params = linkedMapOf<String, String>()
        if (parsed != null) {
            for (i in 0 until parsed.querySize) {
                val name = parsed.queryParameterName(i)
                val value = parsed.queryParameterValue(i).orEmpty()
                if (name.isNotBlank()) params[name] = value
            }
        }
        return HttpProbeResult(
            probeTargetUrl = probeTarget,
            statusCode = statusCode,
            alreadyOnline = false,
            redirectUrl = resolvedUrl,
            gatewayIp = parsed?.host,
            localWifiIp = localIp,
            ssid = ssid,
            queryParams = params,
            htmlSnippet = htmlSnippet,
        )
    }

    private fun extractHtmlRedirect(html: String): String? {
        if (html.isBlank()) return null
        val meta = META_REFRESH_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()
        if (!meta.isNullOrBlank()) return meta
        val jsMatch = JS_REDIRECT_REGEX.find(html) ?: return null
        return jsMatch.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()
    }

    fun normalizeUserUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }
}
