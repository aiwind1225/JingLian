package com.nua.campusauth.ui.screen.components

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.nua.campusauth.AppMeta
import com.nua.campusauth.R
import com.nua.campusauth.network.UpdateCheckState
import com.nua.campusauth.ui.theme.CampusTheme

private enum class SponsorChannel(val label: String, val caption: String, val resId: Int, val fileName: String) {
    WECHAT("微信赞赏", "微信赞赏码 · 衣由风", R.drawable.qr_wechat, "静连-微信赞赏码.png"),
    ALIPAY("支付宝", "支付宝收款码 · **坤", R.drawable.qr_alipay, "静连-支付宝赞赏码.png"),
}

/**
 * 「关于与赞赏」二级页：
 * 展示署名与站内 ID、微信/支付宝赞赏码切换与保存、预留 GitHub 仓库与手动检查更新。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutSponsorSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    updateState: UpdateCheckState,
    onCheckUpdate: () -> Unit,
) {
    if (!show) return
    val colors = CampusTheme.colors
    val context = LocalContext.current
    val versionName = remember(context) { AppMeta.versionName(context) }
    var channel by remember { mutableStateOf(SponsorChannel.WECHAT) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            // ---------- 标题与署名 ----------
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "关于静连",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "v$versionName",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondary,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "作者：${AppMeta.AUTHOR_NAME}  ·  站内 ID：${AppMeta.AUTHOR_ID}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondary,
            )

            AboutDividerLine()

            // ---------- 赞赏渠道 ----------
            Text(
                text = "请作者喝杯咖啡",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onBackground,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "静连完全免费、无广告且不收集任何隐私。如果它帮到了你，欢迎随缘赞赏支持。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondary,
            )
            Spacer(modifier = Modifier.height(12.dp))

            // 微信 / 支付宝 分段切换（与主题选择器同款黑白极简样式）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.divider, RoundedCornerShape(6.dp))
                    .padding(1.dp),
            ) {
                SponsorChannel.entries.forEach { item ->
                    val selected = channel == item
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(
                                if (selected) colors.onBackground else colors.divider,
                                RoundedCornerShape(5.dp),
                            )
                            .clickable { channel = item }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) colors.background else colors.secondary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 居中二维码卡片（固定纯白静默底色，确保 OLED 深色模式下也能清晰扫码）
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .background(Color.White, RoundedCornerShape(6.dp))
                        .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = channel.resId),
                        contentDescription = channel.caption,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(200.dp),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = channel.caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondary,
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                            .clickable { saveQrToGallery(context, channel) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "保存${channel.label}码到相册",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onBackground,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "保存或截图后，在对应 App「扫一扫 → 相册」识别即可",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                } else {
                    Text(
                        text = "请截图后在对应 App「扫一扫 → 相册」识别",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
            }

            AboutDividerLine()

            // ---------- GitHub 仓库与手动更新（预留位）----------
            Text(
                text = "源码与版本更新",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onBackground,
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val repoUrl = AppMeta.githubRepoUrl
                        if (repoUrl.isBlank()) {
                            Toast.makeText(
                                context,
                                "GitHub 仓库预留中（ID: ${AppMeta.AUTHOR_ID}），开源后可直达",
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            openExternalUrl(context, repoUrl)
                        }
                    }
                    .padding(vertical = 8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "GitHub 仓库",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onBackground,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = AppMeta.githubPreviewText,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.muted,
                    )
                }
                Text(
                    text = if (AppMeta.githubRepoUrl.isBlank()) "预留" else "→",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.secondary,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            val checking = updateState is UpdateCheckState.Checking
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .border(1.dp, colors.onBackground, RoundedCornerShape(6.dp))
                    .clickable(enabled = !checking) { onCheckUpdate() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (checking) "正在检查更新…" else "手动检查更新",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onBackground,
                )
            }

            val statusLine = when (updateState) {
                UpdateCheckState.Idle -> null
                UpdateCheckState.Checking -> null
                UpdateCheckState.Reserved ->
                    "更新源已预留（github.com/${AppMeta.AUTHOR_ID}），配置仓库名后即可拉取 Releases。"
                is UpdateCheckState.UpToDate ->
                    "当前已是最新版本 v${updateState.currentVersion}。"
                is UpdateCheckState.Available ->
                    "发现新版本 v${updateState.latestVersion}（当前 v${updateState.currentVersion}）。"
                is UpdateCheckState.Error -> updateState.message
            }
            if (statusLine != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = statusLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (updateState is UpdateCheckState.Error) colors.danger else colors.secondary,
                )
            }
            if (updateState is UpdateCheckState.Available) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(colors.onBackground, RoundedCornerShape(6.dp))
                        .clickable {
                            onDismiss()
                            onCheckUpdate()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "立即下载并安装新版 →",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.background,
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun AboutDividerLine() {
    val colors = CampusTheme.colors
    Spacer(modifier = Modifier.height(16.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(colors.divider),
    )
    Spacer(modifier = Modifier.height(16.dp))
}

private fun saveQrToGallery(context: Context, channel: SponsorChannel) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
    try {
        val bitmap = BitmapFactory.decodeResource(context.resources, channel.resId)
            ?: throw IllegalStateException("无法读取图片资源")
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, channel.fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/静连")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("创建相册记录失败")
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        } ?: throw IllegalStateException("无法写入相册文件")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        Toast.makeText(context, "已保存到相册 Pictures/静连", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(context, "保存失败，请直接截图扫码：${e.message}", Toast.LENGTH_SHORT).show()
    }
}

internal fun openExternalUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "未找到可用的浏览器", Toast.LENGTH_SHORT).show()
    }
}
