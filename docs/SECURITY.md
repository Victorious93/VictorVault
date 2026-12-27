# VictorVault security design

Status: **design only.** Nothing here is implemented or tested yet. This document says what the code
must do; it is not evidence that the code does it.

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
| Argon2id implementation | Decide in Phase 1 by benchmark: Bouncy Castle `Argon2BytesGenerator` (pure Java, already used in the fleet) or libsodium through a maintained Android binding. | Pure Java is simpler to audit and ship; native is faster, which allows stronger parameters. Measure before choosing. |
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

### File handling

- Vault file in app-private storage (`filesDir`). Write to a temporary file, flush, then atomic rename, and
  keep the previous good file until the new one has been read back and verified.
- **A file that fails to decrypt is an error, never an empty vault.** The app must refuse to save over
  it. (Victorious Browser's vault treats a failed decrypt as "no saved passwords", which risks writing an
  empty vault over the old one. VictorVault must not repeat that.)
- Format version in the header; refuse unknown future versions instead of guessing.

### Memory

- Hold secrets in `CharArray` / `ByteArray` and zero them after use where the API allows.
- Honest limit: the JVM, Compose text fields and Android's autofill `AutofillValue` take `String` or
  `CharSequence`, which cannot be reliably wiped. Lock drops all references; it cannot promise the memory
  is cleared.

## Encrypted backup push and pull (Phase 5)

- Uses the same export container as Phase 1: a fresh random file key, wrapped by an Argon2id key from a
  backup password the user sets (it may equal the master password, but the app should suggest a separate
  one). The vault key and master password are never in the file and never sent.
- Upload only the encrypted file over SFTP (host key pinned) or WebDAV over HTTPS (certificate pinned), to
  the owner's VictorCloud or VictorLinux, on the home network or through the owner's VPN.
- Keep several dated versions on the target. Restore verifies the file fully before changing anything.
- Network code lives in one module that only receives encrypted bytes and never sees the vault key.

## Stress tests

All planned for Phase 1 CI, in the `:crypto` module, on the JVM:

1. **Round trip:** create, add entries, save, reopen with the right password; every field equal. Repeat
   with 0, 1, 1,000 and 10,000 entries and with Unicode, emoji and very long values.
2. **Wrong password:** fails with a clear "wrong password" result, never an exception leak, never an empty
   vault.
3. **Tampered file:** flip one bit in each region (magic, version, KDF parameters, salt, slot, nonce,
   ciphertext, tag); every case must fail to open.
4. **Truncated file:** cut the file at every byte offset of a small vault, and at random offsets of a large
   one; every case must fail cleanly.
5. **Header downgrade:** lower the Argon2id parameters in the header; must fail (header is associated data).
6. **Interrupted save:** kill between temp write and rename; the previous vault still opens.
7. **Export/import round trip:** export, wipe, import, compare; plus wrong export password, tampered and
   truncated export files.
8. **Password change:** old password stops working, new one works, entries unchanged, biometric slot still
   works or is cleanly removed.
9. **Fuzz:** random bytes as a vault file never crash the parser and never return success.
10. **Generator:** output length and character sets match the settings; no fixed seed.

Passing these shows the format behaves as designed. It does **not** prove the vault is secure; that is
what the independent review is for.
