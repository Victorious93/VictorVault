# VictorVault roadmap

Status: **Phase 1 built** (PR #3), not yet checked on a phone. Every other phase below is *planned*, not
built, unless its status line says otherwise. Security design and test plan: [docs/SECURITY.md](docs/SECURITY.md).
Living guide: [docs/VictorVault-Guide.md](docs/VictorVault-Guide.md).

## Goal

An offline-first password manager for Android that fills logins in any app and any browser through
Android's autofill framework, so the Victorious fleet has one vault instead of one per app.

## Scope decisions

| Decision | Why |
|---|---|
| Its own app (`com.victorious.vault`, planned id) | Android lets the user pick only one autofill service at a time. A vault inside the browser could fill only the browser. |
| Fill through `AutofillService` | It is the system API for filling other apps' login forms (API 26+). Accessibility-based filling is fragile and needs a far broader permission. |
| Offline first, no `INTERNET` permission until the backup phase is approved | A vault that cannot reach the network cannot leak over it. |
| Master password plus optional biometric unlock | The password is the root of trust; biometric is a convenience wrapper around the same vault key. |
| Encrypted export/import of its own format | The only backup path. Without it, losing the phone loses the vault. |
| 2FA/TOTP stays in Victor2FA (formerly VictorAuth) | One job per app. Victor2FA already does TOTP. |
| Passkeys later, through Credential Manager | Needs Android 14+ and a stable vault first. |
| Encrypted backup push/pull later (Phase 5); live sync not planned | Backup to the owner's own hardware is end-to-end encrypted on the phone. Live sync adds merge conflicts and a larger threat model, so it gets its own decision. |

## Phases

### Phase 0: plan and repo setup

Status: **built in PR #1** (docs and CI only).

- This roadmap, [docs/SECURITY.md](docs/SECURITY.md), the living guide, CLAUDE.md, AGENTS.md, NOTES.md.
- `.github/workflows/docs.yml`: checks that the required docs exist and that every relative Markdown link
  resolves. It does not build an app, because there is none yet.

### Phase 1: core vault (no autofill)

Status: **built in PR #3; CI green is required to merge.** Crypto and file format tested on the JVM in CI.
Not run on a phone yet: the manual device check in [docs/PHASE1_DEVICE_CHECK.md](docs/PHASE1_DEVICE_CHECK.md)
is the remaining exit criterion.

Scope:

- Gradle project: Kotlin, Jetpack Compose, Material 3, minSdk 26, target/compile 35, JDK 17, version
  catalog in `gradle/libs.versions.toml` (same shape as Victorious Browser).
- Modules:
  - `:crypto`: pure Kotlin/JVM. Key derivation, vault container format, encrypt/decrypt, export container.
    Unit tested on the JVM with no Android dependency.
  - `:app`: Compose UI, Keystore and biometric glue, file storage.
- First run: create master password (strength meter, confirmation, no recovery warning in plain words).
- Unlock with master password. Optional biometric unlock slot (see SECURITY.md).
- Entries: title, username, password, one or more website origins, one or more Android app packages
  (stored now, used in Phase 2), notes, created/updated times.
- List, search, add, edit, delete. Password generator using `SecureRandom` (length, character sets,
  passphrase mode).
- Auto-lock on timeout and on screen off; the vault key is dropped from memory on lock.
- `FLAG_SECURE` on all vault screens. Copy to clipboard marks the clip sensitive (API 33+) and clears it
  after a short timeout.
- Encrypted export and import of VictorVault's own format, with its own export password. This is the
  backup path, so it ships with the vault rather than later.
- Manifest: no `INTERNET`, no other permission except `USE_BIOMETRIC`. Two library-added entries are
  allowed and listed in `scripts/check-manifest.py`: `USE_FINGERPRINT` (androidx.biometric, for Android
  8.0/8.1) and androidx.core's signature-level `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. `android:allowBackup="false"` and data
  extraction rules that exclude the vault (Keystore keys do not move to a new device, so a cloud copy
  would be unusable and only adds exposure).

CI for Phase 1: `assembleDebug`, `testDebugUnitTest` and `:crypto:test`, plus a step that reads the merged
manifest and fails if any permission outside the allowed list appears.

Exit criteria:

- Every stress test in [SECURITY.md](docs/SECURITY.md#stress-tests) exists and passes in CI. **Done.**
- Manual device check on a real phone: create, lock, unlock by password, unlock by biometric, export,
  wipe app data, import, entries match. **Not done yet.**
- README states plainly that the vault has **not** had an independent security review. **Done.**

### Phase 2: autofill service

Status: planned.

- `VictorVaultAutofillService`, bound with `android.permission.BIND_AUTOFILL_SERVICE` (a system binding,
  not a user-granted permission).
- `onFillRequest`: read the `AssistStructure`, find username and password fields by autofill hints first,
  then by input type and ids.
- Matching:
  - Websites: by the `webDomain` the browser reports, normalized with the exact-origin rules reused from
    Victorious Browser (see the guide). No subdomain or scheme widening by default.
  - Apps: by package name **and** the signing certificate SHA-256 recorded when the user links the app,
    so a look-alike app with the same package name from another signer gets no match.
- While locked, datasets are returned with authentication: tapping one opens the unlock screen, then fills.
- `onSaveRequest`: offer to save or update after a login, never silently.
- Inline suggestions in the keyboard on API 30+.
- Settings screen links to the system "Autofill service" picker.
- Device test checklist (`docs/DEVICE_TEST_CHECKLIST.md`): Victorious Browser (WebView), Chrome, Firefox,
  and a few native apps.

### Phase 3: migration and one vault for the fleet

Status: planned.

- CSV import from other managers (Chrome, Firefox, Bitwarden formats) with a plain warning that CSV is
  unencrypted, and a prompt to delete the CSV afterwards.
- Victorious Browser handoff. This needs a change in the browser repo, made there:
  1. The browser exports its saved passwords to a VictorVault import file encrypted with a password the
     user types (no cross-app IPC, no shared keys).
  2. VictorVault imports it.
  3. The browser turns off its own save/fill prompts and relies on system autofill, which WebView supports.
- Duplicate detection on import (same origin and username).

### Phase 4: hardening and review gate

Status: planned. **Real passwords should not go in before this phase is done.**

- Independent security review of the crypto module, file format, autofill matching and lock behaviour.
  The reviewer should be someone other than the AI agents that wrote the code.
- Fix findings, add a test for each.
- Offline vault health: reused, weak and old passwords. No breach lookups (they need network).
- Release signing through CI secrets only; never commit a release key.

### Phase 5: encrypted backup push and pull

Status: planned. The owner asked for this on 2026-12-27, if it can be done securely. Needs the
`INTERNET` permission, which the owner approves when this phase starts. Phases 1 to 4 stay offline.

- Backup only, not live sync. The user presses "Back up now" or "Restore", or sets a schedule.
- The phone encrypts first, using the same export container as Phase 1 (see
  [SECURITY.md](docs/SECURITY.md#encrypted-backup-push-and-pull-phase-5)). The master password, the
  vault key and the backup key never leave the phone. The target stores one opaque file.
- Targets, both on the owner's own hardware and reached on the home network or through the owner's VPN:
  - **VictorCloud** (`Victorious93/VictorCloud`): a design-only home cloud today (Raspberry Pi with a USB
    drive serving SMB and SFTP, optional WebDAV through `rclone serve` on an old phone). Nothing there is
    built yet, so this phase depends on VictorCloud shipping a server first. VictorVault would use its SFTP
    (or WebDAV over HTTPS) share. No change to VictorCloud is part of this plan.
  - **VictorLinux** (`Victorious93/VictorLinux`): the owner's PC, reached over SFTP.
- Transport: SFTP with the server's host key pinned on first use and shown for the user to confirm, or
  WebDAV over HTTPS with certificate pinning. Transport security is a second layer; the file is safe
  even if the transport or the server is compromised, because it is already encrypted.
- Server credentials (SSH key or WebDAV login) are stored inside the vault, not beside it.
- Restore downloads the file, asks for the backup password, checks it decrypts and verifies, shows what
  it holds, then merges or replaces. A failed check changes nothing on the phone.
- Keep several dated versions on the target, so a bad or tampered upload cannot erase the only good copy.
- The `INTERNET` permission would make a network leak possible in principle, so the manifest check in CI
  is updated to allow exactly `INTERNET` and no other new permission, and the network code is isolated
  in one module that only ever receives already-encrypted bytes.

### Phase 6: passkeys

Status: planned. Android 14+ only.

- Credential Manager `CredentialProviderService`: create and use passkeys, stored in the same vault.
- Passwords through Credential Manager too, alongside autofill.
- Older Android versions keep autofill only.

### Phase 7: live sync (optional)

Status: not planned. Needs its own decision before any work.

- Would need multi-device merge, conflict handling and a new threat model.
- Until then, encrypted backup push and pull (Phase 5) or manual export/import moves a vault between devices.

## Out of scope

- TOTP codes (Victor2FA).
- Browser extension, desktop app.
- Root-only features.
