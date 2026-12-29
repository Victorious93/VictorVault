package com.victorious.vault.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.victorious.vault.VaultManager
import com.victorious.vault.VaultState
import com.victorious.vault.crypto.VaultEntry
import kotlinx.coroutines.launch

const val MIN_MASTER_LENGTH = 10

@Composable
private fun Page(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}

/** New master password, twice, with the no-recovery warning. Used for first run and for restore. */
@Composable
private fun NewMasterPasswordForm(buttonText: String, onSubmit: (CharArray) -> Unit) {
    var pw1 by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    PasswordField(pw1, { pw1 = it }, "New master password", imeAction = ImeAction.Next)
    StrengthLine(pw1)
    PasswordField(pw2, { pw2 = it }, "Type it again")
    val tooShort = pw1.length < MIN_MASTER_LENGTH
    val mismatch = pw2.isNotEmpty() && pw1 != pw2
    if (pw1.isNotEmpty() && tooShort) Text("Use at least $MIN_MASTER_LENGTH characters.", color = MaterialTheme.colorScheme.error)
    if (mismatch) Text("The two passwords are different.", color = MaterialTheme.colorScheme.error)
    Text(
        "There is no way to recover a forgotten master password. Nobody, including the people who made " +
            "VictorVault, can open the vault without it.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Button(
        onClick = {
            val chars = pw1.toCharArray()
            pw1 = ""; pw2 = ""
            onSubmit(chars)
        },
        enabled = !tooShort && pw1 == pw2,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(buttonText) }
}

/** Pick an export file, ask its password, and hand back the entries it holds. */
@Composable
private fun rememberExportReader(vault: VaultManager, onEntries: (List<VaultEntry>) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<android.net.Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vault.pickerOpen = false
        picked = uri
    }
    picked?.let { uri ->
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text("Export password") },
            text = { PasswordField(pw, { pw = it }, "Password of the export file") },
            confirmButton = {
                TextButton(onClick = {
                    val chars = pw.toCharArray()
                    pw = ""
                    picked = null
                    scope.launch { vault.readExport(uri, chars)?.let(onEntries) }
                }) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { picked = null }) { Text("Cancel") } },
        )
    }
    return {
        vault.pickerOpen = true
        picker.launch(arrayOf("*/*"))
    }
}

@Composable
fun SetupScreen(vault: VaultManager) {
    var restored by remember { mutableStateOf<List<VaultEntry>?>(null) }
    val pickExport = rememberExportReader(vault) { restored = it }
    Page {
        Text("VictorVault", style = MaterialTheme.typography.headlineSmall)
        Text(NOT_REVIEWED, color = MaterialTheme.colorScheme.error)
        val r = restored
        if (r == null) {
            Text("Make a master password. It unlocks the vault and is never stored.")
            NewMasterPasswordForm("Create vault") { vault.createVault(it) }
            OutlinedButton(onClick = pickExport, modifier = Modifier.fillMaxWidth()) { Text("Restore from an export file") }
        } else {
            Text("The export holds ${r.size} entries. Make a master password for the restored vault.")
            NewMasterPasswordForm("Restore vault") { vault.createVault(it, r) }
            TextButton(onClick = { restored = null }) { Text("Cancel restore") }
        }
    }
}

@Composable
fun UnlockScreen(vault: VaultManager, s: VaultState.Locked) {
    val activity = LocalContext.current as FragmentActivity
    var pw by remember { mutableStateOf("") }
    var askPrevious by remember { mutableStateOf(false) }

    fun fingerprint() {
        val cipher = vault.biometricUnlockCipher() ?: return
        showBiometricPrompt(activity, "Unlock VictorVault", cipher, onSuccess = { vault.unlockWithBiometric(it) }, onError = {})
    }

    LaunchedEffect(s.hasBiometric) {
        if (s.hasBiometric && canUseStrongBiometric(activity)) fingerprint()
    }

    Page {
        Text("VictorVault is locked", style = MaterialTheme.typography.headlineSmall)
        PasswordField(pw, { pw = it }, "Master password")
        Button(
            onClick = {
                val chars = pw.toCharArray()
                pw = ""
                vault.unlockWithPassword(chars)
            },
            enabled = pw.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Unlock") }
        if (s.hasBiometric) {
            OutlinedButton(onClick = { fingerprint() }, modifier = Modifier.fillMaxWidth()) { Text("Use fingerprint") }
        }
        if (s.hasPrevious) {
            TextButton(onClick = { askPrevious = true }) { Text("The right password doesn't work? Try the previous copy") }
        }
    }

    if (askPrevious) {
        var ppw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askPrevious = false },
            title = { Text("Open the previous copy") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "VictorVault keeps the vault as it was before the last save. If the current file opens with " +
                            "this password, it is used instead. Otherwise the current file is kept aside, not deleted.",
                    )
                    PasswordField(ppw, { ppw = it }, "Master password")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val chars = ppw.toCharArray()
                    ppw = ""
                    askPrevious = false
                    vault.openPrevious(chars)
                }, enabled = ppw.isNotEmpty()) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { askPrevious = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun UnreadableScreen(vault: VaultManager, s: VaultState.Unreadable) {
    var restored by remember { mutableStateOf<List<VaultEntry>?>(null) }
    var pw by remember { mutableStateOf("") }
    val pickExport = rememberExportReader(vault) { restored = it }
    Page {
        Text("The vault can't be read", style = MaterialTheme.typography.headlineSmall)
        Text("Reason: ${s.reason}.")
        Text(
            "Nothing was deleted, and VictorVault will not save over this file. It is never treated as an empty vault.",
        )
        val r = restored
        if (r != null) {
            Text("The export holds ${r.size} entries. The unreadable file will be kept aside, then a new vault made from the export.")
            NewMasterPasswordForm("Restore vault") { vault.restoreOverUnreadable(it, r) }
            TextButton(onClick = { restored = null }) { Text("Cancel restore") }
            return@Page
        }
        if (s.hasPrevious) {
            Text("VictorVault kept a copy from before the last save.", style = MaterialTheme.typography.titleMedium)
            PasswordField(pw, { pw = it }, "Master password")
            Button(onClick = {
                val chars = pw.toCharArray()
                pw = ""
                vault.openPrevious(chars)
            }, enabled = pw.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Open the previous copy") }
        }
        OutlinedButton(onClick = pickExport, modifier = Modifier.fillMaxWidth()) { Text("Restore from an export file") }
    }
}
