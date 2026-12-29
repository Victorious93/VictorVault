package com.victorious.vault.crypto

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Vault file storage in one private directory.
 *
 * - `vault.vvault`: the current vault.
 * - `vault.prev.vvault`: the vault as it was before the last save.
 * - `vault.tmp`: a save in progress. Ignored on read; a crash mid-save leaves the current file intact.
 *
 * Every write goes to the temp file, is synced, read back and checked by the caller's [verify] before
 * an atomic rename replaces the current file. This class never deletes or empties a vault file that it
 * cannot read: unreadable files are only ever moved aside with [quarantineCurrent].
 */
class VaultStore(private val dir: File) {
    val current = File(dir, "vault.vvault")
    val previous = File(dir, "vault.prev.vvault")
    private val temp = File(dir, "vault.tmp")
    private val tempPrevious = File(dir, "vault.prev.tmp")

    fun hasCurrent(): Boolean = current.isFile
    fun hasPrevious(): Boolean = previous.isFile

    /** True when no vault exists at all, so first-run setup may create one. */
    fun isEmpty(): Boolean = !current.exists() && !previous.exists()

    fun readCurrent(): ByteArray? = current.takeIf { it.isFile }?.readBytes()
    fun readPrevious(): ByteArray? = previous.takeIf { it.isFile }?.readBytes()

    /** Write the very first vault. Refuses if any vault file already exists. */
    @Throws(IOException::class)
    fun create(bytes: ByteArray, verify: (ByteArray) -> Boolean) {
        if (!isEmpty()) throw IOException("a vault already exists; refusing to create a new one over it")
        writeVerified(bytes, verify, keepPrevious = false)
    }

    /** Save over the current vault, which the caller has opened, keeping it as the previous copy. */
    @Throws(IOException::class)
    fun save(bytes: ByteArray, verify: (ByteArray) -> Boolean) {
        if (!hasCurrent()) throw IOException("no current vault to save over")
        writeVerified(bytes, verify, keepPrevious = true)
    }

    /**
     * Move an unreadable current vault aside (never delete it) so a restore can write a new one.
     * Returns the file it was moved to, or null when there was no current vault.
     */
    @Throws(IOException::class)
    fun quarantineCurrent(now: Long = System.currentTimeMillis()): File? {
        if (!current.exists()) return null
        val target = File(dir, "vault.unreadable-$now.vvault")
        Files.move(current.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        return target
    }

    /** Write a vault where none is current (after [quarantineCurrent], or from the previous copy). */
    @Throws(IOException::class)
    fun restore(bytes: ByteArray, verify: (ByteArray) -> Boolean) {
        if (hasCurrent()) throw IOException("a current vault exists; move it aside first")
        writeVerified(bytes, verify, keepPrevious = false)
    }

    private fun writeVerified(bytes: ByteArray, verify: (ByteArray) -> Boolean, keepPrevious: Boolean) {
        dir.mkdirs()
        writeSynced(temp, bytes)
        val readBack = temp.readBytes()
        if (!readBack.contentEquals(bytes) || !verify(readBack)) {
            temp.delete()
            throw IOException("the new vault file did not read back correctly; nothing was replaced")
        }
        if (keepPrevious && current.isFile) {
            writeSynced(tempPrevious, current.readBytes())
            Files.move(tempPrevious.toPath(), previous.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
        Files.move(temp.toPath(), current.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun writeSynced(file: File, bytes: ByteArray) {
        FileOutputStream(file).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
    }
}
