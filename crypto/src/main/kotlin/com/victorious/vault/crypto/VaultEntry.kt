package com.victorious.vault.crypto

/**
 * An Android app linked to an entry. Stored in Phase 1, used for autofill matching in Phase 2.
 * [signerSha256] is the app's signing certificate digest (hex); empty until Phase 2 records it.
 */
data class AppLink(val packageName: String, val signerSha256: String = "")

/**
 * One login. Values are Strings because Compose text fields and Android autofill take Strings; see
 * docs/SECURITY.md "Memory" for what that means for wiping.
 */
data class VaultEntry(
    val id: String,
    val title: String,
    val username: String,
    val password: String,
    val origins: List<String> = emptyList(),
    val apps: List<AppLink> = emptyList(),
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long,
)

/** Plaintext body codec: version byte, entry count, then each entry. Only ever stored encrypted. */
internal object BodyCodec {
    private const val VERSION = 1
    private const val MAX_LIST = 1000

    fun encode(entries: List<VaultEntry>): ByteArray {
        val w = ByteWriter()
        w.u8(VERSION)
        w.u32(entries.size.toLong())
        for (e in entries) {
            w.string(e.id)
            w.string(e.title)
            w.string(e.username)
            w.string(e.password)
            require(e.origins.size <= MAX_LIST && e.apps.size <= MAX_LIST) { "too many websites or apps on one entry" }
            w.u16(e.origins.size)
            e.origins.forEach(w::string)
            w.u16(e.apps.size)
            e.apps.forEach {
                w.string(it.packageName)
                w.string(it.signerSha256)
            }
            w.string(e.notes)
            w.i64(e.createdAt)
            w.i64(e.updatedAt)
        }
        return w.toByteArray()
    }

    fun decode(bytes: ByteArray): List<VaultEntry> {
        val r = ByteReader(bytes)
        val version = r.u8()
        if (version != VERSION) throw FormatException("unsupported vault body version $version")
        val count = r.u32()
        // Each entry takes at least 7 empty strings (4 bytes each), 2 list counts and 2 timestamps.
        val minEntryBytes = 7 * 4 + 2 * 2 + 2 * 8
        if (count > r.remaining / minEntryBytes) throw FormatException("entry count does not match the data")
        val out = ArrayList<VaultEntry>(count.toInt())
        repeat(count.toInt()) {
            val id = r.string()
            val title = r.string()
            val username = r.string()
            val password = r.string()
            val originCount = r.u16()
            if (originCount > MAX_LIST) throw FormatException("too many websites on one entry")
            val origins = List(originCount) { r.string() }
            val appCount = r.u16()
            if (appCount > MAX_LIST) throw FormatException("too many apps on one entry")
            val apps = List(appCount) { AppLink(r.string(), r.string()) }
            val notes = r.string()
            val created = r.i64()
            val updated = r.i64()
            if (id.isEmpty()) throw FormatException("entry without an id")
            out += VaultEntry(id, title, username, password, origins, apps, notes, created, updated)
        }
        r.expectEnd()
        if (out.map { it.id }.toSet().size != out.size) throw FormatException("duplicate entry ids")
        return out
    }
}
