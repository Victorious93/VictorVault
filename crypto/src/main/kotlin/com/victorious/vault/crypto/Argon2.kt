package com.victorious.vault.crypto

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets

/** Argon2id cost parameters, stored in each password slot of a container header. */
data class Argon2Params(val memoryKiB: Int, val iterations: Int, val parallelism: Int) {
    companion object {
        /** Starting point from docs/SECURITY.md: 64 MiB, 3 passes, 1 lane. Calibrated on the device. */
        val DEFAULT = Argon2Params(memoryKiB = 64 * 1024, iterations = 3, parallelism = 1)

        /** OWASP minimum for Argon2id. The app never creates a slot below this. */
        val FLOOR = Argon2Params(memoryKiB = 19 * 1024, iterations = 2, parallelism = 1)
    }
}

/**
 * Which Argon2id parameters a file may carry. Anything outside the range is refused as a format error
 * before any key derivation runs, so a crafted header can neither weaken the KDF below the floor nor
 * make the phone allocate gigabytes.
 */
data class KdfPolicy(
    val minMemoryKiB: Int,
    val maxMemoryKiB: Int,
    val minIterations: Int,
    val maxIterations: Int,
    val maxParallelism: Int,
) {
    fun check(p: Argon2Params) {
        if (p.memoryKiB !in minMemoryKiB..maxMemoryKiB ||
            p.iterations !in minIterations..maxIterations ||
            p.parallelism !in 1..maxParallelism ||
            p.memoryKiB < 8 * p.parallelism
        ) {
            throw FormatException("key derivation settings are outside the allowed range")
        }
    }

    companion object {
        val DEFAULT = KdfPolicy(
            minMemoryKiB = Argon2Params.FLOOR.memoryKiB,
            maxMemoryKiB = 256 * 1024,
            minIterations = Argon2Params.FLOOR.iterations,
            maxIterations = 32,
            maxParallelism = 4,
        )
    }
}

internal object Argon2id {
    const val KEY_BYTES = 32

    /** Derive a 256-bit key. The password's UTF-8 copy is wiped after use. */
    fun derive(password: CharArray, salt: ByteArray, params: Argon2Params): ByteArray {
        val encoded = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(password))
        val pw = ByteArray(encoded.remaining())
        encoded.get(pw)
        wipeBuffer(encoded)
        try {
            val gen = Argon2BytesGenerator()
            gen.init(
                Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                    .withMemoryAsKB(params.memoryKiB)
                    .withIterations(params.iterations)
                    .withParallelism(params.parallelism)
                    .withSalt(salt)
                    .build(),
            )
            val out = ByteArray(KEY_BYTES)
            gen.generateBytes(pw, out)
            return out
        } finally {
            pw.wipe()
        }
    }

    private fun wipeBuffer(b: ByteBuffer) {
        if (b.hasArray()) b.array().fill(0)
    }
}

/** Time one Argon2id derivation, for [Argon2Calibrator] on the device. Uses a throwaway password. */
object Argon2Benchmark {
    fun millis(params: Argon2Params): Long {
        val salt = ByteArray(16)
        val start = System.nanoTime()
        Argon2id.derive("benchmark".toCharArray(), salt, params).wipe()
        return (System.nanoTime() - start) / 1_000_000
    }
}
