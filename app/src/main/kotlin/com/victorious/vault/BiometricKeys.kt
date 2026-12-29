package com.victorious.vault

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The Android Keystore key behind the optional fingerprint slot (docs/SECURITY.md, "Biometric unlock").
 * AES-256-GCM, usable only after a fresh strong biometric, invalidated when fingerprints change,
 * StrongBox-backed where the phone has it. The slot blob is `iv (12) || GCM(vault key)`.
 */
object BiometricKeys {
    private const val ALIAS = "victorvault_biometric_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12

    /** The key exists but fingerprints changed, so it can never be used again. */
    class Invalidated : Exception("fingerprints changed")

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    fun hasKey(): Boolean = keyStore().containsAlias(ALIAS)

    fun deleteKey() {
        val ks = keyStore()
        if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS)
    }

    /** A new key and a cipher ready to wrap the vault key once the prompt succeeds. */
    fun newEncryptCipher(): Cipher {
        deleteKey()
        val key = generate(strongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        return Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    /** After the prompt: wrap [vaultKey] into the slot blob. */
    fun wrap(cipher: Cipher, vaultKey: ByteArray): ByteArray {
        val iv = cipher.iv
        check(iv.size == IV_BYTES) { "unexpected IV size" }
        return iv + cipher.doFinal(vaultKey)
    }

    /** A cipher to unwrap [blob] once the prompt succeeds. Throws [Invalidated] if fingerprints changed. */
    @Throws(Invalidated::class)
    fun decryptCipher(blob: ByteArray): Cipher {
        val key = keyStore().getKey(ALIAS, null) as? SecretKey ?: throw Invalidated()
        try {
            return Cipher.getInstance(TRANSFORM).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, 0, IV_BYTES))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            throw Invalidated()
        }
    }

    fun unwrap(cipher: Cipher, blob: ByteArray): ByteArray = cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)

    private fun generate(strongBox: Boolean): SecretKey {
        val builder = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Every use needs a fresh strong biometric; device credential alone is not accepted.
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }
        if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) builder.setIsStrongBoxBacked(true)
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        return try {
            gen.init(builder.build())
            gen.generateKey()
        } catch (e: StrongBoxUnavailableException) {
            if (!strongBox) throw e
            generate(strongBox = false)
        }
    }
}
