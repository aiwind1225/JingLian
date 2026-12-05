package com.nua.campusauth.ui.theme

import androidx.compose.ui.graphics.Color

// ============================================================
// 瑞士平面极简黑白配色（亮色 + 暗色）
// 亮色：纯白底 #FFFFFF + 纯黑主字 #000000 + #666666 次字 + #E5E5E5 细线
// 暗色：OLED 纯黑底 #000000 + 纯白主字 #FFFFFF + #888888 次字 + #222222 细线
// 唯一彩色：#D93025（认证熔断/权限缺失）
// ============================================================

// 亮色主题
val LightBg = Color(0xFFFFFFFF)          // 纯白底
val LightOnBg = Color(0xFF000000)        // 纯黑主字
val LightSecondary = Color(0xFF666666)   // 次字
val LightDivider = Color(0xFFE5E5E5)     // 细线
val LightMuted = Color(0xFF999999)       // 弱化文字（占位/次要）

// 暗色主题（OLED 纯黑）
val DarkBg = Color(0xFF000000)           // 纯黑底
val DarkOnBg = Color(0xFFFFFFFF)         // 纯白主字
val DarkSecondary = Color(0xFF888888)    // 次字
val DarkDivider = Color(0xFF222222)      // 细线
val DarkMuted = Color(0xFF555555)        // 弱化文字
val DarkBody = Color(0xFFF2F2F2)         // 思源宋体小字正文（OLED 防眩光）

// 唯一彩色：认证熔断 / 权限缺失
val DangerRed = Color(0xFFD93025)

// 状态指示点：绿 = 正常在线，红 = 异常/需处理，灰 = 空闲
val StatusIdle = LightSecondary
val StatusSuccessLight = Color(0xFF1E8E3E)   // 亮色绿
val StatusSuccessDark = Color(0xFF30D158)    // 暗色绿（OLED 下更醒目）
val StatusError = DangerRed
