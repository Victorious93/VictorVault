package com.victorious.vault

import android.content.Context
import android.net.Uri
import com.victorious.vault.crypto.Argon2Benchmark
import com.victorious.vault.crypto.Argon2Calibrator
import com.victorious.vault.crypto.Argon2Params
import com.victorious.vault.crypto.ExportCodec
import com.victorious.vault.crypto.ImportResult
import com.victorious.vault.crypto.Inspection
import com.victorious.vault.crypto.OpenResult
import com.victorious.vault.crypto.VaultCodec
import com.victorious.vault.crypto.VaultEntry
import com.victorious.vault.crypto.VaultKeyring
import com.victorious.vault.crypto.VaultStore
import com.victorious.vault.crypto.wipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.UUID
import javax.crypto.Cipher

sealed interface VaultState {
    data object Loading : VaultState

    /** No vault file and no previous copy: first run. */
    data object NoVault : VaultState

    data class Locked(val hasBiometric: Boolean, val hasPrevious: Boolean) : VaultState

    /** The vault file exists but cannot be read. It is kept; nothing will be saved over it. */
    data class Unreadable(val reason: String, val hasPrevious: Boolean) : VaultState

    data class Unlocked(val entries: List<VaultEntry>, val hasBiometric: Boolean, val params: Argon2Params) : VaultState
}

/**
 * Owns the vault file, the unlocked keyring and the lock timers. All crypto and file work runs on
 * [Dispatchers.Default]; the UI watches [state], [busy] and [message].
 */
class VaultManager(context: Context) {
    private val app = context.applicationContext
    private val store = VaultStore(app.filesDir.resolve("vault"))
    private val codec = VaultCodec()
    private val exports = ExportCodec()
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = Settings(app)
    val clipboard = Clipboard(app, scope)

    private val _state = MutableStateFlow<VaultState>(VaultState.Loading)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    /** Text for a long-running step ("Unlocking…"), or null. */
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    /** One-line result or error for the user, or null. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var keyring: VaultKeyring? = null
    private var entries: List<VaultEntry> = emptyList()

    /** Set when the fingerprint key was invalidated; the slot is removed at the next password unlock. */
    private var dropBiometricSlot = false

    private var backgroundLock: Job? = null
    private var backgroundSince = 0L
    private var lastInteraction = System.currentTimeMillis()

    /** True while our own file picker is open, so leaving for it does not lock the vault. */
    @Volatile
    var pickerOpen = false

