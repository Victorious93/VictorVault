package com.victorious.vault.crypto

import java.nio.charset.StandardCharsets

/**
 * Binary container shared by the vault file and the export file (format version 1).
 *
 * ```
 * magic        4 bytes   "VVLT" (vault) or "VVEX" (export)
 * version      u16       1
 * slotCount    u8        1..4
 * slots        slotCount times:
 *   type u8 = 1 (password): memoryKiB u32, iterations u32, parallelism u8,
 *                           salt 16, nonce 12, wrapped vault key 48 (32 + GCM tag)
 *   type u8 = 2 (keystore): length u16 (1..512), opaque blob made by the app's Keystore key
 * bodyNonce    12 bytes
 * bodyLength   u32       must equal the bytes that follow
 * body         AES-256-GCM(vault key, bodyNonce, body plaintext, AAD = every byte above)
 * ```
 *
 * Every header byte is associated data for the body, so changing any of them (for example lowering the
 * Argon2id cost) makes the body fail to decrypt. Each password slot's wrap also binds its own KDF
 * parameters and salt. Nothing after the body is allowed.
 */
internal enum class ContainerKind(val magic: ByteArray) {
    VAULT("VVLT".toByteArray(StandardCharsets.US_ASCII)),
    EXPORT("VVEX".toByteArray(StandardCharsets.US_ASCII)),
}

internal sealed interface Slot {
    class Password(
        val params: Argon2Params,
        val salt: ByteArray,
        val nonce: ByteArray,
        val wrapped: ByteArray,
    ) : Slot

    class Keystore(val blob: ByteArray) : Slot
}

internal class Container(
    val kind: ContainerKind,
    val slots: List<Slot>,
    val bodyNonce: ByteArray,
    val body: ByteArray,
    val header: ByteArray,
) {
    val passwordSlot: Slot.Password get() = slots.filterIsInstance<Slot.Password>().single()
    val keystoreSlot: Slot.Keystore? get() = slots.filterIsInstance<Slot.Keystore>().singleOrNull()

    companion object {
        const val VERSION = 1
        const val SALT_BYTES = 16
        const val KEY_BYTES = 32
        const val WRAPPED_BYTES = KEY_BYTES + Aead.TAG_BYTES
        const val MAX_SLOTS = 4
        const val MAX_KEYSTORE_BLOB = 512
        private const val TYPE_PASSWORD = 1
        private const val TYPE_KEYSTORE = 2
        private val WRAP_LABEL = "VV-SLOT-PW".toByteArray(StandardCharsets.US_ASCII)

        /** AAD for wrapping the vault key under a password slot. */
        fun passwordWrapAad(kind: ContainerKind, params: Argon2Params, salt: ByteArray): ByteArray {
            val w = ByteWriter()
            w.bytes(WRAP_LABEL)
            w.bytes(kind.magic)
            w.u16(VERSION)
            w.u32(params.memoryKiB.toLong())
            w.u32(params.iterations.toLong())
            w.u8(params.parallelism)
            w.bytes(salt)
            return w.toByteArray()
        }

        /** Header bytes for a body of [bodyPlaintextSize]; also the body's AAD. */
        fun header(kind: ContainerKind, slots: List<Slot>, bodyNonce: ByteArray, bodyPlaintextSize: Int): ByteArray {
            val w = ByteWriter()
            w.bytes(kind.magic)
            w.u16(VERSION)
            w.u8(slots.size)
            for (s in slots) {
                when (s) {
                    is Slot.Password -> {
                        w.u8(TYPE_PASSWORD)
                        w.u32(s.params.memoryKiB.toLong())
                        w.u32(s.params.iterations.toLong())
                        w.u8(s.params.parallelism)
                        w.bytes(s.salt)
                        w.bytes(s.nonce)
                        w.bytes(s.wrapped)
                    }
                    is Slot.Keystore -> {
                        w.u8(TYPE_KEYSTORE)
                        w.u16(s.blob.size)
                        w.bytes(s.blob)
                    }
                }
            }
            w.bytes(bodyNonce)
            w.u32(bodyPlaintextSize.toLong() + Aead.TAG_BYTES)
            return w.toByteArray()
        }

        fun parse(bytes: ByteArray, kind: ContainerKind, policy: KdfPolicy): Container {
            val r = ByteReader(bytes)
            val magic = r.bytes(4)
            if (!magic.contentEquals(kind.magic)) {
                throw FormatException(
                    if (kind == ContainerKind.VAULT) "this is not a VictorVault vault file"
                    else "this is not a VictorVault export file",
                )
            }
            val version = r.u16()
            if (version > VERSION) throw FormatException("the file was made by a newer version of VictorVault")
            if (version != VERSION) throw FormatException("unknown file format version $version")
            val count = r.u8()
            if (count !in 1..MAX_SLOTS) throw FormatException("bad unlock slot count")
            val slots = ArrayList<Slot>(count)
            repeat(count) {
                when (r.u8()) {
                    TYPE_PASSWORD -> {
                        val mem = r.u32()
                        val iter = r.u32()
                        val par = r.u8()
                        if (mem > Int.MAX_VALUE || iter > Int.MAX_VALUE) {
                            throw FormatException("key derivation settings are outside the allowed range")
                        }
                        val params = Argon2Params(mem.toInt(), iter.toInt(), par)
                        policy.check(params)
                        slots += Slot.Password(params, r.bytes(SALT_BYTES), r.bytes(Aead.NONCE_BYTES), r.bytes(WRAPPED_BYTES))
                    }
                    TYPE_KEYSTORE -> {
                        val len = r.u16()
                        if (len !in 1..MAX_KEYSTORE_BLOB) throw FormatException("bad fingerprint slot")
                        slots += Slot.Keystore(r.bytes(len))
                    }
                    else -> throw FormatException("unknown unlock slot type")
                }
            }
            val passwordSlots = slots.count { it is Slot.Password }
            val keystoreSlots = slots.count { it is Slot.Keystore }
            when (kind) {
                ContainerKind.VAULT -> if (passwordSlots != 1 || keystoreSlots > 1) {
                    throw FormatException("bad unlock slots")
                }
                ContainerKind.EXPORT -> if (passwordSlots != 1 || keystoreSlots != 0) {
                    throw FormatException("bad export slots")
                }
            }
            val bodyNonce = r.bytes(Aead.NONCE_BYTES)
            val bodyLen = r.u32()
            if (bodyLen < Aead.TAG_BYTES || bodyLen != r.remaining.toLong()) {
                throw FormatException("file is truncated or has extra data")
            }
            val headerEnd = r.position
            val body = r.bytes(bodyLen.toInt())
            r.expectEnd()
            return Container(kind, slots, bodyNonce, body, bytes.copyOfRange(0, headerEnd))
        }
    }
}
