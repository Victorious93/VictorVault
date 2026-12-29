package com.victorious.vault.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.victorious.vault.Settings
import com.victorious.vault.VaultManager
import com.victorious.vault.VaultState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(vault: VaultManager, s: VaultState.Unlocked, onBack: () -> Unit) {
    val activity = LocalContext.current as FragmentActivity
    val scope = rememberCoroutineScope()
    var autoLock by remember { mutableIntStateOf(vault.settings.autoLockSeconds) }
    var changePw by remember { mutableStateOf(false) }
    var exportPw by remember { mutableStateOf<Pair<String, String>?>(null) }
    var askExport by remember { mutableStateOf(false) }
    var importUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val biometricAvailable = remember { canUseStrongBiometric(activity) }

    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        vault.pickerOpen = false
        val p = exportPw
        exportPw = null
        if (uri != null && p != null) vault.export(uri, p.first.toCharArray(), p.second.toCharArray())
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        vault.pickerOpen = false
        importUri = uri
    }

    Scaffold(topBar = { VaultTopBar("Settings", onBack = onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Unlock", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Fingerprint unlock")
                    Text(
                        if (biometricAvailable) "Uses a strong fingerprint and a key kept in the phone's secure hardware. Adding a new fingerprint turns it off."
                        else "Not available: this phone has no strong fingerprint set up.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = s.hasBiometric,
                    enabled = biometricAvailable || s.hasBiometric,
                    onCheckedChange = { on ->
                        if (!on) vault.disableBiometric()
                        else vault.biometricEnrollCipher()?.let { cipher ->
                            showBiometricPrompt(activity, "Turn on fingerprint unlock", cipher, onSuccess = { vault.enableBiometric(it) }, onError = {})
                        }
                    },
                )
            }
            OutlinedButton(onClick = { changePw = true }) { Text("Change master password") }

            HorizontalDivider()
            Text("Auto-lock", style = MaterialTheme.typography.titleMedium)
            Text(
                "Locks when the screen turns off, after this long in the background, and after " +
                    "${Settings.FOREGROUND_IDLE_SECONDS / 60} minutes untouched.",
                style = MaterialTheme.typography.bodySmall,
            )
            Settings.AUTO_LOCK_CHOICES.forEach { (secs, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = autoLock == secs, onClick = { autoLock = secs; vault.settings.autoLockSeconds = secs })
                    Text(label)
                }
            }

            HorizontalDivider()
            Text("Backup", style = MaterialTheme.typography.titleMedium)
            Text(
                "An export is the only backup. It is encrypted with its own password. Losing the phone without an " +
                    "export loses the vault.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = { askExport = true }) { Text("Export an encrypted backup") }
            OutlinedButton(onClick = { vault.pickerOpen = true; importPicker.launch(arrayOf("*/*")) }) { Text("Import an export file") }

            HorizontalDivider()
            Text("About", style = MaterialTheme.typography.titleMedium)
            Text("VictorVault 0.1.0 (Phase 1). Works offline: the app has no internet permission.")
            Text("Argon2id: ${s.params.memoryKiB / 1024} MiB, ${s.params.iterations} passes.", style = MaterialTheme.typography.bodySmall)
            Text(NOT_REVIEWED, color = MaterialTheme.colorScheme.error)
            Text("GPL-3.0 · Victorious Framework", style = MaterialTheme.typography.bodySmall)
        }
    }

    if (changePw) {
        var current by remember { mutableStateOf("") }
        var next by remember { mutableStateOf("") }
        var again by remember { mutableStateOf("") }
        val ok = current.isNotEmpty() && next.length >= MIN_MASTER_LENGTH && next == again
        AlertDialog(
            onDismissRequest = { changePw = false },
            title = { Text("Change master password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PasswordField(current, { current = it }, "Current master password", imeAction = ImeAction.Next)
                    PasswordField(next, { next = it }, "New master password", imeAction = ImeAction.Next)
                    StrengthLine(next)
                    PasswordField(again, { again = it }, "New one again")
                    Text("There is no recovery if you forget it.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(enabled = ok, onClick = {
                    vault.changePassword(current.toCharArray(), next.toCharArray())
                    current = ""; next = ""; again = ""
                    changePw = false
                }) { Text("Change") }
            },
            dismissButton = { TextButton(onClick = { changePw = false }) { Text("Cancel") } },
        )
    }

    if (askExport) {
        var master by remember { mutableStateOf("") }
        var pw1 by remember { mutableStateOf("") }
        var pw2 by remember { mutableStateOf("") }
        val ok = master.isNotEmpty() && pw1.length >= MIN_MASTER_LENGTH && pw1 == pw2
        AlertDialog(
            onDismissRequest = { askExport = false },
            title = { Text("Export an encrypted backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PasswordField(master, { master = it }, "Master password", imeAction = ImeAction.Next)
                    Text("Choose a password for this export. A different one from the master password is better.", style = MaterialTheme.typography.bodySmall)
                    PasswordField(pw1, { pw1 = it }, "Export password", imeAction = ImeAction.Next)
                    StrengthLine(pw1)
                    PasswordField(pw2, { pw2 = it }, "Export password again")
                }
            },
            confirmButton = {
                TextButton(enabled = ok, onClick = {
                    exportPw = master to pw1
                    master = ""; pw1 = ""; pw2 = ""
                    askExport = false
                    val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                    vault.pickerOpen = true
                    exportPicker.launch("victorvault-$day.vvexport")
                }) { Text("Choose where to save") }
            },
            dismissButton = { TextButton(onClick = { askExport = false }) { Text("Cancel") } },
        )
    }

    importUri?.let { uri ->
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { importUri = null },
            title = { Text("Import an export file") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("New logins are added. When a login is in both, the newer copy is kept.")
                    PasswordField(pw, { pw = it }, "Export password")
                }
            },
            confirmButton = {
                TextButton(enabled = pw.isNotEmpty(), onClick = {
                    val chars = pw.toCharArray()
                    pw = ""
                    importUri = null
                    scope.launch { vault.readExport(uri, chars)?.let { vault.mergeImport(it) } }
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { importUri = null }) { Text("Cancel") } },
        )
    }
}
