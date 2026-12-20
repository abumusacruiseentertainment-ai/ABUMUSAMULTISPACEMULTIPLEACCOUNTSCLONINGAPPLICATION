package com.abumusa.multispace.data.prefs

import android.content.Context
import com.abumusa.multispace.domain.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Non-sensitive user preferences. Secrets live in [com.abumusa.multispace.security.SecureStore]. */
class SettingsStore(context: Context) {

    data class AppSettings(
        val themeMode: ThemeMode = ThemeMode.DARK,
        val appLockEnabled: Boolean = false,
        val biometricEnabled: Boolean = false,
        val autoLockSeconds: Int = 60,
        val onboardingComplete: Boolean = false,
        val hidePrivateSpaceBadge: Boolean = false,
        val notificationsFeedEnabled: Boolean = true,
        val lastCloudSyncAt: Long? = null
    )

    private val prefs = context.applicationContext
        .getSharedPreferences("multispace_settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    private fun read(): AppSettings = AppSettings(
        themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.DARK.name) ?: ThemeMode.DARK.name)
        }.getOrDefault(ThemeMode.DARK),
        appLockEnabled = prefs.getBoolean(KEY_APP_LOCK, false),
        biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC, false),
        autoLockSeconds = prefs.getInt(KEY_AUTO_LOCK, 60),
        onboardingComplete = prefs.getBoolean(KEY_ONBOARDING, false),
        hidePrivateSpaceBadge = prefs.getBoolean(KEY_HIDE_PRIVATE, false),
        notificationsFeedEnabled = prefs.getBoolean(KEY_NOTIFICATION_FEED, true),
        lastCloudSyncAt = prefs.getLong(KEY_LAST_SYNC, 0L).takeIf { it > 0L }
    )

    private fun write(update: (AppSettings) -> AppSettings) {
        val next = update(_state.value)
        prefs.edit()
            .putString(KEY_THEME, next.themeMode.name)
            .putBoolean(KEY_APP_LOCK, next.appLockEnabled)
            .putBoolean(KEY_BIOMETRIC, next.biometricEnabled)
            .putInt(KEY_AUTO_LOCK, next.autoLockSeconds)
            .putBoolean(KEY_ONBOARDING, next.onboardingComplete)
            .putBoolean(KEY_HIDE_PRIVATE, next.hidePrivateSpaceBadge)
            .putBoolean(KEY_NOTIFICATION_FEED, next.notificationsFeedEnabled)
            .putLong(KEY_LAST_SYNC, next.lastCloudSyncAt ?: 0L)
            .apply()
        _state.value = next
    }

    fun setThemeMode(mode: ThemeMode) = write { it.copy(themeMode = mode) }
    fun setAppLockEnabled(enabled: Boolean) = write { it.copy(appLockEnabled = enabled) }
    fun setBiometricEnabled(enabled: Boolean) = write { it.copy(biometricEnabled = enabled) }
    fun setAutoLockSeconds(seconds: Int) = write { it.copy(autoLockSeconds = seconds.coerceIn(0, 3600)) }
    fun setOnboardingComplete(done: Boolean) = write { it.copy(onboardingComplete = done) }
    fun setHidePrivateSpaceBadge(hide: Boolean) = write { it.copy(hidePrivateSpaceBadge = hide) }
    fun setNotificationsFeedEnabled(enabled: Boolean) = write { it.copy(notificationsFeedEnabled = enabled) }
    fun setLastCloudSyncAt(timestamp: Long?) = write { it.copy(lastCloudSyncAt = timestamp) }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_APP_LOCK = "app_lock_enabled"
        const val KEY_BIOMETRIC = "biometric_enabled"
        const val KEY_AUTO_LOCK = "auto_lock_seconds"
        const val KEY_ONBOARDING = "onboarding_complete"
        const val KEY_HIDE_PRIVATE = "hide_private_badge"
        const val KEY_NOTIFICATION_FEED = "notification_feed_enabled"
        const val KEY_LAST_SYNC = "last_cloud_sync"
    }
}
