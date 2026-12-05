package com.nua.campusauth.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.nua.campusauth.AppMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** 版本检查状态 */
sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data object Reserved : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class Available(
        val currentVersion: String,
        val latestVersion: String,
        val releaseUrl: String,
        val apkDownloadUrl: String,
        val apkSizeBytes: Long,
        val notes: String,
    ) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

/** 应用内下载进度状态 */
sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : UpdateDownloadState
    data class Ready(val apkFile: File) : UpdateDownloadState
    data class Error(val message: String) : UpdateDownloadState
}

/** 唤起系统安装器的结果 */
sealed interface InstallLaunchResult {
    data object Launched : InstallLaunchResult
    data object NeedsPermission : InstallLaunchResult
    data class Error(val message: String) : InstallLaunchResult
}

/**
 * 版本更新检查、应用内 APK 下载与系统安装器拉起工具。
 * 默认读取 GitHub Releases 最新版本；自动检查每日最多触发一次，手动检查不受限制。
 */
object UpdateChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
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

                var apkUrl = ""
                var apkSize = 0L
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", "")
                            apkSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }

                if (compareVersions(latest, current) > 0) {
                    UpdateCheckState.Available(
                        currentVersion = current,
                        latestVersion = latest,
                        releaseUrl = htmlUrl,
                        apkDownloadUrl = apkUrl,
                        apkSizeBytes = apkSize,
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

    /** 下载 APK 到应用专属缓存目录 updates/jinglian-update.apk */
    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        expectedBytes: Long,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetFile = File(dir, "jinglian-update.apk")
        val tmpFile = File(dir, "jinglian-update.apk.tmp")
        if (tmpFile.exists()) tmpFile.delete()
        if (targetFile.exists()) targetFile.delete()

        val request = Request.Builder()
            .url(apkUrl)
            .header("User-Agent", "JingLian-Android/${AppMeta.versionName(context)}")
            .get()
            .build()

        try {
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("下载失败（HTTP ${response.code}）")
                }
                val respBody = response.body ?: throw IllegalStateException("下载响应为空")
                val total = respBody.contentLength().takeIf { it > 0 } ?: expectedBytes

                respBody.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastNotifyMs = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastNotifyMs >= 100L || (total > 0 && downloaded >= total)) {
                                lastNotifyMs = now
                                onProgress(downloaded, total)
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            targetFile
        } catch (t: Throwable) {
            tmpFile.delete()
            throw t
        }
    }

    /** 拉起系统安装器（若尚未授予“安装未知应用”权限，则引导至对应设置页） */
    fun installApk(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) {
            return InstallLaunchResult.Error("安装包不存在，请重新下载")
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                return InstallLaunchResult.NeedsPermission
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.Launched
        } catch (e: Exception) {
            InstallLaunchResult.Error("无法拉起安装界面：${e.message ?: "未知错误"}")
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
