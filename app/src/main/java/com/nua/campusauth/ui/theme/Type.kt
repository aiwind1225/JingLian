package com.nua.campusauth.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nua.campusauth.R

// ============================================================
// 排版层级（对标参考稿：大字号 + 紧凑行高）：
//   Display / Headline  -> harmony_sans_display（鸿蒙黑体，Bold/Black）
//   UI Body / Label     -> source_han_serif_ui（思源宋体 Medium，字距 +0.3sp）
//   Data / Log          -> FontFamily.Monospace（防动态内容缺字）
// ============================================================

// 鸿蒙黑体（显示字体）
private val HarmonySans = FontFamily(
    Font(R.font.harmony_sans_display, FontWeight.Normal),
    Font(R.font.harmony_sans_display, FontWeight.Medium),
    Font(R.font.harmony_sans_display, FontWeight.Bold),
    Font(R.font.harmony_sans_display, FontWeight.Black),
)

// 思源宋体（正文/标签字体，Medium）
private val SourceHanSerif = FontFamily(
    Font(R.font.source_han_serif_ui, FontWeight.Normal),
    Font(R.font.source_han_serif_ui, FontWeight.Medium),
    Font(R.font.source_han_serif_ui, FontWeight.Bold),
)

// 等宽字体（数据/日志）
private val MonoFamily = FontFamily.Monospace

val Typography = Typography(
    // ---- Display / Headline（鸿蒙黑体）----
    // Hero 状态大字
    displayLarge = TextStyle(
        fontFamily = HarmonySans,
        fontWeight = FontWeight.Black,
        fontSize = 46.sp,
        lineHeight = 54.sp,
        letterSpacing = 0.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = HarmonySans,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 38.sp,
    ),
    // 顶栏 App 名
    titleLarge = TextStyle(
        fontFamily = HarmonySans,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    ),
    // 主按钮文字
    titleMedium = TextStyle(
        fontFamily = HarmonySans,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    // 分区小标题（灰）
    titleSmall = TextStyle(
        fontFamily = HarmonySans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),

    // ---- UI Body / Label（思源宋体 Medium，字距 +0.3sp）----
    // 账号内容行 / 主内容
    bodyLarge = TextStyle(
        fontFamily = SourceHanSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.3.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = SourceHanSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.3.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = SourceHanSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.3.sp,
    ),
    // 开关行 / 分段控件主文字
    labelLarge = TextStyle(
        fontFamily = SourceHanSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.3.sp,
    ),
    // 状态标签 / 次要操作
    labelMedium = TextStyle(
        fontFamily = SourceHanSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.3.sp,
    ),
    // 数据行（SSID / IP / 日志 / 输入框）
    labelSmall = TextStyle(
        fontFamily = MonoFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
)
