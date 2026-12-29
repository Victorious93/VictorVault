package com.victorious.vault.crypto

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM with a 96-bit random nonce and a 128-bit tag, from the platform provider. */
internal object Aead {
    const val NONCE_BYTES = 12
    const val TAG_BYTES = 16
    private const val TRANSFORM = "AES/GCM/NoPadding"

    fun nonce(random: SecureRandom): ByteArray = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }

    fun seal(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
        c.updateAAD(aad)
        return c.doFinal(plaintext)
    }

    /** Returns null when authentication fails (wrong key, or any changed byte in data or AAD). */
    fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray? {
        if (ciphertext.size < TAG_BYTES) return null
        return try {
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, nonce))
            c.updateAAD(aad)
            c.doFinal(ciphertext)
        } catch (e: GeneralSecurityException) {
            null
        }
    }
}
