package com.victorious.vault.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

// Stress test 10: generator output matches its settings; no fixed seed.
class PasswordGeneratorTest {
    private val gen = PasswordGenerator()

    @Test
    fun lengthAndCharacterSetsMatchSettings() {
        for (len in listOf(8, 12, 20, 64, 128)) {
            val p = gen.generate(CharsetOptions(length = len))
            assertEquals(len, p.length)
            assertTrue(p.any { it.isLowerCase() } && p.any { it.isUpperCase() } && p.any { it.isDigit() })
            assertTrue(p.any { it in PasswordGenerator.SYMBOLS })
        }
        repeat(200) {
            val digitsOnly = gen.generate(CharsetOptions(length = 16, lowercase = false, uppercase = false, symbols = false))
            assertTrue(digitsOnly.all { it.isDigit() })
            val noSymbols = gen.generate(CharsetOptions(symbols = false))
            assertTrue(noSymbols.all { it.isLetterOrDigit() })
            val clear = gen.generate(CharsetOptions(length = 40, avoidAmbiguous = true))
            assertTrue(clear.none { it in "0Oo1lI|`'\"" })
        }
    }

    @Test
    fun outputsDoNotRepeat() {
        val seen = HashSet<String>()
        repeat(2_000) { assertTrue("repeated output", seen.add(gen.generate(CharsetOptions(length = 16)))) }
        val phrases = HashSet<String>()
        repeat(500) { assertTrue("repeated passphrase", phrases.add(gen.passphrase(PassphraseOptions(words = 5)))) }
    }

    @Test
    fun everyPoolCharacterCanAppear() {
        val counts = HashMap<Char, Int>()
        repeat(2_000) { gen.generate(CharsetOptions(length = 32)).forEach { c -> counts.merge(c, 1, Int::plus) } }
        val pool = PasswordGenerator.charsets(CharsetOptions()).joinToString("")
        assertEquals(pool.toSet(), counts.keys)
    }

    @Test
    fun passphraseShape() {
        val p = gen.passphrase(PassphraseOptions(words = 7, separator = ".", capitalize = true, includeNumber = true))
        val parts = p.split(".")
        assertEquals(7, parts.size)
        assertTrue(parts.all { it.first().isUpperCase() })
        assertEquals(1, parts.count { it.last().isDigit() })
        assertTrue(WordList.words.size >= 1024)
        assertTrue(WordList.words.all { it.matches(Regex("[a-z]{3,9}")) })
    }

    @Test
    fun invalidSettingsAreRefused() {
        for (o in listOf(
            CharsetOptions(lowercase = false, uppercase = false, digits = false, symbols = false),
            CharsetOptions(length = 7),
            CharsetOptions(length = 129),
        )) {
            try {
                gen.generate(o)
                fail("accepted $o")
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun strengthEstimateOrdersSensibly() {
        val weak = PasswordStrength.estimateBits(pw("aaaaaaaaaaaa"))
        val seq = PasswordStrength.estimateBits(pw("abcdefghijkl"))
        val strong = PasswordStrength.estimateBits(gen.generate(CharsetOptions(length = 20)).toCharArray())
        assertEquals(Strength.WEAK, PasswordStrength.classify(weak))
        assertEquals(Strength.WEAK, PasswordStrength.classify(seq))
        assertEquals(Strength.STRONG, PasswordStrength.classify(strong))
        assertEquals(0.0, PasswordStrength.estimateBits(CharArray(0)), 0.0)
    }

    @Test
    fun calibratorStaysInsideTheFloorAndTargets() {
        // A slow phone: every pass costs 1 s per 64 MiB.
        val slow = Argon2Calibrator.calibrate({ p -> p.iterations * 1000L * p.memoryKiB / (64 * 1024) })
        assertTrue(slow.memoryKiB >= Argon2Params.FLOOR.memoryKiB && slow.iterations >= Argon2Params.FLOOR.iterations)
        // A fast phone: 50 ms per pass, so it should add passes up to about 500 ms.
        val fast = Argon2Calibrator.calibrate({ p -> p.iterations * 50L })
        assertEquals(64 * 1024, fast.memoryKiB)
        assertEquals(10, fast.iterations)
        // A middling phone already in range keeps the default.
        assertEquals(Argon2Params.DEFAULT, Argon2Calibrator.calibrate({ 700L }))
    }
}
