package com.nua.campusauth.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nua.campusauth.AppMeta
import com.nua.campusauth.data.model.VpnMode
import com.nua.campusauth.data.profile.SchoolProfiles
import com.nua.campusauth.ui.screen.components.AboutSponsorSheet
import com.nua.campusauth.ui.screen.components.ConfigCard
import com.nua.campusauth.ui.screen.components.FeatureHelpSheet
import com.nua.campusauth.ui.screen.components.HelpIconButton
import com.nua.campusauth.ui.screen.components.HelpTopic
import com.nua.campusauth.ui.screen.components.KeepAliveSheet
import com.nua.campusauth.ui.screen.components.LogCard
import com.nua.campusauth.ui.screen.components.PrivacySheet
import com.nua.campusauth.ui.screen.components.ProtocolProbeDialog
import com.nua.campusauth.ui.screen.components.RestoreConfirmSheet
import com.nua.campusauth.ui.screen.components.SettingsSheet
import com.nua.campusauth.ui.screen.components.ShizukuGuideSheet
import com.nua.campusauth.ui.screen.components.StatusCard
import com.nua.campusauth.ui.screen.components.ToggleCard
import com.nua.campusauth.ui.screen.components.UpdateSheet
import com.nua.campusauth.ui.screen.components.helpBody
import com.nua.campusauth.ui.screen.components.helpTitle
import com.nua.campusauth.ui.theme.CampusTheme

