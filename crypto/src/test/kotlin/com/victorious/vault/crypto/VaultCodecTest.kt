package com.victorious.vault.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class VaultCodecTest {
    private val codec = VaultCodec(TEST_POLICY)

    // Stress test 1: round trip with 0, 1, 1,000 and 10,000 entries.
    @Test
    fun roundTripAtSeveralSizes() {
        for (n in listOf(0, 1, 1_000, 10_000)) {
            val entries = List(n) { entry(it) }
            val (_, file) = codec.create(pw("correct horse"), FAST, entries)
            val r = opened(codec.openWithPassword(file, pw("correct horse")))
            assertEquals("entries for n=$n", entries, r.entries)
        }
    }

    @Test
    fun roundTripUnicodeEmojiAndLongValues() {
        val long = "x".repeat(1_000_000)
        val e = VaultEntry(
            id = "ünï-🔐",
            title = "Café ☕ 日本語 עברית",
            username = "名前@例え.テスト",
            password = "pässwörd-🦊-\u0000-\uD83D\uDE00",
            origins = listOf("https://xn--caf-dma.example", "http://192.168.1.1:8080"),
            apps = listOf(AppLink("com.example", "ab".repeat(32)), AppLink("org.other", "")),
            notes = long,
            createdAt = Long.MIN_VALUE,
            updatedAt = Long.MAX_VALUE,
        )
        val (_, file) = codec.create(pw("pässwörd 🔑"), FAST, listOf(e, e.copy(id = "2", notes = "")))
        val r = opened(codec.openWithPassword(file, pw("pässwörd 🔑")))
        assertEquals(listOf(e, e.copy(id = "2", notes = "")), r.entries)
    }

    @Test
    fun productionParametersWorkWithTheDefaultPolicy() {
        val real = VaultCodec()
        val (_, file) = real.create(pw("a real-length master password"), Argon2Params.DEFAULT, listOf(entry(1)))
        assertEquals(listOf(entry(1)), opened(real.openWithPassword(file, pw("a real-length master password"))).entries)
        assertEquals(OpenResult.WrongPassword, real.openWithPassword(file, pw("not it")))
    }

    @Test
    fun defaultPolicyRefusesToCreateBelowTheFloor() {
        try {
            VaultCodec().create(pw("x"), FAST)
            fail("created a vault below the Argon2id floor")
        } catch (e: FormatException) {
            // expected
        }
    }

    // Stress test 2: wrong password is a clear result, not an exception and not an empty vault.
    @Test
    fun wrongPasswordIsAClearResult() {
        val (_, emptyFile) = codec.create(pw("right"), FAST)
        val (_, fullFile) = codec.create(pw("right"), FAST, List(5) { entry(it) })
        for (file in listOf(emptyFile, fullFile)) {
            assertEquals(OpenResult.WrongPassword, codec.openWithPassword(file, pw("wrong")))
            assertEquals(OpenResult.WrongPassword, codec.openWithPassword(file, pw("")))
            assertEquals(OpenResult.WrongPassword, codec.openWithPassword(file, pw("Right")))
        }
    }

    // Stress test 3: flip one bit in every byte (covers magic, version, KDF parameters, salt, slot,
    // nonce, wrapped key, body nonce, length, ciphertext and tag). None may open.
    @Test
    fun everySingleBitFlipFailsToOpen() {
        val (_, file) = codec.create(pw("pw"), FAST, listOf(entry(1)))
        for (i in file.indices) {
            for (bit in intArrayOf(0, 7)) {
                val t = file.copyOf()
                t[i] = (t[i].toInt() xor (1 shl bit)).toByte()
                assertNotOpened(codec.openWithPassword(t, pw("pw")), "byte $i bit $bit")
            }
        }
    }

    // Stress test 4: truncation at every byte offset, plus random offsets of a large vault.
    @Test
    fun truncationAtEveryOffsetFails() {
        val (_, small) = codec.create(pw("pw"), FAST, listOf(entry(1), entry(2)))
        for (len in 0 until small.size) {
            assertNotOpened(codec.openWithPassword(small.copyOf(len), pw("pw")), "length $len")
        }
        val (_, large) = codec.create(pw("pw"), FAST, List(2_000) { entry(it) })
        val rnd = java.util.Random()
        repeat(200) {
            val len = rnd.nextInt(large.size)
            assertNotOpened(codec.openWithPassword(large.copyOf(len), pw("pw")), "large length $len")
        }
        assertNotOpened(codec.openWithPassword(large + byteArrayOf(0), pw("pw")), "one extra byte")
    }

    // Stress test 5: lowering the Argon2id cost in the header must fail.
    @Test
    fun headerDowngradeFails() {
        val params = Argon2Params(memoryKiB = 256, iterations = 3, parallelism = 1)
        val (_, file) = codec.create(pw("pw"), params, listOf(entry(1)))
        // Offsets: magic 0..3, version 4..5, slot count 6, slot type 7, memory 8..11, iterations 12..15.
        val lowerIterations = file.copyOf().also { it[15] = 1 }
        assertNotOpened(codec.openWithPassword(lowerIterations, pw("pw")), "iterations 3 -> 1")
        val lowerMemory = file.copyOf().also { it[10] = 0; it[11] = 64 }
        assertNotOpened(codec.openWithPassword(lowerMemory, pw("pw")), "memory 256 -> 64 KiB")

        // With the app's real policy, a header below the floor is refused before any key derivation.
        val real = VaultCodec()
        val (_, realFile) = real.create(pw("pw"), Argon2Params.FLOOR)
        val belowFloor = realFile.copyOf().also { it[15] = 1 }
        val r = real.openWithPassword(belowFloor, pw("pw"))
        assertTrue("below-floor header must be unreadable, got $r", r is OpenResult.Unreadable)
    }

    @Test
    fun hugeKdfMemoryInAHeaderIsRefusedWithoutAllocating() {
        val (_, file) = codec.create(pw("pw"), FAST)
        val huge = file.copyOf().also { for (i in 8..11) it[i] = 0x7F }
        val r = codec.openWithPassword(huge, pw("pw"))
        assertTrue(r is OpenResult.Unreadable)
    }

    @Test
    fun newerFormatVersionIsRefusedNotGuessed() {
        val (_, file) = codec.create(pw("pw"), FAST)
        val newer = file.copyOf().also { it[5] = 2 }
        val r = codec.openWithPassword(newer, pw("pw"))
        assertTrue(r is OpenResult.Unreadable)
        assertTrue((r as OpenResult.Unreadable).reason.contains("newer"))
    }

    // Stress test 8: password change.
    @Test
    fun passwordChangeRewrapsWithoutLosingEntries() {
        val entries = List(3) { entry(it) }
        val (keyring, file) = codec.create(pw("old"), FAST, entries)
        codec.setKeystoreSlot(keyring, ByteArray(60) { 7 })
        val withSlot = codec.seal(keyring, entries)
        val beforeKey = keyring.copyVaultKey()

        codec.changePassword(keyring, pw("new"), FAST)
        val changed = codec.seal(keyring, entries)
        assertEquals(OpenResult.WrongPassword, codec.openWithPassword(changed, pw("old")))
        val r = opened(codec.openWithPassword(changed, pw("new")))
        assertEquals(entries, r.entries)
        assertTrue("fingerprint slot kept", r.keyring.hasKeystoreSlot)
        assertTrue("same vault key, so the fingerprint slot still unwraps it", beforeKey.contentEquals(r.keyring.copyVaultKey()))
        assertTrue(codec.checkPassword(r.keyring, pw("new")))
        assertFalse(codec.checkPassword(r.keyring, pw("old")))
        // The file from before the change still opens with the old password.
        assertEquals(entries, opened(codec.openWithPassword(withSlot, pw("old"))).entries)
        assertEquals(entries, opened(codec.openWithPassword(file, pw("old"))).entries)
    }

    @Test
    fun keystoreSlotAndOpenWithVaultKey() {
        val (keyring, _) = codec.create(pw("pw"), FAST, listOf(entry(1)))
        val blob = ByteArray(60) { it.toByte() }
        codec.setKeystoreSlot(keyring, blob)
        val file = codec.seal(keyring, listOf(entry(1)))

        val info = codec.inspect(file) as Inspection.Readable
        assertTrue(blob.contentEquals(info.keystoreBlob))

        val key = keyring.copyVaultKey()
        assertEquals(listOf(entry(1)), opened(codec.openWithVaultKey(file, key)).entries)
        val wrongKey = key.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertNotOpened(codec.openWithVaultKey(file, wrongKey), "wrong vault key")
        assertNotOpened(codec.openWithVaultKey(file, ByteArray(5)), "short vault key")

        codec.setKeystoreSlot(keyring, null)
        val noSlot = codec.seal(keyring, listOf(entry(1)))
        assertNull((codec.inspect(noSlot) as Inspection.Readable).keystoreBlob)
    }

    @Test
    fun everySaveUsesAFreshNonce() {
        val (keyring, a) = codec.create(pw("pw"), FAST, listOf(entry(1)))
        val b = codec.seal(keyring, listOf(entry(1)))
        assertNotEquals(a.toList(), b.toList())
    }

    @Test
    fun lockedKeyringCannotSeal() {
        val (keyring, _) = codec.create(pw("pw"), FAST)
        keyring.destroy()
        assertTrue(keyring.isDestroyed)
        try {
            codec.seal(keyring, emptyList())
            fail("sealed with a destroyed keyring")
        } catch (e: IllegalStateException) {
            // expected
        }
    }

    @Test
    fun exportFileIsNotAVaultAndViceVersa() {
        val export = ExportCodec(TEST_POLICY).export(listOf(entry(1)), pw("pw"), FAST)
        assertTrue(codec.openWithPassword(export, pw("pw")) is OpenResult.Unreadable)
        val (_, vault) = codec.create(pw("pw"), FAST, listOf(entry(1)))
        assertTrue(ExportCodec(TEST_POLICY).import(vault, pw("pw")) is ImportResult.Unreadable)
    }
}
