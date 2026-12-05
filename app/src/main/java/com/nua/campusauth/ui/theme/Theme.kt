package com.nua.campusauth.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// ============================================================
// 瑞士平面极简黑白主题
// 提供扩展语义色（CampusColors），组件通过它取色，而非 Material 默认。
// ============================================================

/** 扩展语义色：背景/主字/次字/细线/弱化/正文/危险 */
data class CampusColors(
    val background: Color,
    val onBackground: Color,
    val secondary: Color,
    val divider: Color,
    val muted: Color,
    val bodyText: Color,
    val danger: Color,
    val statusIdle: Color,
    val statusSuccess: Color,
    val statusError: Color,
)

val LocalCampusColors = staticCompositionLocalOf {
    CampusColors(
        background = LightBg,
        onBackground = LightOnBg,
        secondary = LightSecondary,
        divider = LightDivider,
        muted = LightMuted,
        bodyText = LightOnBg,
        danger = DangerRed,
        statusIdle = StatusIdle,
        statusSuccess = StatusSuccessLight,
        statusError = StatusError,
    )
}

private val LightColorScheme = lightColorScheme(
    primary = LightOnBg,
    onPrimary = LightBg,
    secondary = LightSecondary,
    onSecondary = LightBg,
    background = LightBg,
    onBackground = LightOnBg,
    surface = LightBg,
    onSurface = LightOnBg,
    surfaceVariant = LightBg,
    onSurfaceVariant = LightSecondary,
    outline = LightDivider,
    error = DangerRed,
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkOnBg,
    onPrimary = DarkBg,
    secondary = DarkSecondary,
    onSecondary = DarkBg,
    background = DarkBg,
    onBackground = DarkOnBg,
    surface = DarkBg,
    onSurface = DarkOnBg,
    surfaceVariant = DarkBg,
    onSurfaceVariant = DarkSecondary,
    outline = DarkDivider,
    error = DangerRed,
)

private val LightCampusColors = CampusColors(
    background = LightBg,
    onBackground = LightOnBg,
    secondary = LightSecondary,
    divider = LightDivider,
    muted = LightMuted,
    bodyText = LightOnBg,
    danger = DangerRed,
    statusIdle = StatusIdle,
    statusSuccess = StatusSuccessLight,
    statusError = StatusError,
)

private val DarkCampusColors = CampusColors(
    background = DarkBg,
    onBackground = DarkOnBg,
    secondary = DarkSecondary,
    divider = DarkDivider,
    muted = DarkMuted,
    bodyText = DarkBody,
    danger = DangerRed,
    statusIdle = DarkSecondary,
    statusSuccess = StatusSuccessDark,
    statusError = DangerRed,
)

@Composable
fun CampusAutoAuthTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> systemDark
    }
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val campusColors = if (darkTheme) DarkCampusColors else LightCampusColors

    CompositionLocalProvider(LocalCampusColors provides campusColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}

/** 便捷访问扩展语义色 */
object CampusTheme {
    val colors: CampusColors
        @Composable get() = LocalCampusColors.current
}