@Composable
fun HomeScreen(
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val status by viewModel.monitorStatus.collectAsStateWithLifecycle()
    val localIp by viewModel.monitorLocalIp.collectAsStateWithLifecycle()
    val connectedSsid by viewModel.monitorConnectedSsid.collectAsStateWithLifecycle()
    val logs by viewModel.monitorLogs.collectAsStateWithLifecycle()
    val serviceRunning by viewModel.serviceRunning.collectAsStateWithLifecycle()
    val colors = CampusTheme.colors
    val context = LocalContext.current

    var settingsOpen by remember { mutableStateOf(false) }
    var keepAliveOpen by remember { mutableStateOf(false) }
    var shizukuGuideOpen by remember { mutableStateOf(false) }
    var privacyOpen by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }
    var restoreOpen by remember { mutableStateOf(false) }
    var protocolProbeOpen by remember { mutableStateOf(false) }
    // 渐进式说明：当前打开的问号主题（null = 未打开）
    var helpTopic by remember { mutableStateOf<HelpTopic?>(null) }

    // ON_RESUME 自动刷新：用户切去系统设置/Shizuku 配完回来时，状态自动点亮当前步
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshShizukuState()
                viewModel.refreshKeepAliveState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 首次启动引导由 MainActivity 层级判断（Composable 内 early return 不可靠）

    // 状态点颜色：仅红绿两色 —— 异常/需处理为红，其余（就绪/监听/已认证）为绿
    val statusColor = when {
        status.contains("失败") || status.contains("错误") ||
            status.contains("断开") || status.contains("未配置") -> colors.statusError
        else -> colors.statusSuccess
    }
    val authenticating = status.contains("认证中")

    // 无感增强入口文案（运行且已授权才算就绪）
    val shizukuReady = state.shizukuRunning && state.shizukuGranted
    val enhanceLabel = if (shizukuReady) "无感增强 · 已就绪" else "无感增强 · 去激活"

    // 实际生效的联动方式：偏好为自动模式但无感增强不可用时，运行期临时回退为提醒模式
    val effectiveVpnMode = if (state.preferredVpnMode == VpnMode.AUTO && shizukuReady) {
        VpnMode.AUTO
    } else {
        VpnMode.NOTIFY
    }

    if (protocolProbeOpen) {
        ProtocolProbeDialog(
            show = true,
            onDismiss = { protocolProbeOpen = false },
        )
        return
    }

    Scaffold(
        containerColor = colors.background,
        // 顶部标题栏固定：滚动时内容从其下方穿过，避免 Hero 文字顶到状态栏下被裁切
        topBar = { HomeTopBar(onSettingsClick = { settingsOpen = true }) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            Spacer(modifier = Modifier.height(14.dp))

            // 后台保活条件式横幅（未忽略电池优化 或 通知未开时显示）
            if (!state.batteryIgnored || !state.notificationGranted) {
                KeepAliveBanner(onClick = { keepAliveOpen = true })
                Divider()
            }

            // Hero 状态区
            val activeProfile = SchoolProfiles.byId(state.schoolId)
            val statusDisplaySsid = connectedSsid
                ?: state.campusSsid.ifBlank {
                    activeProfile.defaultDisplaySsid.ifBlank {
                        activeProfile.defaultSsidForCarrier(state.carrier)
                    }
                }
            StatusCard(
                statusText = status,
                localIp = localIp,
                campusSsid = statusDisplaySsid,
                statusColor = statusColor,
                authenticating = authenticating,
                onLoginClick = viewModel::login,
            )

            Divider()

            // 无感增强入口（Shizuku 向导）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { shizukuGuideOpen = true }
                    .padding(vertical = 6.dp),
            ) {
                Text(
                    text = enhanceLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (shizukuReady) colors.secondary else colors.onBackground,
                )
                HelpIconButton(
                    onClick = { helpTopic = HelpTopic.ENHANCE },
                    modifier = Modifier.offset(x = (-6).dp),
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = if (shizukuReady) "●" else "→",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (shizukuReady) colors.onBackground else colors.secondary,
                )
            }

            Divider()

            // 账号区（折叠摘要/展开填写）
            ConfigCard(
                schoolId = state.schoolId,
                onSchoolChange = viewModel::onSchoolChange,
                campusSsid = state.campusSsid,
                onCampusSsidChange = viewModel::onCampusSsidChange,
                account = state.account,
                carrier = state.carrier,
                password = state.password,
                onAccountChange = viewModel::onAccountChange,
                onCarrierChange = viewModel::onCarrierChange,
                onPasswordChange = viewModel::onPasswordChange,
                onSave = viewModel::saveConfig,
                // 首次引导完成后账号为空 → 强制展开，引导完成首次认证测试
                forceExpand = state.account.isBlank(),
                onOpenProtocolProbe = { protocolProbeOpen = true },
            )

            Divider()

            // 自动化区
            ToggleCard(
                autoAuthEnabled = state.autoAuthEnabled,
                vpnDisconnectEnabled = state.vpnDisconnectEnabled,
                vpnRestoreEnabled = state.vpnRestoreEnabled,
                vpnMode = effectiveVpnMode,
                autoModeAvailable = shizukuReady,
                autoModePreferred = state.preferredVpnMode == VpnMode.AUTO,
                onAutoAuthChange = viewModel::onAutoAuthChange,
                onVpnDisconnectChange = viewModel::onVpnDisconnectChange,
                onVpnRestoreChange = viewModel::onVpnRestoreChange,
                onVpnModeChange = viewModel::onVpnModeChange,
                onAutoModeLockedClick = {
                    // 置灰的「自动模式」仍可点击：记下意愿并弹出激活引导，授权后自动选中
                    viewModel.requestAutoMode()
                    shizukuGuideOpen = true
                },
                onHelpClick = { helpTopic = it },
            )

            Divider()

            // 底部日志（折叠单行 + BottomSheet）
            LogCard(
                logs = logs,
                onClear = viewModel::clearLogs,
                onCopy = {
                    val text = viewModel.copyLogs()
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("日志", text))
                    android.widget.Toast.makeText(context, "日志已复制", android.widget.Toast.LENGTH_SHORT).show()
                },
            )

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    // ---------- 二级页 ----------
    SettingsSheet(
        show = settingsOpen,
        onDismiss = { settingsOpen = false },
        schoolId = state.schoolId,
        campusSsid = state.campusSsid,
        gatewayHost = state.gatewayHost,
        gatewayPort = state.gatewayPort,
        loginPath = state.loginPath,
        referer = state.referer,
        callback = state.callback,
        accountPrefix = state.accountPrefix,
        wlanAcName = state.wlanAcName,
        srunAcId = state.srunAcId,
        onCampusSsidChange = viewModel::onCampusSsidChange,
        onGatewayHostChange = viewModel::onGatewayHostChange,
        onGatewayPortChange = viewModel::onGatewayPortChange,
        onLoginPathChange = viewModel::onLoginPathChange,
        onRefererChange = viewModel::onRefererChange,
        onCallbackChange = viewModel::onCallbackChange,
        onAccountPrefixChange = viewModel::onAccountPrefixChange,
        onWlanAcNameChange = viewModel::onWlanAcNameChange,
        onSrunAcIdChange = viewModel::onSrunAcIdChange,
        onResetSchoolDefaults = viewModel::resetGatewayToSchoolDefaults,
        onSaveConfig = viewModel::saveConfig,
        onExportJson = viewModel::exportConfigJson,
        onImportJson = viewModel::importConfigJson,
        themeMode = state.themeMode,
        onThemeModeChange = viewModel::onThemeModeChange,
        onOpenKeepAlive = {
            settingsOpen = false
            keepAliveOpen = true
        },
        onOpenShizukuGuide = {
            settingsOpen = false
            shizukuGuideOpen = true
        },
        onOpenProtocolProbe = {
            settingsOpen = false
            protocolProbeOpen = true
        },
        onOpenPrivacy = {
            settingsOpen = false
            privacyOpen = true
        },
        onOpenAboutSponsor = {
            settingsOpen = false
            aboutOpen = true
        },
        onOpenRestore = {
            settingsOpen = false
            viewModel.resetRestoreState()
            restoreOpen = true
        },
        autoCheckUpdate = state.autoCheckUpdate,
        onAutoCheckUpdateChange = viewModel::onAutoCheckUpdateChange,
        updateState = state.updateCheckState,
        onCheckUpdate = viewModel::checkForUpdates,
        stealthMode = state.stealthMode,
        onStealthModeChange = viewModel::onStealthModeChange,
        autoClosePortalEnabled = state.autoClosePortalEnabled,
        onAutoClosePortalChange = viewModel::onAutoClosePortalChange,
        // 实验性功能：仅在系统支持 captive_portal_mode 时才显示入口
        captivePortalSupported = state.captivePortalSupported,
        captiveMode = state.captiveMode,
        onCaptiveModeChange = viewModel::onCaptiveModeChange,
        onHelpClick = { helpTopic = it },
    )

    KeepAliveSheet(
        show = keepAliveOpen,
        onDismiss = { keepAliveOpen = false },
        batteryIgnored = state.batteryIgnored,
        notificationGranted = state.notificationGranted,
        onRefresh = viewModel::refreshKeepAliveState,
        onFallbackShown = {
            android.widget.Toast.makeText(
                context,
                "未能直达厂商页面，已打开应用详情页，请按手动路径开启",
                android.widget.Toast.LENGTH_LONG,
            ).show()
        },
    )

    ShizukuGuideSheet(
        show = shizukuGuideOpen,
        onDismiss = { shizukuGuideOpen = false },
        shizukuInstalled = state.shizukuInstalled,
        shizukuRunning = state.shizukuRunning,
        shizukuGranted = state.shizukuGranted,
        onRequestPermission = viewModel::requestShizukuPermission,
    )

    PrivacySheet(
        show = privacyOpen,
        onDismiss = { privacyOpen = false },
        gatewayHost = state.gatewayHost,
        sourceRepoUrl = AppMeta.githubRepoUrl,
    )

    AboutSponsorSheet(
        show = aboutOpen,
        onDismiss = { aboutOpen = false },
        updateState = state.updateCheckState,
        onCheckUpdate = viewModel::checkForUpdates,
    )

    UpdateSheet(
        show = state.showUpdateDialog,
        available = state.updateCheckState as? com.nua.campusauth.network.UpdateCheckState.Available,
        downloadState = state.updateDownloadState,
        installNeedsPermission = state.updateInstallNeedsPermission,
        onDismiss = viewModel::dismissUpdateDialog,
        onStartDownload = viewModel::startUpdateDownload,
        onCancelDownload = viewModel::cancelUpdateDownload,
        onInstallNow = viewModel::installDownloadedUpdate,
        onIgnoreVersion = viewModel::ignoreCurrentUpdate,
    )

    RestoreConfirmSheet(
        show = restoreOpen,
        onDismiss = { restoreOpen = false },
        onConfirm = viewModel::restoreSystemDefaults,
        restoring = state.restoring,
        restored = state.restored,
        captiveSupported = state.captivePortalSupported,
    )

    // ---------- 渐进式说明弹窗（问号） ----------
    val helpActionLabel = when (helpTopic) {
        HelpTopic.ENHANCE -> if (!state.shizukuGranted) "前往激活" else null
        HelpTopic.VPN -> if (!state.shizukuGranted) "了解无感增强" else null
        else -> null
    }
    FeatureHelpSheet(
        show = helpTopic != null,
        title = helpTopic?.let { helpTitle(it) } ?: "",
        body = helpTopic?.let { helpBody(it) } ?: "",
        onDismiss = { helpTopic = null },
        actionLabel = helpActionLabel,
        onAction = {
            helpTopic = null
            shizukuGuideOpen = true
        },
    )
}

