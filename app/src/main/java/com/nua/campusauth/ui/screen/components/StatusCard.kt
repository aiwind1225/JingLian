package com.nua.campusauth.ui.screen.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nua.campusauth.ui.theme.CampusTheme

/** 状态大字的描边加粗量：0.8dp ≈ 轻微加重，1.5dp ≈ 明显加粗，2dp 以上会开始发闷 */
private val heroStrokeWidth = 0.9.dp

/**
 * 顶部 Hero 状态区（去卡片化）：
 * 实心/空心状态点 + 极简增强状态标签 + 超大号状态词 + 单行等宽网络摘要 + 全宽反色主按钮。
 * 认证中状态点呼吸动效 + 轻触觉反馈。
 */
@Composable
fun StatusCard(
    statusText: String,
    localIp: String?,
    campusSsid: String,
    statusColor: Color,
    authenticating: Boolean,
    onLoginClick: () -> Unit,
) {
    val colors = CampusTheme.colors
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 状态点 + 增强状态标签（居中）
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(color = statusColor, breathing = authenticating)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = enhanceStatusLabel(statusText, authenticating),
                style = MaterialTheme.typography.labelMedium,
                color = colors.secondary,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 超大号状态词（鸿蒙黑体 46sp，居中）
        // 子集字体只有 Regular 一个字重：系统合成粗体在 46sp 下笔画会粘连成色块，
        // 所以改为「正常填充 + 一层细描边」，把字重抬到略重且可调（见 heroStrokeWidth）。
        val heroStyle = MaterialTheme.typography.displayLarge
        val heroStroke = with(LocalDensity.current) { heroStrokeWidth.toPx() }
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                text = statusText,
                style = heroStyle,
                color = colors.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = statusText,
                style = heroStyle.copy(
                    drawStyle = Stroke(width = heroStroke, join = StrokeJoin.Round),
                ),
                color = colors.onBackground,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 单行等宽网络摘要：SSID · IP（居中）
        Text(
            text = buildNetworkSummary(campusSsid, localIp),
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondary,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(20.dp))

        // 全宽反色主按钮（6dp 微圆角）
        val interactionSource = androidx.compose.runtime.remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.onBackground)
                .clickable(interactionSource = interactionSource, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLoginClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (authenticating) "认证中…" else "立即认证",
                style = MaterialTheme.typography.titleMedium,
                color = colors.background,
            )
        }
    }
}

/** 状态点：实心圆，认证中带呼吸动效 */
@Composable
private fun StatusDot(color: Color, breathing: Boolean) {
    val alpha = if (breathing) {
        val transition = rememberInfiniteTransition(label = "status_dot")
        val a by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.3f,
            animationSpec = infiniteRepeatable(
                animation = tween(600, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "breath",
        )
        a
    } else {
        1f
    }
    Box(
        modifier = Modifier
            .size(12.dp)
            .clip(CircleShape)
            .background(color)
            .alpha(alpha),
    )
}

/** 状态词增强标签 */
private fun enhanceStatusLabel(status: String, authenticating: Boolean): String = when {
    authenticating -> "正在请求网关"
    status.contains("已认证") -> "已连接"
    status.contains("失败") || status.contains("错误") -> "需要处理"
    status.contains("断开") -> "离线"
    status.contains("运行") -> "就绪"
    status.contains("未配置") -> "待配置"
    else -> "状态"
}

/** 单行网络摘要：NUA-@f-Young · 10.x.x.x */
private fun buildNetworkSummary(ssid: String, ip: String?): String {
    val ipPart = ip?.let { " · $it" } ?: ""
    return if (ssid.isNotBlank()) "$ssid$ipPart" else (ip ?: "未连接")
}
