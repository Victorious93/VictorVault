package com.victorious.vault.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.victorious.vault.VaultManager
import com.victorious.vault.VaultState

/** Screens inside an unlocked vault. Leaving the Unlocked state drops all of them. */
sealed interface Screen {
    data object List : Screen
    data class View(val id: String) : Screen
    data class Edit(val id: String?) : Screen
    data object Generator : Screen
    data object Settings : Screen
}

@Composable
fun VaultRoot(vault: VaultManager) {
    val state by vault.state.collectAsState()
    val busy by vault.busy.collectAsState()
    val message by vault.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        vault.clearMessage()
        snackbar.showSnackbar(m)
    }

    VictorTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                when (val s = state) {
                    VaultState.Loading -> Busy("Loading…")
                    VaultState.NoVault -> SetupScreen(vault)
                    is VaultState.Locked -> UnlockScreen(vault, s)
                    is VaultState.Unreadable -> UnreadableScreen(vault, s)
                    is VaultState.Unlocked -> UnlockedVault(vault, s)
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
                busy?.let { Busy(it) }
            }
        }
    }
}

@Composable
private fun UnlockedVault(vault: VaultManager, s: VaultState.Unlocked) {
    var screen by remember { mutableStateOf<Screen>(Screen.List) }
    BackHandler(enabled = screen != Screen.List) {
        screen = when (val c = screen) {
            is Screen.Edit -> c.id?.let { Screen.View(it) } ?: Screen.List
            else -> Screen.List
        }
    }
    when (val c = screen) {
        Screen.List -> EntryListScreen(vault, s.entries, onOpen = { screen = Screen.View(it) }, onAdd = { screen = Screen.Edit(null) }, onGenerator = { screen = Screen.Generator }, onSettings = { screen = Screen.Settings })
        is Screen.View -> {
            val e = s.entries.firstOrNull { it.id == c.id }
            if (e == null) screen = Screen.List
            else EntryViewScreen(vault, e, onBack = { screen = Screen.List }, onEdit = { screen = Screen.Edit(e.id) }, onDeleted = { screen = Screen.List })
        }
        is Screen.Edit -> EntryEditScreen(
            vault,
            existing = c.id?.let { id -> s.entries.firstOrNull { it.id == id } },
            onDone = { id -> screen = if (id != null) Screen.View(id) else Screen.List },
        )
        Screen.Generator -> GeneratorScreen(vault, onBack = { screen = Screen.List })
        Screen.Settings -> SettingsScreen(vault, s, onBack = { screen = Screen.List })
    }
}

@Composable
fun Busy(text: String) {
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator()
            Text(text, color = Color.White)
        }
    }
}
