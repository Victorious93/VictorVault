# VictorVault guide

Living guide for VictorVault. It records decisions, progress and the technical details a new
contributor (person or agent) needs. Update it whenever the plan or the code changes.

## Where things stand

| Date | Phase | State |
|---|---|---|
| 2026-12-27 | Phase 0 | Plan, security design, agent docs and a docs check written. No app code. |
| 2026-12-29 | Phase 1 | Offline core vault built (PR #3): crypto module with stress tests, Compose app, CI. Not phone-tested. |

Current phase: **Phase 1 built; the phone check in [PHASE1_DEVICE_CHECK.md](PHASE1_DEVICE_CHECK.md) is still
to do.** Next after that: Phase 2 (autofill). See [ROADMAP.md](../ROADMAP.md).

## Code map (Phase 1)

| Path | What it does |
|---|---|
| `crypto/.../Container.kt` | File format v1 (vault `VVLT`, export `VVEX`), parse and header. See [SECURITY.md](SECURITY.md#file-format-version-1-as-built). |
| `crypto/.../VaultCodec.kt` | Create, open (password or vault key), seal, change password, Keystore slot. `OpenResult` is opened, wrong password or unreadable. |
| `crypto/.../ExportCodec.kt` | Encrypted export and import with its own password. |
| `crypto/.../VaultStore.kt` | Verified atomic writes, previous copy, quarantine of unreadable files. |
| `crypto/.../Argon2.kt` | Bouncy Castle Argon2id, KDF policy, benchmark. Calibration is in `PasswordGenerator.kt`. |
| `crypto/.../PasswordGenerator.kt` | Generator, passphrases, strength estimate, Argon2 calibrator. |
| `crypto/.../WordList.kt` | 1,644-word passphrase list written for VictorVault. |
| `app/.../VaultManager.kt` | App state machine: setup, unlock, lock timers, save, export/import, fingerprint slot. |
| `app/.../BiometricKeys.kt` | Keystore key for the fingerprint slot. |
| `app/.../MainActivity.kt` | `FLAG_SECURE`, autofill exclusion, lifecycle hooks for auto-lock. |
| `app/.../ui/` | Compose screens: setup, unlock, unreadable, list, view, edit, generator, settings. |
| `scripts/check-manifest.py` | CI check on the merged manifest's permissions and exported components. |

## Decisions

| Date | Decision | Reason |
|---|---|---|
| 2026-12-27 | VictorVault is its own app | Android allows one autofill service; a browser-only vault cannot fill other apps. |
| 2026-12-27 | Offline first; no `INTERNET` in Phases 1 to 4 | Smallest attack surface while the vault is new. |
| 2026-12-27 | Argon2id + AES-256-GCM + Keystore biometric slot | See [SECURITY.md](SECURITY.md#crypto-choices). |
| 2026-12-27 | TOTP stays in VictorAuth (renamed Victor2FA on 2026-12-30) | One job per app. |
| 2026-12-27 | Encrypted backup push/pull to VictorCloud or VictorLinux as Phase 5 | Owner asked for it if it can be done securely; end-to-end encrypted on the phone, no live sync. |
| 2026-12-27 | Passkeys through Credential Manager in Phase 6 | Needs Android 14+ and a stable vault first. |
| 2026-12-29 | License GPL-3.0; repo stays public; add to the fleet index | Owner left the three choices to Claude ("You decide"). GPL-3.0 matches VictorAuth and keeps copies of a password manager open. |
| 2026-12-29 | Argon2id from Bouncy Castle, calibrated per phone | Pure Java, already in the fleet. libsodium stays the fallback if phones land on the floor. |
| 2026-12-29 | Own binary body format instead of JSON | No serialization plugin; strict, length-checked parsing that the fuzz tests cover. |
| 2026-12-29 | Own 1,644-word passphrase list | The usual published lists could not be fetched from the build machine, and this avoids a license question. About 10.7 bits per word. |
| 2026-12-29 | Lock on screen off via `PowerManager.isInteractive` in `onStop`, no broadcast receiver | Same effect with no receiver to register. |
| 2026-12-29 | Removed androidx.profileinstaller's exported receiver | Keeps the launcher activity the only exported component. |
| 2026-12-29 | UI strings in Kotlin, English only | Phase 1 scope; move to resources before translation. |
| 2026-12-29 | Port of Victorious Browser's origin policy deferred to Phase 2 | Phase 1 stores website lines as typed; matching only starts with autofill. |

## What can be reused from Victorious Browser

Inspected at `Victorious93/victorious-browser` commit `5c831b7`, files under
`app/src/main/java/com/victorious/browser/browser/`.

| Code | Reuse? | Notes |
|---|---|---|
| `PasswordOriginPolicy` in `PasswordVault.kt` | **Yes, port it** | Origin normalization to `scheme://host[:port]`, exact-origin matching, refuses public `http://`, allows private/mesh `http://`. This is the matching rule Phase 2 needs for web domains. |
| `EndpointSecurity.isPrivateHost` (`export/EndpointSecurity.kt`) | **Yes, port it** | Needed by the origin policy. |
| `PasswordVaultTest.kt` origin and matching tests | **Yes, port them** | Normalization, eligibility, subdomain/scheme/port leakage tests. |
| `SavedCredential` model | Partly | Good starting fields; VictorVault adds title, several origins, app packages with signer hash, notes. |
| `PasswordStore` CRUD and `StateFlow` logic, `PasswordVaultStorage` interface | Partly | The storage interface pattern makes the store testable with an in-memory fake. Keep the pattern; replace the storage. |
| Device-lock gate in `PasswordsSheet.kt` (`BiometricPrompt`) | Reference only | VictorVault's biometric unlock must use a `CryptoObject`, not a plain prompt. |
| `KeystorePasswordBlobStore` | **No** | Keystore-only key with no master password and no auth requirement; cannot be exported or restored; a failed decrypt reads as an empty vault. |
| `PasswordFormScripts` (JavaScript form capture and fill) | **No** | WebView-only. VictorVault fills through the Android autofill framework instead. |

Both repos belong to the owner, so porting this code is allowed. Each ported file should name its source
file and commit in a header comment.

## How the browser joins later (Phase 3)

1. A change in the browser repo exports its saved passwords to a VictorVault import file, encrypted with a
   password the user types.
2. VictorVault imports it.
3. The browser stops offering its own save/fill and relies on system autofill. There is then one vault.

No IPC between the apps and no shared keys.

## Related fleet repos

- [Victorious Browser](https://github.com/Victorious93/victorious-browser): current in-browser vault.
- [Victor2FA](https://github.com/Victorious93/VictorAuth) (formerly VictorAuth): TOTP/2FA (Aegis fork, GPL-3.0).
- [VictorCloud](https://github.com/Victorious93/VictorCloud): home cloud, design only; a Phase 5 backup
  target.
- [VictorLinux](https://github.com/Victorious93/VictorLinux): the owner's PC OS; a Phase 5 backup target.

## Open questions for the owner

- Run the Phase 1 phone check ([PHASE1_DEVICE_CHECK.md](PHASE1_DEVICE_CHECK.md)) and record the results.
- Who does the Phase 4 independent security review.

---
Victorious Framework
