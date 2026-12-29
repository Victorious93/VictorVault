package com.victorious.vault.crypto

import org.junit.Assert.fail

/** Cheap Argon2id settings so tests that open thousands of files stay fast. Never used by the app. */
val TEST_POLICY = KdfPolicy(minMemoryKiB = 8, maxMemoryKiB = 256 * 1024, minIterations = 1, maxIterations = 32, maxParallelism = 4)
val FAST = Argon2Params(memoryKiB = 64, iterations = 1, parallelism = 1)

fun pw(s: String) = s.toCharArray()

fun entry(i: Int, now: Long = 1_700_000_000_000L + i) = VaultEntry(
    id = "id-$i",
    title = "Site $i",
    username = "user$i@example.test",
    password = "test-only-$i",
    origins = listOf("https://site$i.example.test"),
    apps = listOf(AppLink("com.example.app$i", "")),
    notes = "note $i",
    createdAt = now,
    updatedAt = now,
)

fun assertNotOpened(r: OpenResult, what: String) {
    if (r is OpenResult.Opened) fail("$what: a damaged or wrong input opened as a vault with ${r.entries.size} entries")
}

fun assertNotImported(r: ImportResult, what: String) {
    if (r is ImportResult.Imported) fail("$what: a damaged or wrong input imported ${r.entries.size} entries")
}

fun opened(r: OpenResult): OpenResult.Opened {
    if (r !is OpenResult.Opened) fail("expected the vault to open, got $r")
    return r as OpenResult.Opened
}
