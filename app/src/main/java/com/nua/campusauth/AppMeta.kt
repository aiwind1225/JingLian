package com.nua.campusauth

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * 应用署名、开源仓库与手动检查更新的集中配置。
 *
 * 后续在 GitHub 创建仓库并发布 Release 后，只需填写 [GITHUB_REPO_NAME]，
 * 设置页/关于页中的 GitHub 链接、隐私页源码地址与手动检查更新即会自动生效。
 */
object AppMeta {
    /** 界面展示署名 */
    const val AUTHOR_NAME = "aiwind"

    /** 站内 / GitHub ID */
    const val AUTHOR_ID = "aiwind1225"

    /**
     * GitHub 仓库名。
     * 留空 "" 表示处于预留状态：界面会显示预留提示，点击检查更新会提示尚未配置仓库。
     */
    const val GITHUB_REPO_NAME = "JingLian"

    /** 完整 GitHub 仓库主页（预留，填写仓库名后自动生成） */
    val githubRepoUrl: String
        get() = if (GITHUB_REPO_NAME.isBlank()) {
            ""
        } else {
            "https://github.com/$AUTHOR_ID/$GITHUB_REPO_NAME"
        }

    /** 预留展示用地址（未公开仓库时也能明确提示归属 ID） */
    val githubPreviewText: String
        get() = if (GITHUB_REPO_NAME.isBlank()) {
            "github.com/$AUTHOR_ID（预留中，开源后开放）"
        } else {
            "github.com/$AUTHOR_ID/$GITHUB_REPO_NAME"
        }

    /** GitHub Releases 最新版本查询接口（手动检查更新使用） */
    val githubLatestReleaseApi: String
        get() = if (GITHUB_REPO_NAME.isBlank()) {
            ""
        } else {
            "https://api.github.com/repos/$AUTHOR_ID/$GITHUB_REPO_NAME/releases/latest"
        }

    /** GitHub Releases 下载页 */
    val githubReleasesPageUrl: String
        get() = if (GITHUB_REPO_NAME.isBlank()) {
            ""
        } else {
            "https://github.com/$AUTHOR_ID/$GITHUB_REPO_NAME/releases"
        }

    /** 读取当前安装包的 versionName（来自 build.gradle.kts） */
    fun versionName(context: Context): String = try {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.versionName ?: "0.1.0"
    } catch (_: Exception) {
        "0.1.0"
    }
}