/** 固定顶栏：纯白/纯黑不透明底 + 底部 1dp 细线，滚动时内容从其下方穿过 */
@Composable
private fun HomeTopBar(onSettingsClick: () -> Unit) {
    val colors = CampusTheme.colors
    Column(modifier = Modifier.fillMaxWidth().background(colors.background)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Text(
                text = "静连",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "设置",
                style = MaterialTheme.typography.labelMedium,
                color = colors.secondary,
                modifier = Modifier.clickable { onSettingsClick() },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.divider),
        )
    }
}

/** 1dp 水平细线分区（紧凑间距） */
@Composable
private fun Divider() {
    val colors = CampusTheme.colors
    Spacer(modifier = Modifier.height(14.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(colors.divider),
    )
    Spacer(modifier = Modifier.height(14.dp))
}

/** 后台保活条件式横幅：检测到未忽略电池优化或通知未开时显示 */
@Composable
private fun KeepAliveBanner(onClick: () -> Unit) {
    val colors = CampusTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 4.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "后台可能被系统限制",
                style = MaterialTheme.typography.labelLarge,
                color = colors.danger,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "配置后台保活，保证离开应用后仍能自动认证",
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondary,
            )
        }
        Text(
            text = "去配置 →",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onBackground,
        )
    }
}
