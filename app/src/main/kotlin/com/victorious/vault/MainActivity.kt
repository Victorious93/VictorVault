package com.victorious.vault

import android.os.Bundle
import android.os.PowerManager
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import com.victorious.vault.ui.VaultRoot

class MainActivity : FragmentActivity() {
    private val vault get() = (application as VictorVaultApp).vault

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, screen recording or recent-apps thumbnail of any vault screen.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        // Keep other autofill services from reading VictorVault's own screens.
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        setContent { VaultRoot(vault) }
    }

    override fun onStart() {
        super.onStart()
        vault.onForeground()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        val power = getSystemService(PowerManager::class.java)
        vault.onBackground(screenOff = power?.isInteractive == false)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        vault.onUserInteraction()
    }
}
