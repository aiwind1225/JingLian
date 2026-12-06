package com.nua.campusauth.ui.screen.components

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nua.campusauth.AppMeta
import com.nua.campusauth.data.profile.AuthProtocol
import com.nua.campusauth.data.profile.SchoolProfiles
import com.nua.campusauth.network.UpdateCheckState
import com.nua.campusauth.ui.theme.CampusColors
import com.nua.campusauth.ui.theme.CampusTheme
import com.nua.campusauth.ui.theme.ThemeMode

/**
 * 右上角设置二级页（BottomSheet）：
 * 外观主题三选一 + 高级网关/多校配置 + JSON 导入导出 + Shizuku 引导 + 后台保活 + 无感模式。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    // 高级配置
    schoolId: String,
    campusSsid: String,
    gatewayHost: String,
    gatewayPort: String,
    loginPath: String,
    referer: String,
    callback: String,
    accountPrefix: String,
    wlanAcName: String,
    srunAcId: String,
    onCampusSsidChange: (String) -> Unit,
    onGatewayHostChange: (String) -> Unit,
    onGatewayPortChange: (String) -> Unit,
    onLoginPathChange: (String) -> Unit,
    onRefererChange: (String) -> Unit,
    onCallbackChange: (String) -> Unit,
    onAccountPrefixChange: (String) -> Unit,
    onWlanAcNameChange: (String) -> Unit,
    onSrunAcIdChange: (String) -> Unit,
    onResetSchoolDefaults: () -> Unit,
    onSaveConfig: () -> Unit,
    onExportJson: () -> String,
    onImportJson: (String) -> Boolean,
    // 主题
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    // 二级页入口
    onOpenKeepAlive: () -> Unit,
    onOpenShizukuGuide: () -> Unit,
    onOpenProtocolProbe: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAboutSponsor: () -> Unit,
    onOpenRestore: () -> Unit,
    // 自动与手动检查更新
    autoCheckUpdate: Boolean,
    onAutoCheckUpdateChange: (Boolean) -> Unit,
    updateState: UpdateCheckState,
    onCheckUpdate: () -> Unit,
    // 无感模式
    stealthMode: Boolean,
    onStealthModeChange: (Boolean) -> Unit,
    // 增强能力：认证后自动关闭系统认证页（授权即启用，此处可单独关闭）
    autoClosePortalEnabled: Boolean,
    onAutoClosePortalChange: (Boolean) -> Unit,
    // 实验性功能：屏蔽系统认证弹窗（仅系统支持 captive_portal_mode 时显示）
    captivePortalSupported: Boolean,
    captiveMode: Int,
    onCaptiveModeChange: (Int) -> Unit,
    // 渐进式说明入口
    onHelpClick: (HelpTopic) -> Unit,
) {
    if (!show) return
    val colors = CampusTheme.colors
    val context = LocalContext.current
    val versionName = remember(context) { AppMeta.versionName(context) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = colors.background,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            // ---------- 顶部标题与署名（设置第一级界面直接露出） ----------
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "设置",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onBackground,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "by ${AppMeta.AUTHOR_NAME} · v$versionName",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondary,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))

            // ---------- 外观主题 ----------
            SectionHeader("外观主题")
            ThemeSelector(themeMode, onThemeModeChange)

            DividerLine()

            // ---------- 高级网关配置 ----------
            val activeProfile = SchoolProfiles.byId(schoolId)
            val protoText = if (activeProfile.protocol == AuthProtocol.SRUN) "深澜 Srun" else "Dr.COM"
            SectionHeader("高级网关配置（多校兼容）")
            Text(
                text = "当前学校：${activeProfile.schoolName}（$protoText）",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
            Spacer(modifier = Modifier.height(8.dp))

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = colors.onBackground,
                unfocusedTextColor = colors.onBackground,
                focusedBorderColor = colors.onBackground,
                unfocusedBorderColor = colors.divider,
                focusedLabelColor = colors.secondary,
                unfocusedLabelColor = colors.secondary,
                cursorColor = colors.onBackground,
            )
            val ssidFieldLabel = if (activeProfile.ssidPrefixes.isNotEmpty()) {
                "宿舍 / 优先校园网 SSID（已自动识别 ${activeProfile.ssidPrefixes.joinToString()}*）"
            } else {
                "校园网 SSID"
            }
            ConfigField(ssidFieldLabel, campusSsid, onCampusSsidChange, fieldColors)
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = gatewayHost,
                    onValueChange = onGatewayHostChange,
                    label = { Text("网关地址") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedTextField(
                    value = gatewayPort,
                    onValueChange = onGatewayPortChange,
                    label = { Text("端口") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(0.6f),
                )
            }
            ConfigField("登录接口路径", loginPath, onLoginPathChange, fieldColors)
            if (activeProfile.protocol == AuthProtocol.SRUN) {
                ConfigField("认证区域 ac_id（留空自动探测）", srunAcId, onSrunAcIdChange, fieldColors)
                ConfigField("回调前缀", callback, onCallbackChange, fieldColors)
            } else {
                ConfigField("账号前缀", accountPrefix, onAccountPrefixChange, fieldColors)
                ConfigField("JSONP 回调名", callback, onCallbackChange, fieldColors)
                ConfigField("AC 设备名（wlan_ac_name）", wlanAcName, onWlanAcNameChange, fieldColors)
            }
            ConfigField("Referer", referer, onRefererChange, fieldColors)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onSaveConfig) {
                    Text("保存网关配置", color = colors.onBackground)
                }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(onClick = onResetSchoolDefaults) {
                    Text("恢复学校默认", color = colors.secondary)
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            EntryRow(
                title = "适配其他学校 · 协议探测",
                desc = "内置浏览器探测陌生校园网认证协议并导出脱敏报告",
                onClick = onOpenProtocolProbe,
            )

            DividerLine()

            // ---------- JSON 导入导出 ----------
            SectionHeader("配置迁移")
            var importText by remember { mutableStateOf("") }
            OutlinedButton(
                onClick = {
                    val json = onExportJson()
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("配置", json))
                    Toast.makeText(context, "配置已复制", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("导出配置 JSON", color = colors.onBackground)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = importText,
                onValueChange = { importText = it },
                label = { Text("粘贴 JSON 后导入") },
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    if (importText.isNotBlank() && onImportJson(importText)) importText = ""
                },
                enabled = importText.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("导入配置", color = colors.onBackground)
            }

            DividerLine()

            // ---------- 引导入口 ----------
            SectionHeader("配置向导")
            EntryRow("后台保活配置", "按机型自动匹配设置路径", onOpenKeepAlive)
            EntryRow(
                title = "无感增强（Shizuku）",
                desc = "可选，授权后解锁静默开关 Wi-Fi 与认证后自动关闭系统认证页",
                onClick = onOpenShizukuGuide,
                onHelp = { onHelpClick(HelpTopic.CLOSE_PORTAL) },
            )
            // 增强能力「授权即启用」，这里只保留单独关闭的开关
            SwitchRow(
                title = "认证后自动关闭系统认证页",
                desc = "仅对系统认证页生效，不会误关普通浏览器（需无感增强）",
                checked = autoClosePortalEnabled,
                onCheckedChange = onAutoClosePortalChange,
            )

            DividerLine()

            // ---------- 隐私与安全 ----------
            SectionHeader("隐私与安全")
            EntryRow("隐私与安全说明", "加密方式、网络去向、权限清单、指令列表", onOpenPrivacy)

            DividerLine()

            // ---------- 关于、署名与赞赏（设置第一级直观入口） ----------
            SectionHeader("关于与支持")
            EntryRow(
                title = "关于与赞赏（by ${AppMeta.AUTHOR_NAME}）",
                desc = "站内 ID：${AppMeta.AUTHOR_ID} · 微信 / 支付宝赞赏码",
                onClick = onOpenAboutSponsor,
            )
            EntryRow(
                title = "GitHub 仓库",
                desc = AppMeta.githubPreviewText,
                onClick = {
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
                },
            )
            val updateDesc = when (updateState) {
                UpdateCheckState.Idle -> "当前 v$versionName · 点击立即检查新版本"
                UpdateCheckState.Checking -> "正在检查更新…"
                UpdateCheckState.Reserved -> "已预留（github.com/${AppMeta.AUTHOR_ID}），配置仓库后可用"
                is UpdateCheckState.UpToDate -> "已是最新版本 v${updateState.currentVersion}"
                is UpdateCheckState.Available -> "发现新版本 v${updateState.latestVersion} · 点击应用内更新"
                is UpdateCheckState.Error -> updateState.message
            }
            EntryRow(
                title = "检查更新",
                desc = updateDesc,
                onClick = onCheckUpdate,
            )
            SwitchRow(
                title = "自动检查更新",
                desc = "开启后启动时静默检测新版本并弹窗推送",
                checked = autoCheckUpdate,
                onCheckedChange = onAutoCheckUpdateChange,
            )

            DividerLine()

            // ---------- 无感模式 ----------
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("无感模式", style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
                    Text(
                        "隐藏常驻通知（有被杀风险）",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
                Switch(
                    checked = stealthMode,
                    onCheckedChange = onStealthModeChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.background,
                        checkedTrackColor = colors.onBackground,
                        uncheckedThumbColor = colors.onBackground,
                        uncheckedTrackColor = colors.divider,
                        uncheckedBorderColor = colors.divider,
                    ),
                )
            }

            DividerLine()

            // ---------- 实验性功能（仅系统支持时显示，不支持的机型直接隐藏入口） ----------
            if (captivePortalSupported) {
                SectionHeader("实验性功能")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("屏蔽系统认证弹窗", style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
                        Text(
                            "连上校园网时关闭系统自动弹出的认证页（需 Shizuku）",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                    }
                    Switch(
                        checked = captiveMode != 0,
                        onCheckedChange = { onCaptiveModeChange(if (it) 1 else 0) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.background,
                            checkedTrackColor = colors.onBackground,
                            uncheckedThumbColor = colors.onBackground,
                            uncheckedTrackColor = colors.divider,
                            uncheckedBorderColor = colors.divider,
                        ),
                    )
                }

                DividerLine()
            }

            // ---------- 卸载前还原（醒目） ----------
            SectionHeader("卸载前请先还原")
            Text(
                text = "还原系统认证弹窗设置并停止后台服务，之后可安心卸载，无任何系统残留。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondary,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .border(1.dp, colors.danger, androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                    .clickable { onOpenRestore() },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "恢复系统默认设置（卸载前请点此）",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.danger,
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

/** 二级页入口行：标题 + 说明 + 右箭头（可选问号） */
@Composable
private fun EntryRow(
    title: String,
    desc: String,
    onClick: () -> Unit,
    onHelp: (() -> Unit)? = null,
) {
    val colors = CampusTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onBackground,
                )
                if (onHelp != null) {
                    HelpIconButton(onClick = onHelp, modifier = Modifier.offset(x = (-6).dp))
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
        Text(
            text = "→",
            style = MaterialTheme.typography.labelMedium,
            color = colors.secondary,
        )
    }
}

