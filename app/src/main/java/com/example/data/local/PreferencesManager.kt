package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var isDarkMode: Boolean
        get() = prefs.getBoolean(KEY_DARK_MODE, true)
        set(value) = prefs.edit { putBoolean(KEY_DARK_MODE, value) }

    var isAutoRefreshEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_REFRESH, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_REFRESH, value) }

    var isNotificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS, false)
        set(value) = prefs.edit { putBoolean(KEY_NOTIFICATIONS, value) }

    var lastKnownPublicIp: String?
        get() = prefs.getString(KEY_LAST_IP, null)
        set(value) = prefs.edit { putString(KEY_LAST_IP, value) }

    companion object {
        private const val PREFS_NAME = "ip_checker_prefs"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_AUTO_REFRESH = "auto_refresh"
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
        private const val KEY_LAST_IP = "last_known_public_ip"
    }
}
