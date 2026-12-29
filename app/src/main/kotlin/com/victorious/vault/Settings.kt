package com.victorious.vault

import android.content.Context

/** Non-secret preferences. Nothing here is a password, key or entry. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Seconds in the background before the vault locks. 0 means lock as soon as the app is left. */
    var autoLockSeconds: Int
        get() = prefs.getInt(KEY_AUTO_LOCK, 60)
        set(value) = prefs.edit().putInt(KEY_AUTO_LOCK, value).apply()

    companion object {
        private const val KEY_AUTO_LOCK = "auto_lock_seconds"
        val AUTO_LOCK_CHOICES = listOf(0 to "Immediately", 30 to "30 seconds", 60 to "1 minute", 300 to "5 minutes", 900 to "15 minutes")

        /** While the app is open but untouched, it locks after this long whatever the setting. */
        const val FOREGROUND_IDLE_SECONDS = 300

        /** Copied values are cleared from the clipboard after this long. */
        const val CLIPBOARD_CLEAR_SECONDS = 30
    }
}