/** 设置页开关行：标题 + 说明 + 黑白极简滑块 */
@Composable
private fun SwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = CampusTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.onBackground)
            Spacer(modifier = Modifier.height(2.dp))
            Text(desc, style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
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

@Composable
private fun SectionHeader(text: String) {
    val colors = CampusTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = colors.onBackground,
    )
    Spacer(modifier = Modifier.height(8.dp))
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

@Composable
private fun ThemeSelector(mode: ThemeMode, onChange: (ThemeMode) -> Unit) {
    val colors = CampusTheme.colors
    val options = listOf(
        Triple(ThemeMode.SYSTEM, "跟随系统", "默认"),
        Triple(ThemeMode.LIGHT, "浅色", "日间"),
        Triple(ThemeMode.DARK, "深色", "夜间"),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.divider, androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .padding(1.dp),
    ) {
        options.forEach { (m, title, sub) ->
            val selected = mode == m
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(
                        if (selected) colors.onBackground else colors.divider,
                        androidx.compose.foundation.shape.RoundedCornerShape(5.dp),
                    )
                    .clickable { onChange(m) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) colors.background else colors.secondary,
                    )
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) colors.background else colors.muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfigField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    colors: androidx.compose.material3.TextFieldColors,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        colors = colors,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(modifier = Modifier.height(8.dp))
}
