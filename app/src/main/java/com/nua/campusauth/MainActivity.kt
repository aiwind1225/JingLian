package com.nua.campusauth

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nua.campusauth.service.MonitorForegroundService
import com.nua.campusauth.ui.screen.HomeScreen
import com.nua.campusauth.ui.screen.HomeViewModel
import com.nua.campusauth.ui.screen.components.OnboardingScreen
import com.nua.campusauth.ui.theme.CampusAutoAuthTheme
import com.nua.campusauth.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {

    // 通知权限请求（Android 13+ 前台服务通知需要）
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* 结果无需处理 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        ensureServiceRunning()

        setContent {
            val viewModel: HomeViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val mode = state.themeMode
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (mode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> systemDark
            }

            // 动态设置状态栏/导航栏：透明底 + 正确的深/浅色图标，避免灰条
            enableEdgeToEdge(
                statusBarStyle = if (darkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                },
                navigationBarStyle = if (darkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                },
            )

            CampusAutoAuthTheme(mode = mode) {
                // 首次启动：展示欢迎与隐私承诺页；完成后进入主界面
                if (!state.onboardingCompleted) {
                    OnboardingScreen(onStart = viewModel::completeOnboarding)
                } else {
                    HomeScreen()
                }
            }
        }
    }

    private fun ensureServiceRunning() {
        val settings = (application as CampusAuthApp).settingsStore.load()
        if (settings.autoAuthEnabled) {
            MonitorForegroundService.start(this)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
