package com.victorious.vault.crypto

import java.security.SecureRandom

/**
 * The unlocked vault key plus the unlock slots that wrap it. Hold one only while the vault is unlocked
 * and call [destroy] on lock.
 */
class VaultKeyring internal constructor(
    vaultKey: ByteArray,
    internal var passwordSlot: Slot.Password,
    internal var keystoreSlot: Slot.Keystore?,
) {
    private var key: ByteArray? = vaultKey

    internal fun key(): ByteArray = key ?: throw IllegalStateException("vault is locked")

    val isDestroyed: Boolean get() = key == null
    val hasKeystoreSlot: Boolean get() = keystoreSlot != null
    val passwordParams: Argon2Params get() = passwordSlot.params

    /** A copy of the vault key, for the app to wrap with its Keystore key. Wipe it after use. */
    fun copyVaultKey(): ByteArray = key().copyOf()

    fun destroy() {
        key?.wipe()
        key = null
    }
}

sealed interface OpenResult {
    class Opened(val keyring: VaultKeyring, val entries: List<VaultEntry>) : OpenResult

    /** The password (or Keystore key) did not unwrap the vault key. Nothing is known about the body. */
    data object WrongPassword : OpenResult

    /** The file is damaged, changed, or not a vault. This is an error, never an empty vault. */
    data class Unreadable(val reason: String) : OpenResult
}

/** What can be read from a vault file without unlocking it. */
sealed interface Inspection {
    class Readable(val params: Argon2Params, val keystoreBlob: ByteArray?) : Inspection
    data class Unreadable(val reason: String) : Inspection
}

class VaultCodec(
    private val policy: KdfPolicy = KdfPolicy.DEFAULT,
    private val random: SecureRandom = SecureRandom(),
) {
    /** Make a new vault key and its password slot, and seal [entries] (empty for a new vault). */
    fun create(password: CharArray, params: Argon2Params, entries: List<VaultEntry> = emptyList()): Pair<VaultKeyring, ByteArray> {
        policy.check(params)
        val vaultKey = ByteArray(Container.KEY_BYTES).also { random.nextBytes(it) }
        val slot = passwordSlot(ContainerKind.VAULT, vaultKey, password, params)
        val keyring = VaultKeyring(vaultKey, slot, null)
        return keyring to seal(keyring, entries)
    }

    fun inspect(file: ByteArray): Inspection = try {
        val c = Container.parse(file, ContainerKind.VAULT, policy)
        Inspection.Readable(c.passwordSlot.params, c.keystoreSlot?.blob?.copyOf())
    } catch (e: FormatException) {
        Inspection.Unreadable(e.message ?: "unreadable")
    }

    fun openWithPassword(file: ByteArray, password: CharArray): OpenResult {
        val c = try {
            Container.parse(file, ContainerKind.VAULT, policy)
        } catch (e: FormatException) {
            return OpenResult.Unreadable(e.message ?: "unreadable")
        }
        val vaultKey = unwrapPasswordSlot(ContainerKind.VAULT, c.passwordSlot, password) ?: return OpenResult.WrongPassword
        return openBody(c, vaultKey)
    }

    /** For the fingerprint slot: the app unwraps the vault key with Keystore, then opens with it. */
    fun openWithVaultKey(file: ByteArray, vaultKey: ByteArray): OpenResult {
        val c = try {
            Container.parse(file, ContainerKind.VAULT, policy)
        } catch (e: FormatException) {
            return OpenResult.Unreadable(e.message ?: "unreadable")
        }
        if (vaultKey.size != Container.KEY_BYTES) return OpenResult.WrongPassword
        return openBody(c, vaultKey.copyOf())
    }

    /** Encrypt [entries] under the keyring with a fresh body nonce. */
    fun seal(keyring: VaultKeyring, entries: List<VaultEntry>): ByteArray {
        val slots = listOfNotNull<Slot>(keyring.passwordSlot, keyring.keystoreSlot)
        val plain = BodyCodec.encode(entries)
        try {
            val nonce = Aead.nonce(random)
            val header = Container.header(ContainerKind.VAULT, slots, nonce, plain.size)
            val body = Aead.seal(keyring.key(), nonce, plain, header)
            return header + body
        } finally {
            plain.wipe()
        }
    }

    /** Rewrap the vault key under a new password, with a new salt. Entries are not re-encrypted. */
    fun changePassword(keyring: VaultKeyring, newPassword: CharArray, params: Argon2Params) {
        policy.check(params)
        keyring.passwordSlot = passwordSlot(ContainerKind.VAULT, keyring.key(), newPassword, params)
    }

    /** Check that [password] is the keyring's current master password (for re-confirmation prompts). */
    fun checkPassword(keyring: VaultKeyring, password: CharArray): Boolean {
        val key = unwrapPasswordSlot(ContainerKind.VAULT, keyring.passwordSlot, password) ?: return false
        val ok = java.security.MessageDigest.isEqual(key, keyring.key())
        key.wipe()
        return ok
    }

    fun setKeystoreSlot(keyring: VaultKeyring, blob: ByteArray?) {
        if (blob != null) require(blob.size in 1..Container.MAX_KEYSTORE_BLOB) { "bad fingerprint slot size" }
        keyring.keystoreSlot = blob?.let { Slot.Keystore(it.copyOf()) }
    }

    private fun openBody(c: Container, vaultKey: ByteArray): OpenResult {
        val plain = Aead.open(vaultKey, c.bodyNonce, c.body, c.header)
        if (plain == null) {
            vaultKey.wipe()
            return OpenResult.Unreadable("the vault file is damaged or was changed")
        }
        return try {
            val entries = BodyCodec.decode(plain)
            OpenResult.Opened(VaultKeyring(vaultKey, c.passwordSlot, c.keystoreSlot), entries)
        } catch (e: FormatException) {
            vaultKey.wipe()
            OpenResult.Unreadable(e.message ?: "unreadable")
        } finally {
            plain.wipe()
        }
    }

    internal fun passwordSlot(kind: ContainerKind, key: ByteArray, password: CharArray, params: Argon2Params): Slot.Password {
        val salt = ByteArray(Container.SALT_BYTES).also { random.nextBytes(it) }
        val pwKey = Argon2id.derive(password, salt, params)
        try {
            val nonce = Aead.nonce(random)
            val wrapped = Aead.seal(pwKey, nonce, key, Container.passwordWrapAad(kind, params, salt))
            return Slot.Password(params, salt, nonce, wrapped)
        } finally {
            pwKey.wipe()
        }
    }

    internal fun unwrapPasswordSlot(kind: ContainerKind, slot: Slot.Password, password: CharArray): ByteArray? {
        val pwKey = Argon2id.derive(password, slot.salt, slot.params)
        try {
            return Aead.open(pwKey, slot.nonce, slot.wrapped, Container.passwordWrapAad(kind, slot.params, slot.salt))
        } finally {
            pwKey.wipe()
        }
    }
}
