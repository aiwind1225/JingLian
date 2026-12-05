package com.nua.campusauth.ui.screen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nua.campusauth.network.UpdateCheckState
import com.nua.campusauth.network.UpdateDownloadState
import com.nua.campusauth.ui.theme.CampusTheme
import java.util.Locale

/**
 * 新版本推送弹窗（BottomSheet）：
 * 展示新版本号、体积与更新日志，支持应用内直连下载（带进度条）并唤起系统安装器，
 * 也可切换浏览器下载、忽略当前版本或稍后再说。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(
    show: Boolean,
    available: UpdateCheckState.Available?,
    downloadState: UpdateDownloadState,
    installNeedsPermission: Boolean,
    onDismiss: () -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallNow: () -> Unit,
    onIgnoreVersion: (String) -> Unit,
) {
    if (!show || available == null) return
    val colors = CampusTheme.colors
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Text(
                text = "发现新版本 v${available.latestVersion}",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onBackground,
            )
            Spacer(modifier = Modifier.height(6.dp))
            val sizeLabel = if (available.apkSizeBytes > 0L) {
                " · ${formatMb(available.apkSizeBytes)}"
            } else {
                ""
            }
            Text(
                text = "当前版本 v${available.currentVersion}$sizeLabel",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 更新日志卡片
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp, max = 200.dp)
                    .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = available.notes.ifBlank { "包含体验优化与稳定性修复，建议更新。" },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondary,
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            when (downloadState) {
                UpdateDownloadState.Idle -> {
                    val hasDirectApk = available.apkDownloadUrl.isNotBlank()
                    PrimaryActionButton(
                        text = if (hasDirectApk) "立即下载并安装" else "前往 GitHub 下载",
                        onClick = {
                            if (hasDirectApk) {
                                onStartDownload()
                            } else {
                                openExternalUrl(context, available.releaseUrl)
                            }
                        },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (hasDirectApk) {
                            SecondaryActionText("浏览器下载") {
                                openExternalUrl(context, available.releaseUrl)
                            }
                        }
                        SecondaryActionText("忽略此版本") {
                            onIgnoreVersion(available.latestVersion)
                        }
                        SecondaryActionText("暂不更新", onClick = onDismiss)
                    }
                }

                is UpdateDownloadState.Downloading -> {
                    val total = downloadState.totalBytes
                    val done = downloadState.downloadedBytes
                    if (total > 0L) {
                        val ratio = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { ratio },
                            color = colors.onBackground,
                            trackColor = colors.divider,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val pct = (ratio * 100).toInt()
                        Text(
                            text = "正在下载 $pct%（${formatMb(done)} / ${formatMb(total)}）",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.secondary,
                        )
                    } else {
                        LinearProgressIndicator(
                            color = colors.onBackground,
                            trackColor = colors.divider,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "正在下载（已接收 ${formatMb(done)}）",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.secondary,
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                            .clickable { onCancelDownload() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "取消下载",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onBackground,
                        )
                    }
                }

                is UpdateDownloadState.Ready -> {
                    PrimaryActionButton(
                        text = "立即安装 v${available.latestVersion}",
                        onClick = onInstallNow,
                    )
                    if (installNeedsPermission) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "请在系统设置中允许「静连」安装应用，返回后再点上方按钮完成安装。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.danger,
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SecondaryActionText("重新下载", onClick = onStartDownload)
                        SecondaryActionText("稍后安装", onClick = onDismiss)
                    }
                }

                is UpdateDownloadState.Error -> {
                    Text(
                        text = downloadState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.danger,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    PrimaryActionButton(
                        text = "重试下载",
                        onClick = onStartDownload,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SecondaryActionText("改用浏览器下载 →") {
                            openExternalUrl(context, available.releaseUrl)
                        }
                        SecondaryActionText("暂不更新", onClick = onDismiss)
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun PrimaryActionButton(text: String, onClick: () -> Unit) {
    val colors = CampusTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(colors.onBackground, RoundedCornerShape(6.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = colors.background,
        )
    }
}

@Composable
private fun SecondaryActionText(text: String, onClick: () -> Unit) {
    val colors = CampusTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = colors.secondary,
        modifier = Modifier
            .clickable { onClick() }
            .padding(vertical = 8.dp, horizontal = 4.dp),
    )
}

private fun formatMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
