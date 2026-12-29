package com.victorious.vault.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

// Stress test 7: export/import round trip, wrong export password, tampered and truncated exports.
class ExportCodecTest {
    private val export = ExportCodec(TEST_POLICY)
    private val vault = VaultCodec(TEST_POLICY)

    @Test
    fun exportWipeImportRoundTrip() {
        val entries = List(250) { entry(it) }
        val dir = Files.createTempDirectory("vv-export").toFile()
        val store = VaultStore(dir)
        val (keyring, file) = vault.create(pw("master"), FAST, entries)
        store.create(file) { vault.openWithPassword(it, pw("master")) is OpenResult.Opened }

        val exported = export.export(opened(vault.openWithPassword(store.readCurrent()!!, pw("master"))).entries, pw("export pw"), FAST)
        keyring.destroy()
        dir.deleteRecursively() // "wipe app data"

        val fresh = VaultStore(Files.createTempDirectory("vv-import").toFile())
        assertTrue(fresh.isEmpty())
        val imported = (export.import(exported, pw("export pw")) as ImportResult.Imported).entries
        val (_, newFile) = vault.create(pw("new master"), FAST, imported)
        fresh.create(newFile) { vault.openWithPassword(it, pw("new master")) is OpenResult.Opened }
        assertEquals(entries, opened(vault.openWithPassword(fresh.readCurrent()!!, pw("new master"))).entries)
    }

    @Test
    fun exportPasswordIsSeparateFromTheMasterPassword() {
        val file = export.export(listOf(entry(1)), pw("export pw"), FAST)
        assertEquals(ImportResult.WrongPassword, export.import(file, pw("master")))
        assertEquals(ImportResult.WrongPassword, export.import(file, pw("")))
    }

    @Test
    fun emptyExportRoundTrips() {
        val file = export.export(emptyList(), pw("pw"), FAST)
        assertEquals(emptyList<VaultEntry>(), (export.import(file, pw("pw")) as ImportResult.Imported).entries)
    }

    @Test
    fun tamperedExportFails() {
        val file = export.export(listOf(entry(1), entry(2)), pw("pw"), FAST)
        for (i in file.indices) {
            val t = file.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertNotImported(export.import(t, pw("pw")), "byte $i")
        }
    }

    @Test
    fun truncatedExportFails() {
        val file = export.export(listOf(entry(1)), pw("pw"), FAST)
        for (len in 0 until file.size) assertNotImported(export.import(file.copyOf(len), pw("pw")), "length $len")
    }
}
