package com.nua.campusauth.ui.theme

import android.content.Context
import android.content.SharedPreferences

/**
 * 外观主题偏好存储（独立于业务设置，避免影响认证逻辑）。
 */
class ThemeStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("ui_theme", Context.MODE_PRIVATE)

    fun load(): ThemeMode = ThemeMode.from(prefs.getString(KEY_MODE, "system"))

    fun save(mode: ThemeMode) {
        prefs.edit().putString(KEY_MODE, mode.value).apply()
    }

    companion object {
        private const val KEY_MODE = "theme_mode"
    }
}
