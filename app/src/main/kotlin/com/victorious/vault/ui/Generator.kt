package com.victorious.vault.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.victorious.vault.VaultManager
import com.victorious.vault.crypto.CharsetOptions
import com.victorious.vault.crypto.PassphraseOptions
import com.victorious.vault.crypto.PasswordGenerator

@Composable
fun GeneratorScreen(vault: VaultManager, onBack: () -> Unit) {
    Scaffold(topBar = { VaultTopBar("Password generator", onBack = onBack) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            GeneratorPanel(onCopy = { vault.clipboard.copySensitive(it) })
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}

/** Generator controls. [onUse] fills a field; [onCopy] copies to the clipboard. */
@Composable
fun GeneratorPanel(onUse: ((String) -> Unit)? = null, onCopy: ((String) -> Unit)? = null) {
    val gen = remember { PasswordGenerator() }
    var passphrase by remember { mutableStateOf(false) }
    var length by remember { mutableIntStateOf(20) }
    var lower by remember { mutableStateOf(true) }
    var upper by remember { mutableStateOf(true) }
    var digits by remember { mutableStateOf(true) }
    var symbols by remember { mutableStateOf(true) }
    var clear by remember { mutableStateOf(false) }
    var words by remember { mutableIntStateOf(6) }
    var capitalize by remember { mutableStateOf(false) }
    var number by remember { mutableStateOf(false) }
    var counter by remember { mutableIntStateOf(0) }

    val charOpts = CharsetOptions(length, lower, upper, digits, symbols, clear)
    val phraseOpts = PassphraseOptions(words, "-", capitalize, number)
    val valid = passphrase || (PasswordGenerator.charsets(charOpts).isNotEmpty() && length >= PasswordGenerator.charsets(charOpts).size)
    val value = remember(passphrase, charOpts, phraseOpts, counter) {
        if (!valid) "" else if (passphrase) gen.passphrase(phraseOpts) else gen.generate(charOpts)
    }
    val bits = if (passphrase) PasswordGenerator.entropyBits(phraseOpts) else PasswordGenerator.entropyBits(charOpts)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !passphrase, onClick = { passphrase = false }, label = { Text("Characters") })
            FilterChip(selected = passphrase, onClick = { passphrase = true }, label = { Text("Passphrase") })
        }
        Text(
            value.ifEmpty { "Choose at least one kind of character." },
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        Text("About ${bits.toInt()} bits of randomness", style = MaterialTheme.typography.bodySmall)
        if (!passphrase) {
            Text("Length: $length")
            Slider(
                value = length.toFloat(),
                onValueChange = { length = it.toInt() },
                valueRange = PasswordGenerator.MIN_LENGTH.toFloat()..64f,
            )
            Toggle("Lowercase a-z", lower) { lower = it }
            Toggle("Uppercase A-Z", upper) { upper = it }
            Toggle("Digits 0-9", digits) { digits = it }
            Toggle("Symbols", symbols) { symbols = it }
            Toggle("Leave out look-alikes (0 O 1 l I)", clear) { clear = it }
        } else {
            Text("Words: $words")
            Slider(
                value = words.toFloat(),
                onValueChange = { words = it.toInt() },
                valueRange = PasswordGenerator.MIN_WORDS.toFloat()..PasswordGenerator.MAX_WORDS.toFloat(),
            )
            Toggle("Capitalize words", capitalize) { capitalize = it }
            Toggle("Add a digit", number) { number = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { counter++ }) { Text("New one") }
            if (onCopy != null) OutlinedButton(onClick = { onCopy(value) }, enabled = valid) { Text("Copy") }
            if (onUse != null) Button(onClick = { onUse(value) }, enabled = valid) { Text("Use it") }
        }
    }
}
