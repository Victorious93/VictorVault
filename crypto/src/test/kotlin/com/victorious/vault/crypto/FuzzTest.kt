package com.victorious.vault.crypto

import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

// Stress test 9: random and mutated bytes never crash the parser and never open.
class FuzzTest {
    private val codec = VaultCodec(TEST_POLICY)
    private val export = ExportCodec(TEST_POLICY)
    private val seed = SecureRandom().nextLong()
    private val rnd = java.util.Random(seed)

    @Test
    fun randomBytesNeverOpen() {
        repeat(3_000) { i ->
            val b = ByteArray(rnd.nextInt(600)).also(rnd::nextBytes)
            // Half the cases start with a valid magic and version so the fuzz reaches deeper code.
            if (i % 2 == 0 && b.size >= 6) {
                "VVLT".toByteArray().copyInto(b)
                b[4] = 0; b[5] = 1
            }
            assertNotOpened(codec.openWithPassword(b, pw("pw")), "seed $seed case $i")
            assertNotImported(export.import(b, pw("pw")), "seed $seed case $i")
            codec.inspect(b)
        }
    }

    @Test
    fun mutatedValidFilesNeverOpen() {
        val (_, file) = codec.create(pw("pw"), FAST, List(3) { entry(it) })
        repeat(3_000) { i ->
            val t = file.copyOf()
            repeat(1 + rnd.nextInt(4)) { t[rnd.nextInt(t.size)] = rnd.nextInt(256).toByte() }
            if (!t.contentEquals(file)) assertNotOpened(codec.openWithPassword(t, pw("pw")), "seed $seed case $i")
        }
    }

    @Test
    fun bodyDecoderRejectsGarbageCleanly() {
        repeat(5_000) {
            val b = ByteArray(rnd.nextInt(200)).also(rnd::nextBytes)
            if (b.isNotEmpty()) b[0] = 1
            try {
                BodyCodec.decode(b)
            } catch (e: FormatException) {
                // expected for nearly all inputs
            }
        }
        assertTrue(true)
    }
}
