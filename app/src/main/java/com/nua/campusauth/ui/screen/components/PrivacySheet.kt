package com.nua.campusauth.ui.screen.components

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nua.campusauth.AppMeta
import com.nua.campusauth.ui.theme.CampusTheme

/**
 * 「隐私与安全说明」二级页。
 *
 * 完整展示：本地加密、网络去向、权限清单、Shizuku 调用指令透明列表，
 * 并预留源码仓库链接位（开源后填入）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacySheet(
    show: Boolean,
    onDismiss: () -> Unit,
    gatewayHost: String,
    sourceRepoUrl: String = "",
) {
    if (!show) return
    val colors = CampusTheme.colors
    val context = LocalContext.current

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
                text = "隐私与安全说明",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onBackground,
            )

            Spacer(modifier = Modifier.height(18.dp))

            // ---------- 本地加密 ----------
            Block("本地硬件加密存储") {
                Text(
                    text = "学号与密码通过 EncryptedSharedPreferences 加密保存在本机。" +
                        "密钥由 Android 密钥库托管，卸载应用后一并销毁。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "没有任何第三方服务器，不会上传账号、密码或任何配置数据。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondary,
                )
            }

            DividerLine()

            // ---------- 网络去向 ----------
            Block("网络去向") {
                Text(
                    text = "所有网络请求只发往学校内网认证网关：",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "http://$gatewayHost",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onBackground,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "不上传账号、设备信息、使用统计或崩溃日志；开启「自动检查更新」时每日最多查询一次 GitHub Releases 公开版本信息（可在设置中关闭）。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondary,
                )
            }

            DividerLine()

            // ---------- 权限清单 ----------
            Block("权限清单") {
                val perms = listOf(
                    Triple("网络访问", "发起认证请求", "必需"),
                    Triple("通知", "前台服务常驻提示", "必需"),
                    Triple("忽略电池优化", "保证后台稳定", "建议"),
                    Triple("Shizuku", "无感增强三条指令", "可选"),
                    Triple("应用内安装", "自动下载新版后安装", "可选"),
                )
                perms.forEach { (name, usage, level) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onBackground,
                            modifier = Modifier.width(96.dp),
                        )
                        Text(
                            text = usage,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = level,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (level == "必需") colors.onBackground else colors.muted,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "不申请定位权限；不配置无感增强也能正常自动认证。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }

            DividerLine()

            // ---------- Shizuku 指令透明列表 ----------
            Block("Shizuku 调用指令（全部公开）") {
                val commands = listOf(
                    "svc wifi disable / enable" to "开关 Wi-Fi",
                    "cmd wifi connect-network" to "连接校园网",
                    "service call wifi 236 / 237" to "设置/读取校园网 vivo 私有认证开关（阻止系统自动弹认证页）",
                    "cmd wifi list-networks" to "读取已保存网络列表（解析校园网网络 ID）",
                    "settings put global captive_portal_mode" to "控制认证弹窗（仅实验性开关开启时）",
                    "dumpsys window | grep mCurrentFocus" to "读取当前前台窗口（仅用于识别系统认证页）",
                    "cmd activity stack remove" to "关闭 vivo 系统认证页任务（仅 AUTHENTICATION 任务）",
                    "am force-stop" to "关闭系统 Captive Portal 认证页",
                )
                commands.forEach { (cmd, usage) ->
                    Column(modifier = Modifier.padding(vertical = 5.dp)) {
                        Text(
                            text = cmd,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onBackground,
                        )
                        Text(
                            text = usage,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "仅此几条，不涉及 Root，不读取任何个人隐私数据。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }

            DividerLine()

            // ---------- 源码仓库（预留位）----------
            Block("源码审计") {
                if (sourceRepoUrl.isBlank()) {
                    Text(
                        text = "暂未开源（预留归属 ID：${AppMeta.AUTHOR_ID}）。若后续开源，源码仓库地址将展示在此，可自行审计全部网络请求与数据处理逻辑。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.secondary,
                    )
                } else {
                    Text(
                        text = "$sourceRepoUrl →",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onBackground,
                        modifier = Modifier.clickable { openExternalUrl(context, sourceRepoUrl) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

/** 说明块：小标题 + 内容 */
@Composable
private fun Block(title: String, content: @Composable () -> Unit) {
    val colors = CampusTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.secondary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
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

/**
 * 卸载前还原确认弹窗（BottomSheet）。
 * 说明当前会执行的操作，让用户安心卸载。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestoreConfirmSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    restoring: Boolean,
    restored: Boolean,
    captiveSupported: Boolean,
) {
    if (!show) return
    val colors = CampusTheme.colors
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = colors.background,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Text(
                text = if (restored) "已恢复系统默认设置" else "恢复系统默认设置",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onBackground,
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (restored) {
                Text(
                    text = "已完成以下操作：",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                val done = listOf(
                    "系统认证弹窗设置已还原为默认值",
                    "前台服务已停止，无后台残留",
                    "本应用未修改任何系统分区",
                )
                done.forEach { line ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onBackground,
                            modifier = Modifier.width(16.dp),
                        )
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.secondary,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "现在可以安心卸载本应用，不会有任何系统残留。",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onBackground,
                )
            } else {
                Text(
                    text = "将执行以下操作：",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                val steps = listOf(
                    if (captiveSupported) "把 captive_portal_mode 还原为 1（系统默认）" else "当前系统不支持该设置项，跳过",
                    "停止前台服务，释放后台占用",
                    "本应用从未修改系统分区，无需还原",
                )
                steps.forEach { line ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onBackground,
                            modifier = Modifier.width(16.dp),
                        )
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.secondary,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                Spacer(modifier = Modifier.height(20.dp))

                // 确认按钮
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(colors.onBackground, RoundedCornerShape(6.dp))
                        .clickable(enabled = !restoring) { onConfirm() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (restoring) "正在还原…" else "确认还原",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.background,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "取消",
                style = MaterialTheme.typography.labelMedium,
                color = colors.secondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDismiss() }
                    .padding(vertical = 10.dp),
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
