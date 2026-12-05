package com.nua.campusauth.ui.screen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nua.campusauth.ui.theme.CampusTheme

/**
 * 渐进式说明：4 个功能点的问号入口。
 * 文案集中在这里，方便统一维护与字体子集同步。
 */
enum class HelpTopic { ENHANCE, AUTO_AUTH, VPN, CLOSE_PORTAL }

fun helpTitle(topic: HelpTopic): String = when (topic) {
    HelpTopic.ENHANCE -> "什么是无感增强？"
    HelpTopic.AUTO_AUTH -> "自动认证如何工作？"
    HelpTopic.VPN -> "为什么需要 VPN 联动？"
    HelpTopic.CLOSE_PORTAL -> "自动关闭系统认证页"
}

fun helpBody(topic: HelpTopic): String = when (topic) {
    HelpTopic.ENHANCE ->
        "不授权也能正常自动登录校园网（提醒模式）。通过 Shizuku 完成授权后即自动启用无感增强，" +
            "可解锁静默开关 Wi-Fi 与认证后自动关闭系统认证页。它不需要 Root，" +
            "不会修改系统分区，也不读取任何隐私数据。"

    HelpTopic.AUTO_AUTH ->
        "连上校园网后自动在后台完成登录，无需手动打开认证网页。认证请求会自动绑定至 " +
            "Wi-Fi 网卡，无需手动关闭移动数据；若检测到账号或密码错误会自动熔断停止重试，" +
            "避免反复尝试导致锁号。"

    HelpTopic.VPN ->
        "校园网环境下使用代理有一定风险。开启后，检测到 VPN 启动会自动断开 Wi-Fi " +
            "切回移动数据；关闭 VPN 时，仅当开启前 Wi-Fi 原本处于打开状态，才会自动恢复" +
            "并回连校园网（纯流量下使用 VPN 不会误开 Wi-Fi）。\n\n" +
            "· 提醒模式：发通知提醒手动切换\n" +
            "· 自动模式（推荐）：全程静默执行，需无感增强"

    HelpTopic.CLOSE_PORTAL ->
        "部分新版系统会在连上校园网瞬间抢先弹出登录页。无感增强授权后，本应用会在后台" +
            "认证成功时自动关闭该系统认证窗口，且仅对系统认证页生效，不会误关您正在使用的" +
            "普通浏览器。可在设置页单独关闭。"
}

/**
 * 极简小问号按钮：16dp 细线圆圈内嵌「?」，触摸热区 40dp × 40dp。
 *
 * 颜色按规范：亮色 #888888 / 暗色 #666666（用背景亮度判断当前主题，
 * 不依赖系统深浅色设置，App 内强制主题时也正确）。
 *
 * @param modifier 调用方传入，通常用 `Modifier.offset(x = (-6).dp)` 让圆圈与标签保持 6dp 视觉间距
 */
@Composable
fun HelpIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CampusTheme.colors
    val isDark = colors.background.luminance() < 0.5f
    val tint = if (isDark) Color(0xFF666666) else Color(0xFF888888)

    Box(
        modifier = modifier
            .size(40.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .border(1.dp, tint, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "?",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 12.sp,
                ),
                color = tint,
            )
        }
    }
}

/**
 * 统一的功能说明弹窗：纯白 / OLED 纯黑底、顶部 1dp 细线、无阴影。
 * 标题鸿蒙黑体 18sp，正文思源宋体 14sp / 行高 22sp。
 *
 * @param actionLabel 可选的快捷入口（如「前往激活」），为 null 时不显示
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeatureHelpSheet(
    show: Boolean,
    title: String,
    body: String,
    onDismiss: () -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    if (!show) return
    val colors = CampusTheme.colors

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = colors.background,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.divider),
            )
            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                ),
                color = colors.onBackground,
            )
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 22.sp),
                color = colors.bodyText,
            )
            Spacer(modifier = Modifier.height(24.dp))

            if (actionLabel != null && onAction != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                        .clickable { onAction() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onBackground,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(colors.onBackground, RoundedCornerShape(6.dp))
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "知道了",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.background,
                )
            }
        }
    }
}