    init {
        scope.launch { mutex.withLock { refreshLocked() } }
        scope.launch {
            while (true) {
                delay(5_000)
                if (keyring != null && System.currentTimeMillis() - lastInteraction > Settings.FOREGROUND_IDLE_SECONDS * 1000L) {
                    lock()
                }
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    // ---- Lock timing -------------------------------------------------------------------------

    fun onUserInteraction() {
        lastInteraction = System.currentTimeMillis()
    }

    fun onForeground() {
        backgroundLock?.cancel()
        backgroundLock = null
        lastInteraction = System.currentTimeMillis()
        if (backgroundSince != 0L && keyring != null &&
            System.currentTimeMillis() - backgroundSince >= settings.autoLockSeconds * 1000L
        ) {
            lock()
        }
        backgroundSince = 0L
    }

    fun onBackground(screenOff: Boolean) {
        if (pickerOpen) return
        if (screenOff || settings.autoLockSeconds == 0) {
            lock()
            return
        }
        backgroundSince = System.currentTimeMillis()
        backgroundLock?.cancel()
        backgroundLock = scope.launch {
            delay(settings.autoLockSeconds * 1000L)
            lock()
        }
    }

    /** Drop the vault key and every decrypted entry from this object. */
    fun lock() {
        if (keyring == null) return
        // Waits for any save in progress, so a save never runs with a destroyed key.
        scope.launch { mutex.withLock { lockNow() } }
    }

    // ---- First run and restore ---------------------------------------------------------------

    fun createVault(password: CharArray, initial: List<VaultEntry> = emptyList()) = work("Setting up your vault…") {
        if (!store.isEmpty()) {
            password.wipe()
            fail("A vault already exists on this phone, so a new one was not made.")
            return@work
        }
        val params = calibrate()
        val (kr, bytes) = codec.create(password, params, initial)
        password.wipe()
        try {
            store.create(bytes) { verify(it, kr, initial) }
        } catch (e: IOException) {
            kr.destroy()
            fail("The vault could not be saved: ${e.message}")
            return@work
        }
        open(kr, initial)
        _message.value = if (initial.isEmpty()) "Vault created." else "Vault restored with ${initial.size} entries."
    }

    /** Read an export file for restore. Returns its entries, or null with [message] set. */
    suspend fun readExport(uri: Uri, exportPassword: CharArray): List<VaultEntry>? {
        _busy.value = "Reading the export…"
        try {
            val bytes = try {
                app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            } catch (e: Exception) {
                null
            }
            if (bytes == null) {
                _message.value = "That file could not be opened."
                return null
            }
            return when (val r = exports.import(bytes, exportPassword)) {
                is ImportResult.Imported -> r.entries
                ImportResult.WrongPassword -> {
                    _message.value = "Wrong export password."
                    null
                }
                is ImportResult.Unreadable -> {
                    _message.value = "That export cannot be read: ${r.reason}."
                    null
                }
            }
        } finally {
            exportPassword.wipe()
            _busy.value = null
        }
    }

    /** From the unreadable screen: keep the bad file aside, then make a new vault from an export. */
    fun restoreOverUnreadable(password: CharArray, imported: List<VaultEntry>) = work("Restoring…") {
        val moved = try {
            store.quarantineCurrent()
        } catch (e: IOException) {
            password.wipe()
            fail("The unreadable vault could not be moved aside, so nothing was changed.")
            return@work
        }
        val params = calibrate()
        val (kr, bytes) = codec.create(password, params, imported)
        password.wipe()
        try {
            store.restore(bytes) { verify(it, kr, imported) }
        } catch (e: IOException) {
            kr.destroy()
            fail("The restored vault could not be saved: ${e.message}")
            return@work
        }
        open(kr, imported)
        _message.value = "Restored ${imported.size} entries. The unreadable file was kept as ${moved?.name ?: "-"}."
    }

    // ---- Unlock --------------------------------------------------------------------------------

    fun unlockWithPassword(password: CharArray) = work("Unlocking…") {
        val bytes = store.readCurrent()
        if (bytes == null) {
            password.wipe()
            refreshLocked()
            return@work
        }
        when (val r = codec.openWithPassword(bytes, password)) {
            is OpenResult.Opened -> {
                password.wipe()
                open(r.keyring, r.entries)
                if (dropBiometricSlot || (r.keyring.hasKeystoreSlot && !BiometricKeys.hasKey())) removeBiometricSlotLocked()
            }
            OpenResult.WrongPassword -> {
                password.wipe()
                _message.value = "Wrong master password."
            }
            is OpenResult.Unreadable -> {
                password.wipe()
                _state.value = VaultState.Unreadable(r.reason, store.hasPrevious())
            }
        }
    }

    /** A cipher for the fingerprint prompt, or null (with [message] set) if fingerprint unlock is gone. */
    fun biometricUnlockCipher(): Cipher? {
        val blob = currentKeystoreBlob() ?: return null
        return try {
            BiometricKeys.decryptCipher(blob)
        } catch (e: BiometricKeys.Invalidated) {
            BiometricKeys.deleteKey()
            dropBiometricSlot = true
            _message.value = "Fingerprints on this phone changed, so fingerprint unlock was turned off. Use your master password."
            scope.launch { mutex.withLock { refreshLocked() } }
            null
        } catch (e: Exception) {
            _message.value = "Fingerprint unlock is not available right now. Use your master password."
            null
        }
    }

    fun unlockWithBiometric(cipher: Cipher) = work("Unlocking…") {
        val bytes = store.readCurrent()
        val blob = bytes?.let { (codec.inspect(it) as? Inspection.Readable)?.keystoreBlob }
        if (bytes == null || blob == null) {
            refreshLocked()
            return@work
        }
        val vaultKey = try {
            BiometricKeys.unwrap(cipher, blob)
        } catch (e: Exception) {
            _message.value = "Fingerprint unlock failed. Use your master password."
            return@work
        }
        when (val r = codec.openWithVaultKey(bytes, vaultKey)) {
            is OpenResult.Opened -> open(r.keyring, r.entries)
            OpenResult.WrongPassword -> _message.value = "Fingerprint unlock failed. Use your master password."
            is OpenResult.Unreadable -> _state.value = VaultState.Unreadable(r.reason, store.hasPrevious())
        }
        vaultKey.wipe()
    }

    /**
     * Open the previous copy. If the same password also opens the current file, the current one is used
     * and nothing moves. Otherwise the current file is kept aside and the previous copy becomes current.
     */
    fun openPrevious(password: CharArray) = work("Opening the previous copy…") {
        val prev = store.readPrevious()
        if (prev == null) {
            password.wipe()
            fail("There is no previous copy.")
            return@work
        }
        val current = store.readCurrent()
        if (current != null) {
            val r = codec.openWithPassword(current, password)
            if (r is OpenResult.Opened) {
                password.wipe()
                open(r.keyring, r.entries)
                _message.value = "The current vault opened, so the previous copy was not needed."
                return@work
            }
        }
        when (val r = codec.openWithPassword(prev, password)) {
            is OpenResult.Opened -> {
                password.wipe()
                try {
                    val moved = store.quarantineCurrent()
                    store.restore(prev) { verify(it, r.keyring, r.entries) }
                    open(r.keyring, r.entries)
                    _message.value = "Opened the previous copy." + (moved?.let { " The other file was kept as ${it.name}." } ?: "")
                } catch (e: IOException) {
                    r.keyring.destroy()
                    fail("The previous copy opened but could not be put back: ${e.message}")
                }
            }
            OpenResult.WrongPassword -> {
                password.wipe()
                _message.value = "Wrong master password for the previous copy too."
            }
            is OpenResult.Unreadable -> {
                password.wipe()
                fail("The previous copy cannot be read either: ${r.reason}.")
            }
        }
    }

    // ---- Unlocked operations -------------------------------------------------------------------

    fun upsert(entry: VaultEntry) = work(null) {
        val now = System.currentTimeMillis()
        val existing = entries.indexOfFirst { it.id == entry.id }
        val next = if (existing >= 0) {
            entries.toMutableList().also { it[existing] = entry.copy(createdAt = entries[existing].createdAt, updatedAt = now) }
        } else {
            entries + entry.copy(createdAt = now, updatedAt = now)
        }
        if (saveLocked(next)) _message.value = "Saved."
    }

    fun delete(id: String) = work(null) {
        if (saveLocked(entries.filterNot { it.id == id })) _message.value = "Deleted."
    }

    fun newEntryId(): String = UUID.randomUUID().toString()

    fun changePassword(current: CharArray, next: CharArray) = work("Changing the master password…") {
        val kr = keyring
        if (kr == null) {
            current.wipe(); next.wipe()
            return@work
        }
        if (!codec.checkPassword(kr, current)) {
            current.wipe(); next.wipe()
            _message.value = "The current master password is wrong."
            return@work
        }
        current.wipe()
        codec.changePassword(kr, next, kr.passwordParams)
        next.wipe()
        if (saveLocked(entries)) {
            _message.value = "Master password changed."
        } else {
            // The file still has the old password; drop the in-memory change by locking.
            lockNow()
            _message.value = "The new master password could not be saved. The old one still works."
        }
    }

    /** A cipher for the fingerprint prompt that turns on fingerprint unlock. */
    fun biometricEnrollCipher(): Cipher? = try {
        BiometricKeys.newEncryptCipher()
    } catch (e: Exception) {
        _message.value = "Fingerprint unlock could not be set up on this phone."
        null
    }

    fun enableBiometric(cipher: Cipher) = work(null) {
        val kr = keyring ?: return@work
        val vaultKey = kr.copyVaultKey()
        val blob = try {
            BiometricKeys.wrap(cipher, vaultKey)
        } catch (e: Exception) {
            _message.value = "Fingerprint unlock could not be set up."
            return@work
        } finally {
            vaultKey.wipe()
        }
        codec.setKeystoreSlot(kr, blob)
        if (saveLocked(entries)) {
            _message.value = "Fingerprint unlock is on."
        } else {
            codec.setKeystoreSlot(kr, null)
            BiometricKeys.deleteKey()
        }
    }

    fun disableBiometric() = work(null) {
        if (removeBiometricSlotLocked()) _message.value = "Fingerprint unlock is off."
    }

    /** Export to [uri] after re-checking the master password. */
    fun export(uri: Uri, master: CharArray, exportPassword: CharArray) = work("Exporting…") {
        val kr = keyring
        try {
            if (kr == null) return@work
            if (!codec.checkPassword(kr, master)) {
                _message.value = "The master password is wrong, so nothing was exported."
                return@work
            }
            val bytes = exports.export(entries, exportPassword, kr.passwordParams)
            val check = exports.import(bytes, exportPassword)
            if (check !is ImportResult.Imported || check.entries != entries) {
                fail("The export did not check out, so it was not written.")
                return@work
            }
            try {
                app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw IOException("no output")
                _message.value = "Exported ${entries.size} entries. Keep the export password somewhere safe."
            } catch (e: Exception) {
                fail("The export file could not be written: ${e.message}")
            }
        } finally {
            master.wipe()
            exportPassword.wipe()
        }
    }

    /** Merge an export into the unlocked vault: new ids are added, the newer copy of a known id wins. */
    fun mergeImport(imported: List<VaultEntry>) = work("Importing…") {
        val byId = entries.associateBy { it.id }.toMutableMap()
        var added = 0
        var updated = 0
        for (e in imported) {
            val old = byId[e.id]
            when {
                old == null -> { byId[e.id] = e; added++ }
                e.updatedAt > old.updatedAt -> { byId[e.id] = e; updated++ }
            }
        }
        if (saveLocked(byId.values.toList())) {
            _message.value = "Imported: $added new, $updated updated, ${imported.size - added - updated} already here."
        }
    }

    // ---- Internals -----------------------------------------------------------------------------

    private fun work(busyText: String?, block: suspend () -> Unit) {
        scope.launch {
            mutex.withLock {
                _busy.value = busyText
                try {
                    block()
                } catch (e: Exception) {
                    fail("Something went wrong: ${e.javaClass.simpleName}. Nothing was saved over your vault.")
                } finally {
                    _busy.value = null
                }
            }
        }
    }

    private fun fail(text: String) {
        _message.value = text
    }

    private fun lockNow() {
        keyring?.destroy()
        keyring = null
        entries = emptyList()
        refreshLocked()
    }

    private fun open(kr: VaultKeyring, list: List<VaultEntry>) {
        keyring?.destroy()
        keyring = kr
        entries = list.sortedBy { it.title.lowercase() }
        lastInteraction = System.currentTimeMillis()
        publishUnlocked()
    }

    private fun publishUnlocked() {
        val kr = keyring ?: return
        _state.value = VaultState.Unlocked(entries, kr.hasKeystoreSlot, kr.passwordParams)
    }

    private fun saveLocked(next: List<VaultEntry>): Boolean {
        val kr = keyring ?: return false
        val bytes = codec.seal(kr, next)
        return try {
            store.save(bytes) { verify(it, kr, next) }
            entries = next.sortedBy { it.title.lowercase() }
            publishUnlocked()
            true
        } catch (e: IOException) {
            fail("Not saved: ${e.message}. Your vault on disk is unchanged.")
            false
        }
    }

    private fun removeBiometricSlotLocked(): Boolean {
        val kr = keyring ?: return false
        if (!kr.hasKeystoreSlot) {
            BiometricKeys.deleteKey()
            dropBiometricSlot = false
            return true
        }
        val old = currentKeystoreBlob()
        codec.setKeystoreSlot(kr, null)
        return if (saveLocked(entries)) {
            BiometricKeys.deleteKey()
            dropBiometricSlot = false
            true
        } else {
            codec.setKeystoreSlot(kr, old)
            false
        }
    }

    /** The saved file must open with this keyring's key and hold exactly [expected]. */
    private fun verify(bytes: ByteArray, kr: VaultKeyring, expected: List<VaultEntry>): Boolean {
        val key = kr.copyVaultKey()
        try {
            val r = codec.openWithVaultKey(bytes, key)
            if (r !is OpenResult.Opened) return false
            val ok = r.entries.sortedBy { it.id } == expected.sortedBy { it.id }
            r.keyring.destroy()
            return ok
        } finally {
            key.wipe()
        }
    }

    private fun currentKeystoreBlob(): ByteArray? =
        store.readCurrent()?.let { (codec.inspect(it) as? Inspection.Readable)?.keystoreBlob }

    private fun calibrate(): Argon2Params = try {
        Argon2Calibrator.calibrate({ Argon2Benchmark.millis(it) })
    } catch (e: OutOfMemoryError) {
        Argon2Params.FLOOR
    }

    private fun refreshLocked() {
        if (keyring != null) {
            publishUnlocked()
            return
        }
        if (store.isEmpty()) {
            _state.value = VaultState.NoVault
            return
        }
        val bytes = store.readCurrent()
        if (bytes == null) {
            _state.value = VaultState.Unreadable("the vault file is missing", store.hasPrevious())
            return
        }
        _state.value = when (val i = codec.inspect(bytes)) {
            is Inspection.Readable -> VaultState.Locked(
                hasBiometric = i.keystoreBlob != null && !dropBiometricSlot && BiometricKeys.hasKey(),
                hasPrevious = store.hasPrevious(),
            )
            is Inspection.Unreadable -> VaultState.Unreadable(i.reason, store.hasPrevious())
        }
    }
}
