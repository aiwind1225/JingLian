package com.nua.campusauth.ui.screen.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.nua.campusauth.shizuku.ShizukuHelper
import com.nua.campusauth.ui.theme.CampusTheme

/**
 * 「Shizuku 无感增强」向导（独立二级页）。
 *
 * 不在首次启动时强制弹出；仅在用户主动点击或开关需要增强权限时触发。
 * 三步自检：安装 → 无线调试激活 → 授予权限，状态在 ON_RESUME 时由外部刷新。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShizukuGuideSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    shizukuInstalled: Boolean,
    shizukuRunning: Boolean,
    shizukuGranted: Boolean,
    onRequestPermission: () -> Unit,
) {
    if (!show) return
    val colors = CampusTheme.colors
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showRebootTip by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = colors.background,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "无感增强",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onBackground,
            )

            Spacer(modifier = Modifier.height(14.dp))

            // ---------- 顶部可选说明（浅灰细框）----------
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                    .padding(14.dp),
            ) {
                Text(
                    text = "此配置完全可选，不配置也可正常自动登录；开启后解锁静默开关 Wi-Fi 与屏蔽系统弹窗。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondary,
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // ---------- 步骤 1 · 安装 Shizuku ----------
            StepBlock(
                index = 1,
                title = "安装 Shizuku",
                done = shizukuInstalled,
                doneText = "已就绪",
                pendingText = "未检测到 Shizuku 应用",
            ) {
                Text(
                    text = "Shizuku 是开源的免 Root 提权工具，需先安装。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                // 主入口：国内高速蓝奏云镜像（点击自动复制提取码）
                ActionText("国内高速下载（蓝奏云 · 提取码 1234）→") {
                    ShizukuHelper.openShizukuMirror(context)
                }
                Spacer(modifier = Modifier.height(6.dp))
                // 兜底入口：官方下载页
                ActionText("官方下载页（需稳定网络）→") {
                    ShizukuHelper.openShizukuDownload(context)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "点击蓝奏云会自动复制提取码 1234；官方地址 shizuku.rikka.app",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
            }

            DividerLine()

            // ---------- 步骤 2 · 无线调试激活 ----------
            StepBlock(
                index = 2,
                title = "无线调试激活",
                done = shizukuRunning,
                doneText = "已就绪",
                pendingText = "Shizuku 服务未运行",
            ) {
                // 极简 4 步文字指引
                val guide = listOf(
                    "打开系统「开发者选项」",
                    "进入「无线调试」并开启",
                    "在 Shizuku 内点「配对」，输入配对码",
                    "回到 Shizuku 首页点击「启动」",
                )
                guide.forEachIndexed { i, line ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "${i + 1}.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                            modifier = Modifier.width(22.dp),
                        )
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.secondary,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                Spacer(modifier = Modifier.height(8.dp))
                ActionText("打开 Shizuku →") {
                    ShizukuHelper.openShizukuApp(context)
                }

                Spacer(modifier = Modifier.height(8.dp))
                // 折叠提示：重启后需重新启动
                Text(
                    text = if (showRebootTip) "收起说明" else "为什么手机重启后要重新点启动？",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    modifier = Modifier.clickable { showRebootTip = !showRebootTip },
                )
                if (showRebootTip) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "无线调试的配对状态在重启后会失效，Shizuku 服务随之停止。" +
                            "重启后需要重新进入 Shizuku 点一次「启动」，无需重新配对。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondary,
                    )
                }
            }

            DividerLine()

            // ---------- 步骤 3 · 授予权限 ----------
            StepBlock(
                index = 3,
                title = "授予权限",
                done = shizukuGranted,
                doneText = "已就绪",
                pendingText = if (!shizukuInstalled || !shizukuRunning) "请先完成前两步" else "尚未授权",
            ) {
                Text(
                    text = "授权后本应用才可通过 Shizuku 执行系统指令。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondary,
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            // ---------- 底部主按钮（仅前两步就绪后高亮）----------
            val canRequest = shizukuInstalled && shizukuRunning && !shizukuGranted
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (canRequest) colors.onBackground else colors.divider)
                    .clickable(
                        enabled = canRequest,
                        interactionSource = interactionSource,
                        indication = null,
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRequestPermission()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when {
                        shizukuGranted -> "已完成全部配置"
                        canRequest -> "请求 Shizuku 授权"
                        else -> "请先完成前两步"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (canRequest) colors.background else colors.muted,
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // ---------- 底部 3 行指令透明说明 ----------
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                    .padding(14.dp),
            ) {
                Column {
                    val notes = listOf(
                        "本应用仅通过 Shizuku 执行三条公开系统指令：",
                        "开关 Wi-Fi、连接校园网、控制认证弹窗。",
                        "不涉及 Root，不读取任何个人隐私数据。",
                    )
                    notes.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondary,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

/** 步骤块：序号 + 标题 + 状态 + 展开内容（未完成时展示） */
@Composable
private fun StepBlock(
    index: Int,
    title: String,
    done: Boolean,
    doneText: String,
    pendingText: String,
    content: @Composable () -> Unit,
) {
    val colors = CampusTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 序号圆：完成时实心，未完成描边
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .then(
                        if (done) {
                            Modifier.background(colors.onBackground)
                        } else {
                            Modifier.border(1.dp, colors.secondary, CircleShape)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = index.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (done) colors.background else colors.secondary,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (done) "● $doneText" else "○ $pendingText",
                style = MaterialTheme.typography.labelSmall,
                color = if (done) colors.onBackground else colors.muted,
            )
        }

        // 未完成时才展示操作指引
        if (!done) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(modifier = Modifier.padding(start = 36.dp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    content()
                }
            }
        }
    }
}

/** 文字型操作按钮（极简，无边框） */
@Composable
private fun ActionText(text: String, onClick: () -> Unit) {
    val colors = CampusTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = colors.onBackground,
        modifier = Modifier.clickable { onClick() },
    )
}

@Composable
private fun DividerLine() {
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
