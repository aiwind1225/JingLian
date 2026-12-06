package com.nua.campusauth.ui.screen.components

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nua.campusauth.AppMeta
import com.nua.campusauth.network.NetworkBinder
import com.nua.campusauth.probe.CapturedRequestRecord
import com.nua.campusauth.probe.DetectedVendor
import com.nua.campusauth.probe.HttpProbeResult
import com.nua.campusauth.probe.PageInteractiveHints
import com.nua.campusauth.probe.ProbeJsBridge
import com.nua.campusauth.probe.ProbeNetworkRunner
import com.nua.campusauth.probe.ProbeReportBuilder
import com.nua.campusauth.probe.ProbeSanitizer
import com.nua.campusauth.probe.VendorFingerprintAnalyzer
import com.nua.campusauth.ui.theme.CampusTheme
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val STATIC_ASSET_EXTENSIONS = listOf(
    ".png", ".jpg", ".jpeg", ".gif", ".svg", ".webp",
    ".css", ".woff", ".woff2", ".ttf", ".otf", ".ico", ".map", ".mp4", ".mp3",
)

private val PROTOCOL_PATH_KEYWORDS = listOf(
    "login", "auth", "portal", "eportal", "interface", "srun", "cgi-bin",
    "get_challenge", "a79.htm", "dr1003", "generate_204",
)

