package com.victorious.vault

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Copies a value marked sensitive (hidden from the clipboard preview on Android 13+) and clears it after
 * [Settings.CLIPBOARD_CLEAR_SECONDS], unless something else has been copied since and is readable.
 */
class Clipboard(private val context: Context, private val scope: CoroutineScope) {
    private var clearJob: Job? = null

    fun copySensitive(text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText(LABEL, text)
        clip.description.extras = PersistableBundle().apply {
            // Same key as ClipDescription.EXTRA_IS_SENSITIVE (API 33); older versions ignore it.
            putBoolean(EXTRA_IS_SENSITIVE, true)
        }
        cm.setPrimaryClip(clip)
        clearJob?.cancel()
        clearJob = scope.launch(Dispatchers.Main) {
            delay(Settings.CLIPBOARD_CLEAR_SECONDS * 1000L)
            clear(cm)
        }
    }

    private fun clear(cm: ClipboardManager) {
        try {
            // In the background, newer Android hides the clip from us (null); clear it then too.
            val label = cm.primaryClipDescription?.label
            if (label != null && label != LABEL) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) cm.clearPrimaryClip()
            else cm.setPrimaryClip(ClipData.newPlainText("", ""))
        } catch (e: SecurityException) {
            // The system refused; nothing more the app can do.
        }
    }

    companion object {
        private const val LABEL = "VictorVault"
        private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
    }
}
