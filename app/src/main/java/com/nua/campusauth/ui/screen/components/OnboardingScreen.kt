package com.nua.campusauth.ui.screen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.nua.campusauth.ui.theme.CampusTheme

/**
 * 首次启动欢迎与隐私承诺页（仅首次安装启动时展示）。
 *
 * 极简一屏：大字标题 + 4 条隐私安全声明（标题 + 一行白话解释）+ 底部主按钮。
 * 保持瑞士极简黑白：纯色底、1dp 细线分隔、无卡片阴影。
 */
@Composable
fun OnboardingScreen(
    onStart: () -> Unit,
) {
    val colors = CampusTheme.colors
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .systemBarsPadding()
            .padding(horizontal = 24.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(modifier = Modifier.height(40.dp))

        // 顶部大字标题
        Text(
            text = "无感接入校园网",
            style = MaterialTheme.typography.displayLarge,
            color = colors.onBackground,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "连上 Wi-Fi 自动认证，无需手动登录",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondary,
        )

        Spacer(modifier = Modifier.height(28.dp))

        // 4 条隐私与安全声明
        val items = listOf(
            "本地硬件加密存储" to "学号与密码仅加密保存在本机，无第三方服务器，绝不上传。",
            "仅直连校园网关" to "网络请求只发往学校内网认证网关，不采集设备信息与使用数据。",
            "权限最小化" to "不申请定位权限；无感增强完全可选，不配置也能正常自动认证。",
            "卸载无残留" to "可一键恢复系统默认设置，不修改系统分区，不留后台残留。",
        )
        items.forEachIndexed { index, (title, desc) ->
            if (index > 0) {
                Spacer(modifier = Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.divider),
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
            PrivacyItem(index + 1, title, desc)
        }

        Spacer(modifier = Modifier.height(36.dp))

        // 底部主按钮
        val interactionSource = androidx.compose.runtime.remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.onBackground)
                .clickable(interactionSource = interactionSource, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onStart()
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "我已了解，开始配置",
                style = MaterialTheme.typography.titleMedium,
                color = colors.background,
            )
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}

/** 单条隐私声明：序号圆点 + 标题 + 一行白话解释 */
@Composable
private fun PrivacyItem(index: Int, title: String, desc: String) {
    val colors = CampusTheme.colors
    Row(modifier = Modifier.fillMaxWidth()) {
        // 序号：描边小圆 + 等宽数字
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(colors.onBackground),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = index.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.background,
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onBackground,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondary,
            )
        }
    }
}