/**
 * 内置「新学校协议探测 (Protocol Probe)」全屏交互页面。
 *
 * 直接挂载在宿主 Activity 窗口内（避免独立 Dialog 窗口内嵌 WebView 导致的白屏/输入法异常）：
 * - 进入时通过 `bindProcessToNetwork(wifiNetwork)` 强制 WebView 走 Wi-Fi 网卡；
 * - 第一步发起不自动跟随跳转的 HTTP Probe 提取认证跳转地址；
 * - 第二步在内置 WebView 定点抓包（GET/JSONP + JS Hook fetch/XHR/Form）并执行双重隐私脱敏；
 * - 第三步识别厂商指纹，生成 2~5 KB 精简诊断 JSON 供用户预览确认后复制提交。
 * - 退出时必恢复系统默认网络路由并清空 WebView 缓存、Cookie、表单与内存脱敏记录。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ProtocolProbeDialog(
    show: Boolean,
    onDismiss: () -> Unit,
) {
    if (!show) return

    val context = LocalContext.current
    val colors = CampusTheme.colors
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val appVersion = remember(context) { AppMeta.versionName(context) }

    val sanitizer = remember { ProbeSanitizer() }
    val capturedList = remember { mutableStateListOf<CapturedRequestRecord>() }
    var probeResult by remember { mutableStateOf<HttpProbeResult?>(null) }
    var interactiveHints by remember { mutableStateOf(PageInteractiveHints()) }
    var probing by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf("正在绑定 Wi-Fi 网卡并探测校园网入口…") }
    var loadedUrl by remember { mutableStateOf("") }
    var manualUrlInput by remember { mutableStateOf("") }
    var manualBarExpanded by remember { mutableStateOf(false) }
    var hideAccount by remember { mutableStateOf(true) }
    var showReportModal by remember { mutableStateOf(false) }
    var pendingSslHandler by remember { mutableStateOf<SslErrorHandler?>(null) }
    var pendingSslHost by remember { mutableStateOf("") }
    var probeTrigger by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val cm = remember(context) { context.getSystemService(ConnectivityManager::class.java) }

    val liveAnalysis = remember(probeResult, capturedList.size, interactiveHints) {
        VendorFingerprintAnalyzer.analyze(
            probeResult = probeResult,
            capturedRequests = capturedList.toList(),
            interactiveHints = interactiveHints,
        )
    }

    // 绑定 Wi-Fi 进程级路由并在退出时强制还原与清理一切 WebView 残留
    DisposableEffect(Unit) {
        val wifiNetwork = NetworkBinder.getWifiNetwork(context)
        if (wifiNetwork != null) {
            cm?.bindProcessToNetwork(wifiNetwork)
        }
        onDispose {
            runCatching { cm?.bindProcessToNetwork(null) }
            runCatching {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
            }
            runCatching { WebStorage.getInstance().deleteAllData() }
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.clearFormData()
                    wv.clearCache(true)
                    wv.clearHistory()
                    wv.removeJavascriptInterface(ProbeJsBridge.BRIDGE_NAME)
                    wv.destroy()
                }
            }
            webViewRef = null
            sanitizer.clear()
        }
    }

    // 第一步：自动探测跳转入口
    LaunchedEffect(probeTrigger) {
        probing = true
        val wifiNetwork = NetworkBinder.getWifiNetwork(context)
        if (wifiNetwork == null) {
            cm?.bindProcessToNetwork(null)
            probeResult = HttpProbeResult(error = "未检测到已连接的 Wi-Fi，请先连接目标学校校园网")
            statusText = "未检测到 Wi-Fi 连接"
            manualBarExpanded = true
            probing = false
            return@LaunchedEffect
        }
        cm?.bindProcessToNetwork(wifiNetwork)
        val ip = NetworkBinder.getIpv4(context, wifiNetwork).orEmpty()
        statusText = if (ip.isNotEmpty()) {
            "Wi-Fi 已绑定 ($ip) · 正在探测认证跳转…"
        } else {
            "Wi-Fi 已绑定 · 正在探测认证跳转…"
        }

        val result = ProbeNetworkRunner.probePortalEntry(context)
        probeResult = result
        probing = false

        when {
            result.alreadyOnline -> {
                statusText = "当前网络已连外网，请先在学校认证页下线后再探测"
                manualBarExpanded = true
            }
            !result.redirectUrl.isNullOrBlank() -> {
                val target = result.redirectUrl
                loadedUrl = target
                manualUrlInput = target
                statusText = "已命中入口 (${result.gatewayIp ?: "网关"}) · 请在下方点一次登录"
                webViewRef?.loadUrl(target)
            }
            else -> {
                statusText = result.error ?: "未探测到跳转，请手动输入学校认证页网址"
                manualBarExpanded = true
            }
        }
    }

    val loadManualUrl: () -> Unit = {
        val normalized = ProbeNetworkRunner.normalizeUserUrl(manualUrlInput)
        if (normalized.toHttpUrlOrNull() == null) {
            Toast.makeText(context, "请输入有效网址（如 http://10.255.255.2）", Toast.LENGTH_SHORT).show()
        } else {
            manualUrlInput = normalized
            loadedUrl = normalized
            scope.launch {
                probing = true
                statusText = "正在加载手动认证网址…"
                val result = ProbeNetworkRunner.probePortalEntry(context, manualUrl = normalized)
                probeResult = result
                probing = false
                val target = result.redirectUrl ?: normalized
                loadedUrl = target
                statusText = "已加载认证页 · 请点击一次登录以捕获协议"
                webViewRef?.loadUrl(target)
            }
        }
    }

    val jsBridge = remember(sanitizer) {
        ProbeJsBridge(
            sanitizer = sanitizer,
            onCaptured = { record ->
                mainHandler.post {
                    capturedList.add(record)
                }
            },
            onHintsUpdated = { hints ->
                mainHandler.post {
                    interactiveHints = hints
                }
            },
        )
    }

    BackHandler {
        when {
            showReportModal -> showReportModal = false
            webViewRef?.canGoBack() == true -> webViewRef?.goBack()
            else -> onDismiss()
        }
    }

    Surface(
        color = colors.background,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
                // ---------- 顶部极简状态栏 ----------
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = "← 返回",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onBackground,
                        modifier = Modifier
                            .clickable { onDismiss() }
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "协议探测",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onBackground,
                        )
                        Text(
                            text = "已捕获 ${capturedList.size} 条请求 · ${liveAnalysis.vendor.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (liveAnalysis.vendor == DetectedVendor.UNSUPPORTED_INTERACTIVE) {
                                colors.danger
                            } else {
                                colors.secondary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.onBackground)
                            .clickable { showReportModal = true }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "查看/复制报告",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.background,
                        )
                    }
                }

                HorizontalHairline()

                // ---------- 状态与快捷操作条 ----------
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.background)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (probeResult?.alreadyOnline == true || !probeResult?.error.isNullOrBlank()) {
                            colors.danger
                        } else {
                            colors.onBackground
                        },
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SmallActionChip(
                            label = if (probing) "探测中…" else "重新探测",
                            enabled = !probing,
                            onClick = {
                                capturedList.clear()
                                interactiveHints = PageInteractiveHints()
                                sanitizer.clear()
                                probeTrigger++
                            },
                        )
                        SmallActionChip(
                            label = if (manualBarExpanded) "收起网址" else "手动网址",
                            enabled = true,
                            onClick = { manualBarExpanded = !manualBarExpanded },
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = if (hideAccount) "已隐藏学号" else "保留学号",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted,
                            modifier = Modifier.clickable { hideAccount = !hideAccount },
                        )
                    }

                    if (manualBarExpanded) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedTextField(
                                value = manualUrlInput,
                                onValueChange = { manualUrlInput = it },
                                label = { Text("手动输入认证页网址") },
                                placeholder = { Text("例如 http://10.255.255.2") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go,
                                ),
                                keyboardActions = KeyboardActions(onGo = { loadManualUrl() }),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = colors.onBackground,
                                    unfocusedTextColor = colors.onBackground,
                                    focusedBorderColor = colors.onBackground,
                                    unfocusedBorderColor = colors.divider,
                                    focusedLabelColor = colors.secondary,
                                    unfocusedLabelColor = colors.secondary,
                                    cursorColor = colors.onBackground,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = loadManualUrl,
                                modifier = Modifier.height(52.dp),
                            ) {
                                Text("加载", color = colors.onBackground)
                            }
                        }
                    }
                }

                HorizontalHairline()

                // ---------- 脱敏提示与交互警示条 ----------
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "提示：密码随便填 123456 即可，或填真实密码——导出时会自动打码",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondary,
                    )
                    if (liveAnalysis.vendor == DetectedVendor.UNSUPPORTED_INTERACTIVE) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${liveAnalysis.vendor.summary}（${liveAnalysis.interactiveHint}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.danger,
                        )
                    }
                }

                HorizontalHairline()

                // ---------- 内置 WebView 定点抓包区域 ----------
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(colors.background),
                ) {
                    if (loadedUrl.isBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colors.background)
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.Start) {
                                Text(
                                    text = when {
                                        probing -> "正在探测校园网入口…"
                                        probeResult?.alreadyOnline == true -> "当前网络已连外网（HTTP 204）"
                                        else -> "尚未加载认证网页"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onBackground,
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = when {
                                        probing -> "正在通过 Wi-Fi 网卡请求跳转地址，请稍候。"
                                        probeResult?.alreadyOnline == true ->
                                            "设备当前处于已认证可上网状态，网关不会弹出登录页。\n\n如需抓包测试：\n1. 请先前往学校认证页下线/注销，再点上方「重新探测」；\n2. 或直接在上方输入认证页网址（如 http://10.255.255.2）点击「加载」。"
                                        else ->
                                            "未收到网关跳转，请检查是否已连接校园网 Wi-Fi，或在上方「手动网址」中输入认证页面地址点击「加载」。"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondary,
                                )
                            }
                        }
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        useWideViewPort = true
                                        loadWithOverviewMode = true
                                        builtInZoomControls = true
                                        displayZoomControls = false
                                        cacheMode = WebSettings.LOAD_NO_CACHE
                                        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                        @Suppress("DEPRECATION")
                                        saveFormData = false
                                        @Suppress("DEPRECATION")
                                        savePassword = false
                                    }
                                    addJavascriptInterface(jsBridge, ProbeJsBridge.BRIDGE_NAME)
                                    webViewClient = object : WebViewClient() {

                                        override fun shouldInterceptRequest(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                        ): WebResourceResponse? {
                                            val reqUrl = request?.url?.toString().orEmpty()
                                            if (reqUrl.isNotBlank() && shouldRecordRequest(reqUrl, probeResult, loadedUrl)) {
                                                val record = CapturedRequestRecord(
                                                    timestampMs = System.currentTimeMillis(),
                                                    method = request?.method?.ifBlank { "GET" } ?: "GET",
                                                    url = reqUrl,
                                                    headers = request?.requestHeaders ?: emptyMap(),
                                                    source = "WEBVIEW",
                                                )
                                                mainHandler.post {
                                                    capturedList.add(record)
                                                }
                                            }
                                            return null
                                        }

                                        override fun onPageStarted(
                                            view: WebView?,
                                            url: String?,
                                            favicon: android.graphics.Bitmap?,
                                        ) {
                                            super.onPageStarted(view, url, favicon)
                                            if (!url.isNullOrBlank()) {
                                                loadedUrl = url
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            view?.evaluateJavascript(ProbeJsBridge.INJECT_SCRIPT, null)
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?,
                                        ) {
                                            super.onReceivedError(view, request, error)
                                            if (request?.isForMainFrame == true) {
                                                val desc = error?.description?.toString().orEmpty()
                                                statusText = "页面加载受阻：$desc（可尝试手动输入认证页网址）"
                                            }
                                        }

                                        override fun onReceivedSslError(
                                            view: WebView?,
                                            handler: SslErrorHandler?,
                                            error: SslError?,
                                        ) {
                                            val host = error?.url?.toHttpUrlOrNull()?.host.orEmpty()
                                            pendingSslHost = host.ifBlank { "局域网网关" }
                                            pendingSslHandler = handler
                                        }
                                    }
                                    webViewRef = this
                                    loadUrl(loadedUrl)
                                }
                            },
                            update = { wv ->
                                if (loadedUrl.isNotBlank() && wv.url.isNullOrBlank()) {
                                    wv.loadUrl(loadedUrl)
                                }
                            },
                        )
                    }
                }
            }
        }

    // 自签名局域网 HTTPS 网关确认框（不静默放行，由用户确认）
    val sslHandler = pendingSslHandler
    if (sslHandler != null) {
        AlertDialog(
            onDismissRequest = {
                sslHandler.cancel()
                pendingSslHandler = null
            },
            containerColor = colors.background,
            title = { Text("内网证书提示", color = colors.onBackground) },
            text = {
                Text(
                    "目标地址（$pendingSslHost）使用了自签名或不受信任证书。校园网局域网门户常出现此情况，是否继续加载以完成协议探测？",
                    color = colors.secondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    sslHandler.proceed()
                    pendingSslHandler = null
                }) {
                    Text("继续加载", color = colors.onBackground)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    sslHandler.cancel()
                    pendingSslHandler = null
                }) {
                    Text("取消", color = colors.secondary)
                }
            },
        )
    }

    // ---------- 诊断报告预览与确认复制弹窗 ----------
    if (showReportModal) {
        val report = remember(
            probeResult,
            capturedList.size,
            interactiveHints,
            hideAccount,
            appVersion,
        ) {
            ProbeReportBuilder.build(
                appVersion = appVersion,
                probeResult = probeResult,
                capturedRequests = capturedList.toList(),
                interactiveHints = interactiveHints,
                sanitizer = sanitizer,
                hideAccount = hideAccount,
            )
        }
        val reportJson = remember(report) { report.toPrettyJson() }
        val reportBytes = remember(reportJson) { reportJson.toByteArray(Charsets.UTF_8).size }

        AlertDialog(
            onDismissRequest = { showReportModal = false },
            containerColor = colors.background,
            title = {
                Column {
                    Text(
                        text = "诊断报告预览",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onBackground,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "识别结论：${report.detectedVendor.displayName} · 约 ${String.format("%.1f", reportBytes / 1024.0)} KB",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (report.detectedVendor == DetectedVendor.UNSUPPORTED_INTERACTIVE) {
                            colors.danger
                        } else {
                            colors.secondary
                        },
                    )
                }
            },
            text = {
                Column {
                    Text(
                        text = report.detectedVendor.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondary,
                    )
                    if (report.draftSchoolProfile != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "已附带自动解析的 Dr.COM 配置草稿，可直接用于补充 SchoolProfile。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onBackground,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    // 脱敏保护开关：同时隐藏学号/账号（默认开启）
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "同时隐藏学号/账号",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onBackground,
                            )
                            Text(
                                text = "替换为 ***USER***（密码始终强制打码）",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                        Switch(
                            checked = hideAccount,
                            onCheckedChange = { hideAccount = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.background,
                                checkedTrackColor = colors.onBackground,
                                uncheckedThumbColor = colors.onBackground,
                                uncheckedTrackColor = colors.divider,
                                uncheckedBorderColor = colors.divider,
                            ),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 300.dp)
                            .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                            .background(colors.background)
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        SelectionContainer {
                            Text(
                                text = reportJson,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                ),
                                color = colors.onBackground,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.onBackground)
                        .clickable {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("静连协议诊断报告", reportJson))
                            Toast.makeText(context, "脱敏诊断报告已复制，可提交适配", Toast.LENGTH_SHORT).show()
                            showReportModal = false
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "确认无明文 · 复制报告",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.background,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showReportModal = false }) {
                    Text("关闭", color = colors.secondary)
                }
            },
        )
    }
}

/** 过滤静态资源并判断是否为网关同域或认证关键路径 GET 请求 */
private fun shouldRecordRequest(
    rawUrl: String,
    probeResult: HttpProbeResult?,
    loadedUrl: String,
): Boolean {
    val parsed = rawUrl.toHttpUrlOrNull() ?: return false
    val pathLower = parsed.encodedPath.lowercase()
    if (STATIC_ASSET_EXTENSIONS.any { pathLower.endsWith(it) }) {
        return false
    }
    val lowerFull = rawUrl.lowercase()
    if (PROTOCOL_PATH_KEYWORDS.any { lowerFull.contains(it) }) {
        return true
    }
    val gatewayHost = probeResult?.gatewayIp?.takeIf { it.isNotBlank() }
        ?: loadedUrl.toHttpUrlOrNull()?.host
    return gatewayHost != null && parsed.host.equals(gatewayHost, ignoreCase = true)
}

@Composable
private fun HorizontalHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(CampusTheme.colors.divider),
    )
}

@Composable
private fun SmallActionChip(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = CampusTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
            .background(colors.background)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) colors.onBackground else colors.muted,
        )
    }
}
