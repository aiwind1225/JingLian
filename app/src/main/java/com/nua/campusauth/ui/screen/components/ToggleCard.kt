package com.nua.campusauth.ui.screen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nua.campusauth.data.model.VpnMode
import com.nua.campusauth.ui.theme.CampusTheme

/**
 * 自动化区（去卡片化）：纯黑白极简滑块开关（无滑块内文字）。
 * VPN 为主开关 + 缩进子区（左侧细竖线）：联动方式纵向单选 + 「关闭后自动恢复」。
 */
@Composable
fun ToggleCard(
    autoAuthEnabled: Boolean,
    vpnDisconnectEnabled: Boolean,
    vpnRestoreEnabled: Boolean,
    vpnMode: VpnMode,
    autoModeAvailable: Boolean,
    autoModePreferred: Boolean,
    onAutoAuthChange: (Boolean) -> Unit,
    onVpnDisconnectChange: (Boolean) -> Unit,
    onVpnRestoreChange: (Boolean) -> Unit,
    onVpnModeChange: (VpnMode) -> Unit,
    onAutoModeLockedClick: () -> Unit,
    onHelpClick: (HelpTopic) -> Unit,
) {
    val colors = CampusTheme.colors

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle("自动化控制")

        // 校园网自动认证
        ToggleRow("自动认证", autoAuthEnabled, onAutoAuthChange, onHelp = { onHelpClick(HelpTopic.AUTO_AUTH) })

        // VPN 主开关
        ToggleRow(
            "开启 VPN 时断开 Wi-Fi",
            vpnDisconnectEnabled,
            onVpnDisconnectChange,
            onHelp = { onHelpClick(HelpTopic.VPN) },
        )

        // 缩进子区（左侧细竖线）：先定联动方式，再是「关闭后自动恢复」
        if (vpnDisconnectEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(colors.divider),
                )
                Spacer(modifier = Modifier.width(15.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Spacer(modifier = Modifier.height(4.dp))

                    // 选项 1 · 提醒模式（无 Shizuku 依赖）
                    VpnModeOption(
                        title = "提醒模式",
                        desc = "无需额外配置，开关 VPN 时发通知提醒手动切网",
                        selected = vpnMode == VpnMode.NOTIFY,
                        available = true,
                        onClick = { onVpnModeChange(VpnMode.NOTIFY) },
                    )

                    // 选项 2 · 自动模式（需无感增强）
                    VpnModeOption(
                        title = "自动模式",
                        desc = "开启无感增强后，后台静默断开 Wi-Fi 并自动回连",
                        badge = "推荐",
                        selected = vpnMode == VpnMode.AUTO,
                        available = autoModeAvailable,
                        actionText = if (autoModeAvailable) null else "去配置 →",
                        // 偏好为自动模式但无感增强暂时不可用（如重启后）：提示已临时回退
                        hint = if (autoModePreferred && !autoModeAvailable) {
                            "无感增强未运行，已临时回退 · 去激活"
                        } else {
                            null
                        },
                        onClick = {
                            if (autoModeAvailable) onVpnModeChange(VpnMode.AUTO) else onAutoModeLockedClick()
                        },
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    ToggleRow(
                        label = "关闭VPN后自动恢复WI-FI连接",
                        checked = vpnRestoreEnabled,
                        onChange = onVpnRestoreChange,
                    )
                }
            }
        }
    }
}

/** 选项标题：思源宋体 15sp */
private val optionTitleStyle: TextStyle
    @Composable get() = MaterialTheme.typography.bodySmall.copy(
        fontSize = 15.sp,
        lineHeight = 21.sp,
    )

/** 选项说明 / 提示：思源宋体 12sp，行高宽松 */
private val optionDescStyle: TextStyle
    @Composable get() = MaterialTheme.typography.bodySmall.copy(
        fontSize = 12.sp,
        lineHeight = 18.sp,
    )

/**
 * 纵向单选一行：空心圆单选点 + 标题（可带「推荐」标签）+ 说明行 + 可选行尾操作。
 *
 * 不可用态（无感增强未就绪）下整行置灰，但**不禁用点击**：点击整行或行尾「去配置 →」
 * 都走 onClick，由外部弹出无感增强向导。
 */
@Composable
private fun VpnModeOption(
    title: String,
    desc: String,
    selected: Boolean,
    available: Boolean,
    onClick: () -> Unit,
    badge: String? = null,
    actionText: String? = null,
    hint: String? = null,
) {
    val colors = CampusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioIndicator(
            selected = selected,
            available = available,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = optionTitleStyle,
                    color = if (available) colors.onBackground else colors.muted,
                )
                if (badge != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    RecommendTag(available = available)
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = desc,
                style = optionDescStyle,
                color = if (available) colors.secondary else colors.muted,
            )
            if (hint != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = hint,
                    style = optionDescStyle,
                    color = colors.muted,
                )
            }
        }
        if (actionText != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = actionText,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onBackground,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

/** 「推荐」小标签：1dp 细边框 + 3dp 小圆角 */
@Composable
private fun RecommendTag(available: Boolean) {
    val colors = CampusTheme.colors
    val tint = if (available) colors.secondary else colors.muted
    Box(
        modifier = Modifier
            .border(1.dp, tint, RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(
            text = "推荐",
            style = optionDescStyle.copy(lineHeight = 14.sp),
            color = tint,
        )
    }
}

/**
 * 极简黑白单选圆点：
 * - 未选中：18dp 空心圆，1.5dp 描边（亮 #888888 / 暗 #666666；不可用更浅 #CCCCCC / #444444）
 * - 选中：18dp 外环 + 居中 10dp 实心圆点（亮 #000000 / 暗 #FFFFFF）
 */
@Composable
private fun RadioIndicator(
    selected: Boolean,
    available: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = CampusTheme.colors
    val isDark = colors.background.luminance() < 0.5f
    val tint = when {
        selected -> colors.onBackground
        available -> if (isDark) Color(0xFF666666) else Color(0xFF888888)
        else -> if (isDark) Color(0xFF444444) else Color(0xFFCCCCCC)
    }
    Box(
        modifier = modifier.size(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .border(1.5.dp, tint, CircleShape),
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(tint, CircleShape),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    val colors = CampusTheme.colors
    Column {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = colors.secondary,
        )
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onHelp: (() -> Unit)? = null,
) {
    val colors = CampusTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onBackground,
            modifier = if (onHelp == null) Modifier.weight(1f).padding(end = 12.dp) else Modifier,
        )
        if (onHelp != null) {
            // 40dp 热区 + 圆圈左移 6dp，使圆圈与标签保持 6dp 视觉间距
            HelpIconButton(onClick = onHelp, modifier = Modifier.offset(x = (-6).dp))
            Spacer(modifier = Modifier.weight(1f))
        }
        // 纯黑白极简滑块：去掉内部文字，只用黑白灰
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.background,
                checkedTrackColor = colors.onBackground,
                uncheckedThumbColor = colors.onBackground,
                uncheckedTrackColor = colors.divider,
                uncheckedBorderColor = colors.divider,
            ),
        )
    }
}
