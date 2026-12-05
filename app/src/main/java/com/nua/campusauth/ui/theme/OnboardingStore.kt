package com.nua.campusauth.ui.theme

import android.content.Context
import android.content.SharedPreferences

/**
 * 首次启动引导标记（独立于业务设置，避免影响认证逻辑）。
 */
class OnboardingStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("ui_onboarding", Context.MODE_PRIVATE)

    /** 是否已完成首次引导 */
    fun isCompleted(): Boolean = prefs.getBoolean(KEY_COMPLETED, false)

    fun markCompleted() {
        prefs.edit().putBoolean(KEY_COMPLETED, true).apply()
    }

    /** 调试/重置用：重新展示引导 */
    fun reset() {
        prefs.edit().putBoolean(KEY_COMPLETED, false).apply()
    }

    companion object {
        private const val KEY_COMPLETED = "hasCompletedOnboarding"
    }
}
