package com.victorious.vault.crypto

import java.security.SecureRandom

sealed interface ImportResult {
    class Imported(val entries: List<VaultEntry>) : ImportResult
    data object WrongPassword : ImportResult
    data class Unreadable(val reason: String) : ImportResult
}

/**
 * Encrypted export ("VVEX"): a fresh random file key wrapped by an Argon2id key from the export password,
 * in the same container format as the vault. The vault key and master password are never in the file.
 */
class ExportCodec(
    private val policy: KdfPolicy = KdfPolicy.DEFAULT,
    private val random: SecureRandom = SecureRandom(),
) {
    private val codec = VaultCodec(policy, random)

    fun export(entries: List<VaultEntry>, exportPassword: CharArray, params: Argon2Params): ByteArray {
        policy.check(params)
        val fileKey = ByteArray(Container.KEY_BYTES).also { random.nextBytes(it) }
        val plain = BodyCodec.encode(entries)
        try {
            val slot = codec.passwordSlot(ContainerKind.EXPORT, fileKey, exportPassword, params)
            val nonce = Aead.nonce(random)
            val header = Container.header(ContainerKind.EXPORT, listOf(slot), nonce, plain.size)
            return header + Aead.seal(fileKey, nonce, plain, header)
        } finally {
            fileKey.wipe()
            plain.wipe()
        }
    }

    fun import(file: ByteArray, exportPassword: CharArray): ImportResult {
        val c = try {
            Container.parse(file, ContainerKind.EXPORT, policy)
        } catch (e: FormatException) {
            return ImportResult.Unreadable(e.message ?: "unreadable")
        }
        val fileKey = codec.unwrapPasswordSlot(ContainerKind.EXPORT, c.passwordSlot, exportPassword)
            ?: return ImportResult.WrongPassword
        try {
            val plain = Aead.open(fileKey, c.bodyNonce, c.body, c.header)
                ?: return ImportResult.Unreadable("the export file is damaged or was changed")
            return try {
                ImportResult.Imported(BodyCodec.decode(plain))
            } catch (e: FormatException) {
                ImportResult.Unreadable(e.message ?: "unreadable")
            } finally {
                plain.wipe()
            }
        } finally {
            fileKey.wipe()
        }
    }
}
