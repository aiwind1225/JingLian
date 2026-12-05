package com.nua.campusauth

import android.app.Application
import com.nua.campusauth.data.AuthConfigStore
import com.nua.campusauth.data.SettingsStore
import com.nua.campusauth.ui.theme.OnboardingStore
import com.nua.campusauth.ui.theme.ThemeStore

class CampusAuthApp : Application() {

    lateinit var configStore: AuthConfigStore
        private set

    lateinit var settingsStore: SettingsStore
        private set

    lateinit var themeStore: ThemeStore
        private set

    lateinit var onboardingStore: OnboardingStore
        private set

    override fun onCreate() {
        super.onCreate()
        configStore = AuthConfigStore(this)
        settingsStore = SettingsStore(this)
        themeStore = ThemeStore(this)
        onboardingStore = OnboardingStore(this)
    }
}
