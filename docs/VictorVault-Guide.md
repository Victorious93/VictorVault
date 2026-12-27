# VictorVault guide

Living guide for VictorVault. It records decisions, progress and the technical details a new
contributor (person or agent) needs. Update it whenever the plan or the code changes.

## Where things stand

| Date | Phase | State |
|---|---|---|
| 2026-12-27 | Phase 0 | Plan, security design, agent docs and a docs check written. No app code. |

Current phase: **Phase 0 done once PR #1 merges.** Next: Phase 1 (core vault), which starts only on the
owner's word. See [ROADMAP.md](../ROADMAP.md).

## Decisions

| Date | Decision | Reason |
|---|---|---|
| 2026-12-27 | VictorVault is its own app | Android allows one autofill service; a browser-only vault cannot fill other apps. |
| 2026-12-27 | Offline first; no `INTERNET` in Phases 1 to 4 | Smallest attack surface while the vault is new. |
| 2026-12-27 | Argon2id + AES-256-GCM + Keystore biometric slot | See [SECURITY.md](SECURITY.md#crypto-choices). |
| 2026-12-27 | TOTP stays in VictorAuth | One job per app. |
| 2026-12-27 | Encrypted backup push/pull to VictorCloud or VictorLinux as Phase 5 | Owner asked for it if it can be done securely; end-to-end encrypted on the phone, no live sync. |
| 2026-12-27 | Passkeys through Credential Manager in Phase 6 | Needs Android 14+ and a stable vault first. |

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
- [VictorAuth](https://github.com/Victorious93/VictorAuth): TOTP/2FA (Aegis fork, GPL-3.0).
- [VictorCloud](https://github.com/Victorious93/VictorCloud): home cloud, design only; a Phase 5 backup
  target.
- [VictorLinux](https://github.com/Victorious93/VictorLinux): the owner's PC OS; a Phase 5 backup target.

## Open questions for the owner

- License for this repo (none chosen yet).
- Whether the repo stays public. The plan is fine public; vault files and keys must never be committed
  either way.
- Whether to add VictorVault to the `victorious-fleet` index.

---
Victorious Framework
