package com.victorious.vault.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.victorious.vault.VaultManager
import com.victorious.vault.crypto.AppLink
import com.victorious.vault.crypto.VaultEntry
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultTopBar(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}) {
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { if (onBack != null) TextButton(onClick = onBack) { Text("Back") } },
        actions = { actions() },
    )
}

@Composable
fun EntryListScreen(
    vault: VaultManager,
    entries: List<VaultEntry>,
    onOpen: (String) -> Unit,
    onAdd: () -> Unit,
    onGenerator: () -> Unit,
    onSettings: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val q = query.trim().lowercase()
    val shown = if (q.isEmpty()) entries else entries.filter { e ->
        e.title.lowercase().contains(q) || e.username.lowercase().contains(q) ||
            e.origins.any { it.lowercase().contains(q) } || e.apps.any { it.packageName.lowercase().contains(q) }
    }
    Scaffold(
        topBar = {
            VaultTopBar("VictorVault", onBack = null) {
                IconButton(onClick = { vault.lock() }) { Icon(Icons.Filled.Lock, contentDescription = "Lock now") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Password generator") }, onClick = { menu = false; onGenerator() })
                        DropdownMenuItem(text = { Text("Settings") }, onClick = { menu = false; onSettings() })
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) { Icon(Icons.Filled.Add, contentDescription = "Add a login") }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (entries.isEmpty()) {
                Text(
                    "No logins yet. Tap + to add one.\n\n$NOT_REVIEWED",
                    modifier = Modifier.padding(24.dp),
                )
            } else if (shown.isEmpty()) {
                Text("Nothing matches \"$query\".", modifier = Modifier.padding(24.dp))
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.id }) { e ->
                    Column(
                        Modifier.fillMaxWidth().clickable { onOpen(e.id) }.padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        Text(e.title.ifBlank { "(no title)" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = listOfNotNull(e.username.takeIf { it.isNotBlank() }, e.origins.firstOrNull()).joinToString("  ·  ")
                        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun FieldRow(label: String, value: String, secret: Boolean = false, onCopy: (() -> Unit)?) {
    var shown by remember { mutableStateOf(!secret) }
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (shown) value.ifEmpty { "-" } else "••••••••••",
                modifier = Modifier.weight(1f),
                fontFamily = if (secret) FontFamily.Monospace else null,
            )
            if (secret) TextButton(onClick = { shown = !shown }) { Text(if (shown) "Hide" else "Show") }
            if (onCopy != null && value.isNotEmpty()) TextButton(onClick = onCopy) { Text("Copy") }
        }
    }
}

@Composable
fun EntryViewScreen(vault: VaultManager, e: VaultEntry, onBack: () -> Unit, onEdit: () -> Unit, onDeleted: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    Scaffold(topBar = {
        VaultTopBar(e.title.ifBlank { "(no title)" }, onBack = onBack) { TextButton(onClick = onEdit) { Text("Edit") } }
    }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FieldRow("Username", e.username, onCopy = { vault.clipboard.copySensitive(e.username) })
            FieldRow("Password", e.password, secret = true, onCopy = { vault.clipboard.copySensitive(e.password) })
            Text("Copied values are cleared from the clipboard after 30 seconds.", style = MaterialTheme.typography.bodySmall)
            FieldRow("Websites", e.origins.joinToString("\n"), onCopy = null)
            FieldRow("Apps", e.apps.joinToString("\n") { it.packageName }, onCopy = null)
            FieldRow("Notes", e.notes, onCopy = null)
            Text(
                "Created ${fmt.format(Date(e.createdAt))}\nChanged ${fmt.format(Date(e.updatedAt))}",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this login?") },
            text = { Text("\"${e.title}\" will be removed from the vault. An export made earlier still holds it.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vault.delete(e.id); onDeleted() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun EntryEditScreen(vault: VaultManager, existing: VaultEntry?, onDone: (String?) -> Unit) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var username by remember { mutableStateOf(existing?.username ?: "") }
    var password by remember { mutableStateOf(existing?.password ?: "") }
    var origins by remember { mutableStateOf(existing?.origins?.joinToString("\n") ?: "") }
    var apps by remember { mutableStateOf(existing?.apps?.joinToString("\n") { it.packageName } ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var generator by remember { mutableStateOf(false) }

    Scaffold(topBar = {
        VaultTopBar(if (existing == null) "New login" else "Edit login", onBack = { onDone(existing?.id) })
    }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                username, { username = it }, label = { Text("Username or email") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            )
            PasswordField(password, { password = it }, "Password")
            StrengthLine(password)
            OutlinedButton(onClick = { generator = true }) { Text("Generate a password") }
            OutlinedTextField(
                origins, { origins = it }, label = { Text("Websites, one per line") }, minLines = 2,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            OutlinedTextField(
                apps, { apps = it }, label = { Text("Android app package names, one per line") }, minLines = 1,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Stored now; used for autofill in a later version.") },
            )
            OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            Button(
                enabled = title.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val oldSigners = existing?.apps?.associate { it.packageName to it.signerSha256 } ?: emptyMap()
                    val id = existing?.id ?: vault.newEntryId()
                    vault.upsert(
                        VaultEntry(
                            id = id,
                            title = title.trim(),
                            username = username.trim(),
                            password = password,
                            origins = lines(origins),
                            apps = lines(apps).map { AppLink(it, oldSigners[it] ?: "") },
                            notes = notes,
                            createdAt = existing?.createdAt ?: 0L,
                            updatedAt = 0L,
                        ),
                    )
                    onDone(id)
                },
            ) { Text("Save") }
        }
    }
    if (generator) {
        Dialog(onDismissRequest = { generator = false }) {
            androidx.compose.material3.Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(16.dp)) {
                    GeneratorPanel(onUse = { password = it; generator = false })
                }
            }
        }
    }
}

private fun lines(s: String): List<String> = s.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
