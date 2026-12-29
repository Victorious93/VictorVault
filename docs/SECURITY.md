# VictorVault security design

Status: **Phase 1 implemented** (PR #3). The `:crypto` module and its stress tests run in CI on a JVM.
The Android side (Keystore, fingerprint prompt, lock timers, clipboard, screens) compiles in CI but has
not been run on a phone. Passing tests is not a security review; see the note below.

> **Before real passwords go in:** VictorVault needs an independent security review of the finished
> crypto, file format, autofill matching and lock behaviour (Roadmap Phase 4). Until then, treat it as a
> test app and keep real passwords in a manager that has been reviewed.

## Threat model

### Assets

- The master password.
- The vault key and every entry (usernames, passwords, notes, linked sites and apps).
- Export and backup files.

### Attackers and what the design does about them

| Attacker | Example | Planned defence |
|---|---|---|
| Thief with a locked phone | Phone lost or stolen | Vault file is encrypted with a key that exists only after unlock. Keystore keys need the device lock or biometric. |
| Someone holding a copy of the vault or export file | Pulled from a backup, a PC, a backup server | Argon2id makes each password guess slow. AES-256-GCM detects any change to the file. |
| Malicious app on the same phone | App that pretends to be a bank | No exported components except the system-bound autofill service. App matches need package name plus signing certificate. No content provider, no broadcast receiver. |
| Phishing site | `examp1e.com` | Exact-origin matching; no fill on a near-match without the user choosing it. Public `http://` origins refused. |
| Shoulder surfer or screen recorder | Casting, screenshots | `FLAG_SECURE` on vault screens. Passwords hidden by default. |
| Clipboard snooping | Keyboard or app reading the clipboard | Copy marks the clip sensitive (API 33+) and clears it after a short timeout. Autofill avoids the clipboard entirely. |
| Network attacker | Wi-Fi interception | Phases 1 to 4 have no `INTERNET` permission. Phase 5 sends only already-encrypted files. |
| Backup server operator | Compromised VictorCloud or PC | Server only ever sees one opaque encrypted file. Keys never leave the phone. |

### Out of scope

- A phone that is rooted by an attacker, or running malware with root while the vault is unlocked.
  Unlocked secrets are in app memory; root can read app memory.
- A weak master password. The app can warn, not prevent.
- Forgotten master password. There is **no recovery** by design. The app must say so at setup.

## Crypto choices

| Use | Choice | Rationale |
|---|---|---|
| Password key derivation | **Argon2id** | Memory-hard, the current recommendation of RFC 9106 and OWASP for password hashing, resists GPU cracking far better than PBKDF2. |
| Argon2id parameters | Start at 64 MiB memory, 3 iterations, 1 lane; calibrate on the device in Phase 1 so unlock takes roughly 0.5 to 1 s; never go below 19 MiB / 2 iterations (OWASP minimum). Store parameters in the file header. | Phones vary widely. Storing parameters lets them be raised later without breaking old files. |
| Argon2id implementation | **Bouncy Castle `Argon2BytesGenerator`** (`bcprov-jdk18on` 1.87, same version as Victorious Browser), Argon2 version 0x13. | Chosen for Phase 1 without a device benchmark: pure Java, no native code, already in the fleet. On-device calibration (`Argon2Calibrator`) keeps unlock near 0.5 to 1 s, never below 19 MiB / 2 passes and never above 64 MiB / 10 passes. If a phone ends up at the floor, libsodium is the fallback to measure in Phase 4. |
| Encryption | **AES-256-GCM**, 96-bit random nonce, 128-bit tag | Authenticated: any change to the ciphertext or header fails decryption. Hardware-accelerated on most phones. Supported by the platform, so no extra library. |
| Associated data | The whole file header (magic, format version, KDF parameters, salt, slot metadata) | Tampering with the header, for example lowering KDF cost, makes decryption fail. |
| Salt | 16 random bytes per password slot, new on each password change | Standard; stops precomputed tables. |
| Randomness | `SecureRandom` only | Platform CSPRNG. |
| Biometric unlock | Android Keystore AES-256-GCM key with `setUserAuthenticationRequired(true)`, `setInvalidatedByBiometricEnrollment(true)`, used through `BiometricPrompt` with a `CryptoObject`, `BIOMETRIC_STRONG` only, StrongBox when the device has it | The key cannot be used without a fresh strong biometric, cannot leave secure hardware, and dies when a new fingerprint is added. |

### Key hierarchy

```text
master password --Argon2id(salt, params)--> password key --AES-GCM wraps--> vault key
Keystore biometric key ----------------------AES-GCM wraps--> vault key   (optional slot)
vault key --AES-GCM--> vault body (entries as JSON or CBOR)
```

- The **vault key** is 256 random bits made once. It encrypts the body.
- Each unlock method is a **slot** that wraps the same vault key. Changing the master password rewraps the
  vault key; it does not re-encrypt every entry. Removing biometric deletes its slot and its Keystore key.
- The idea of wrapping one vault key in several slots is a common design (Aegis, which VictorAuth is
  forked from, documents a similar one). VictorVault writes its own code and file format. No code is
  copied from Aegis (GPL-3.0).
- Every save writes a new nonce. At one save per edit, the GCM random-nonce limit (2^32 encryptions per
  key) is far out of reach; the vault key can still be rotated on password change.

### File format (version 1, as built)

Defined in `crypto/src/main/kotlin/com/victorious/vault/crypto/Container.kt`. Vault files start with
`VVLT`, exports with `VVEX`; both use one layout:

```text
magic(4) version(u16=1) slotCount(u8, 1..4)
  password slot: type=1, memoryKiB(u32), iterations(u32), parallelism(u8), salt(16), nonce(12), wrappedKey(48)
  keystore slot: type=2, length(u16, 1..512), opaque blob = Keystore IV(12) || GCM(vault key)
bodyNonce(12) bodyLength(u32) body = AES-256-GCM(key, bodyNonce, plaintext, AAD = all bytes above)
```

- A vault has exactly one password slot and at most one Keystore slot; an export has exactly one
  password slot and a fresh random file key.
- The password slot's wrap uses AAD = `"VV-SLOT-PW" || magic || version || KDF parameters || salt`.
- Parsing refuses KDF parameters outside the policy (19 MiB to 256 MiB, 2 to 32 passes, 1 to 4 lanes)
  before any derivation runs, unknown slot types, newer versions, and any trailing byte.
- The plaintext body is a versioned, length-prefixed binary list of entries (strict UTF-8, 4 MiB cap per
  field, duplicate ids refused).
- Results are three-way: opened, wrong password (the slot did not unwrap), or unreadable (anything
  else). There is no code path that turns an unreadable file into an empty list.

### File handling

- Vault file in app-private storage (`filesDir/vault/vault.vvault`). Each save writes `vault.tmp`, syncs
  it, reads it back, opens it with the vault key and compares the entries, then copies the current file
  to `vault.prev.vvault` and atomically renames the temp file over the current one (`VaultStore`).
- First-run setup only appears when neither the current nor the previous file exists. An unreadable file
  is only ever moved aside (`vault.unreadable-<time>.vvault`), never deleted, and only when the user
  restores from the previous copy or from an export.
- **A file that fails to decrypt is an error, never an empty vault.** The app must refuse to save over
  it. (Victorious Browser's vault treats a failed decrypt as "no saved passwords", which risks writing an
  empty vault over the old one. VictorVault must not repeat that.)
- Format version in the header; refuse unknown future versions instead of guessing.

### Memory

- Hold secrets in `CharArray` / `ByteArray` and zero them after use where the API allows.
- Honest limit: the JVM, Compose text fields and Android's autofill `AutofillValue` take `String` or
  `CharSequence`, which cannot be reliably wiped. Lock drops all references; it cannot promise the memory
  is cleared.

### Unlock, lock and screens (as built, not device-tested)

- Fingerprint slot: Keystore AES-256-GCM key `victorvault_biometric_v1`, `setUserAuthenticationRequired`,
  `setInvalidatedByBiometricEnrollment`, `AUTH_BIOMETRIC_STRONG` with timeout 0 on Android 11+, StrongBox
  when available. `BiometricPrompt` with a `CryptoObject` and `BIOMETRIC_STRONG` only. If the key is
  invalidated, the slot is removed at the next password unlock.
- Lock drops the keyring (vault key wiped) and every decrypted entry held by the app on: screen off, the
  chosen time in the background (default 1 minute, or immediately), and 5 minutes untouched in the
  foreground. Leaving for the app's own file picker does not lock.
- `FLAG_SECURE` on the only activity. The activity's views are excluded from other autofill services.
- Copy sets `android.content.extra.IS_SENSITIVE` and clears the clipboard after 30 seconds, unless
  something else was copied since and the app can still read the clipboard.
- Export re-asks the master password, checks that the new export decrypts to the same entries, then
  writes it through the system file picker (no storage permission).
- Master password minimum: 10 characters, with a strength estimate shown. The estimate cannot detect
  common phrases or reuse.

## Encrypted backup push and pull (Phase 5)

- Uses the same export container as Phase 1: a fresh random file key, wrapped by an Argon2id key from a
  backup password the user sets (it may equal the master password, but the app should suggest a separate
  one). The vault key and master password are never in the file and never sent.
- Upload only the encrypted file over SFTP (host key pinned) or WebDAV over HTTPS (certificate pinned), to
  the owner's VictorCloud or VictorLinux, on the home network or through the owner's VPN.
- Keep several dated versions on the target. Restore verifies the file fully before changing anything.
- Network code lives in one module that only receives encrypted bytes and never sees the vault key.

## Stress tests

All in the `:crypto` module, run on the JVM in CI (`./gradlew :crypto:test`). Test names in brackets.

1. **Round trip:** create, add entries, save, reopen with the right password; every field equal. Repeat
   with 0, 1, 1,000 and 10,000 entries and with Unicode, emoji and very long values.
   [`roundTripAtSeveralSizes`, `roundTripUnicodeEmojiAndLongValues`, `productionParametersWorkWithTheDefaultPolicy`]
2. **Wrong password:** fails with a clear "wrong password" result, never an exception leak, never an empty
   vault. [`wrongPasswordIsAClearResult`]
3. **Tampered file:** flip one bit in each region (magic, version, KDF parameters, salt, slot, nonce,
   ciphertext, tag); every case must fail to open. The test flips two bits in every byte of a vault.
   [`everySingleBitFlipFailsToOpen`]
4. **Truncated file:** cut the file at every byte offset of a small vault, and at random offsets of a large
   one; every case must fail cleanly. [`truncationAtEveryOffsetFails`]
5. **Header downgrade:** lower the Argon2id parameters in the header; must fail (header is associated data).
   [`headerDowngradeFails`, `hugeKdfMemoryInAHeaderIsRefusedWithoutAllocating`]
6. **Interrupted save:** kill between temp write and rename; the previous vault still opens.
   [`interruptedSaveKeepsThePreviousVault`, `failedVerificationReplacesNothing`, `createRefusesWhenAnyVaultFileExists`]
7. **Export/import round trip:** export, wipe, import, compare; plus wrong export password, tampered and
   truncated export files. [`ExportCodecTest`]
8. **Password change:** old password stops working, new one works, entries unchanged, biometric slot still
   works or is cleanly removed. [`passwordChangeRewrapsWithoutLosingEntries`]
9. **Fuzz:** random bytes as a vault file never crash the parser and never return success. [`FuzzTest`,
   new random seed each run, printed on failure]
10. **Generator:** output length and character sets match the settings; no fixed seed.
    [`PasswordGeneratorTest`]

Passing these shows the format behaves as designed. It does **not** prove the vault is secure; that is
what the independent review is for.
