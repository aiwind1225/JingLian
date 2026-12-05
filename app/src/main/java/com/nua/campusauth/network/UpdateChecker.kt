package com.nua.campusauth.network

import android.content.Context
import com.nua.campusauth.AppMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 手动检查更新的状态 */
sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data object Reserved : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class Available(
        val currentVersion: String,
        val latestVersion: String,
        val releaseUrl: String,
        val notes: String,
    ) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

/**
 * 手动检查更新（仅在用户主动点击时发起单次 HTTPS 请求，绝不在后台静默联网）。
 * 依托 GitHub Releases `/releases/latest` 接口，仓库名未配置时返回 [UpdateCheckState.Reserved]。
 */
object UpdateChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun checkLatest(context: Context): UpdateCheckState = withContext(Dispatchers.IO) {
        val apiUrl = AppMeta.githubLatestReleaseApi
        if (apiUrl.isBlank()) {
            return@withContext UpdateCheckState.Reserved
        }

        val current = AppMeta.versionName(context)
        try {
            val request = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "JingLian-Android/$current")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = if (response.code == 404) {
                        "暂未找到已发布的 Release（HTTP 404）"
                    } else {
                        "服务器返回异常（HTTP ${response.code}）"
                    }
                    return@withContext UpdateCheckState.Error(msg)
                }

                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext UpdateCheckState.Error("更新信息为空")
                }

                val json = JSONObject(body)
                val rawTag = json.optString("tag_name", "").trim()
                val latest = rawTag.removePrefix("v").removePrefix("V").trim()
                if (latest.isBlank()) {
                    return@withContext UpdateCheckState.Error("未解析到有效版本号")
                }

                val htmlUrl = json.optString("html_url", AppMeta.githubReleasesPageUrl)
                    .ifBlank { AppMeta.githubReleasesPageUrl }
                val notes = json.optString("body", "").trim()

                if (compareVersions(latest, current) > 0) {
                    UpdateCheckState.Available(
                        currentVersion = current,
                        latestVersion = latest,
                        releaseUrl = htmlUrl,
                        notes = notes,
                    )
                } else {
                    UpdateCheckState.UpToDate(currentVersion = current)
                }
            }
        } catch (e: Exception) {
            UpdateCheckState.Error("检查失败：${e.message ?: "请确认网络畅通"}")
        }
    }

    /** 按语义化数字段比较版本号（如 0.2.0 > 0.1.0）；返回 >0 表示 remote 更新 */
    internal fun compareVersions(remote: String, local: String): Int {
        val rParts = parseVersionParts(remote)
        val lParts = parseVersionParts(local)
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r != l) return r.compareTo(l)
        }
        return 0
    }

    private fun parseVersionParts(ver: String): List<Int> {
        val core = ver.substringBefore('-').substringBefore('+')
        return core.split('.').map { it.trim().toIntOrNull() ?: 0 }
    }
}
