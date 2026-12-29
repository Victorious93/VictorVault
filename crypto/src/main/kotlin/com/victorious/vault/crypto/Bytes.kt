package com.victorious.vault.crypto

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** Thrown when bytes cannot be parsed as a VictorVault container or body. Never means "empty". */
class FormatException(message: String) : Exception(message)

/** Big-endian writer used by the container and body codecs. */
internal class ByteWriter {
    private val out = ByteArrayOutputStream()

    fun u8(v: Int) {
        require(v in 0..0xFF) { "u8 out of range" }
        out.write(v)
    }

    fun u16(v: Int) {
        require(v in 0..0xFFFF) { "u16 out of range" }
        out.write(v ushr 8)
        out.write(v and 0xFF)
    }

    fun u32(v: Long) {
        require(v in 0..0xFFFF_FFFFL) { "u32 out of range" }
        for (shift in intArrayOf(24, 16, 8, 0)) out.write(((v ushr shift) and 0xFF).toInt())
    }

    fun i64(v: Long) {
        for (shift in 56 downTo 0 step 8) out.write(((v ushr shift) and 0xFF).toInt())
    }

    fun bytes(b: ByteArray) = out.write(b)

    fun string(s: String) {
        val b = s.toByteArray(StandardCharsets.UTF_8)
        u32(b.size.toLong())
        bytes(b)
    }

    fun size(): Int = out.size()

    fun toByteArray(): ByteArray = out.toByteArray()
}

/** Big-endian reader that turns every out-of-bounds read into a [FormatException]. */
internal class ByteReader(private val data: ByteArray, private var pos: Int = 0, private val end: Int = data.size) {
    val position: Int get() = pos
    val remaining: Int get() = end - pos

    private fun need(n: Int) {
        if (n < 0 || n > remaining) throw FormatException("file is truncated")
    }

    fun u8(): Int {
        need(1)
        return data[pos++].toInt() and 0xFF
    }

    fun u16(): Int = (u8() shl 8) or u8()

    fun u32(): Long {
        var v = 0L
        repeat(4) { v = (v shl 8) or u8().toLong() }
        return v
    }

    fun i64(): Long {
        var v = 0L
        repeat(8) { v = (v shl 8) or u8().toLong() }
        return v
    }

    fun bytes(n: Int): ByteArray {
        need(n)
        val b = data.copyOfRange(pos, pos + n)
        pos += n
        return b
    }

    fun string(maxBytes: Int = MAX_STRING_BYTES): String {
        val len = u32()
        if (len > maxBytes || len > remaining) throw FormatException("text field is too long or truncated")
        val n = len.toInt()
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val chars: CharBuffer = try {
            decoder.decode(ByteBuffer.wrap(data, pos, n))
        } catch (e: CharacterCodingException) {
            throw FormatException("text field is not valid UTF-8")
        }
        pos += n
        return chars.toString()
    }

    fun expectEnd() {
        if (remaining != 0) throw FormatException("unexpected bytes after the end of the data")
    }

    companion object {
        /** 4 MiB per text field: far above any real password or note, low enough to stop a crafted file. */
        const val MAX_STRING_BYTES = 4 * 1024 * 1024
    }
}

/** Overwrite a secret in place. Best effort: copies made by the JVM or Android cannot be reached. */
fun ByteArray.wipe() = fill(0)

fun CharArray.wipe() = fill('\u0000')
