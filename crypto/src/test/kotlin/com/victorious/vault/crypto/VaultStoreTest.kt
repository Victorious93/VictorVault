package com.victorious.vault.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class VaultStoreTest {
    private val codec = VaultCodec(TEST_POLICY)
    private fun dir(): File = Files.createTempDirectory("vv-store").toFile()
    private fun verifier(p: String): (ByteArray) -> Boolean = { codec.openWithPassword(it, pw(p)) is OpenResult.Opened }

    // Stress test 6: a save interrupted between the temp write and the rename leaves the old vault.
    @Test
    fun interruptedSaveKeepsThePreviousVault() {
        val d = dir()
        val store = VaultStore(d)
        val (keyring, file) = codec.create(pw("pw"), FAST, listOf(entry(1)))
        store.create(file, verifier("pw"))

        // Simulate a crash after the temp file was written but before the rename.
        File(d, "vault.tmp").writeBytes(codec.seal(keyring, listOf(entry(1), entry(2))).copyOf(40))
        val reopened = VaultStore(d)
        assertEquals(listOf(entry(1)), opened(codec.openWithPassword(reopened.readCurrent()!!, pw("pw"))).entries)

        // The next real save replaces the stale temp file and succeeds.
        reopened.save(codec.seal(keyring, listOf(entry(1), entry(3))), verifier("pw"))
        assertEquals(listOf(entry(1), entry(3)), opened(codec.openWithPassword(reopened.readCurrent()!!, pw("pw"))).entries)
    }

    @Test
    fun saveKeepsThePreviousCopy() {
        val store = VaultStore(dir())
        val (keyring, file) = codec.create(pw("pw"), FAST, listOf(entry(1)))
        store.create(file, verifier("pw"))
        store.save(codec.seal(keyring, listOf(entry(2))), verifier("pw"))
        assertEquals(listOf(entry(2)), opened(codec.openWithPassword(store.readCurrent()!!, pw("pw"))).entries)
        assertEquals(listOf(entry(1)), opened(codec.openWithPassword(store.readPrevious()!!, pw("pw"))).entries)
    }

    @Test
    fun failedVerificationReplacesNothing() {
        val store = VaultStore(dir())
        val (_, file) = codec.create(pw("pw"), FAST, listOf(entry(1)))
        store.create(file, verifier("pw"))
        try {
            store.save(byteArrayOf(1, 2, 3), verifier("pw"))
            fail("saved bytes that do not open")
        } catch (e: IOException) {
            // expected
        }
        assertTrue(file.contentEquals(store.readCurrent()))
        assertFalse(store.hasPrevious())
    }

    @Test
    fun createRefusesWhenAnyVaultFileExists() {
        val d = dir()
        val store = VaultStore(d)
        val (_, file) = codec.create(pw("pw"), FAST)
        store.create(file, verifier("pw"))
        try {
            store.create(file, verifier("pw"))
            fail("created a vault over an existing one")
        } catch (e: IOException) {
            // expected
        }
        // Even an unreadable current file blocks first-run creation: it is never treated as "no vault".
        store.current.writeBytes(byteArrayOf(9, 9, 9))
        assertFalse(store.isEmpty())
        assertTrue(codec.openWithPassword(store.readCurrent()!!, pw("pw")) is OpenResult.Unreadable)
    }

    @Test
    fun quarantineMovesAnUnreadableVaultAsideWithoutDeletingIt() {
        val d = dir()
        val store = VaultStore(d)
        val junk = byteArrayOf(1, 2, 3, 4)
        store.current.writeBytes(junk)
        val moved = store.quarantineCurrent(now = 42)
        assertNotNull(moved)
        assertTrue(junk.contentEquals(moved!!.readBytes()))
        assertFalse(store.hasCurrent())
        val (_, file) = codec.create(pw("pw"), FAST, listOf(entry(1)))
        store.restore(file, verifier("pw"))
        assertTrue(store.hasCurrent())
        assertTrue(moved.isFile)
    }
}
