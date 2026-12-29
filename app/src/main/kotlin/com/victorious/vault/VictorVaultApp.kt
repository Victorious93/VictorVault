package com.victorious.vault

import android.app.Application

class VictorVaultApp : Application() {
    lateinit var vault: VaultManager
        private set

    override fun onCreate() {
        super.onCreate()
        vault = VaultManager(this)
    }
}
