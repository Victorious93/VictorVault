# CLAUDE.md — VictorVault

Victorious Framework fleet app. Read this first, then [ROADMAP.md](ROADMAP.md),
[docs/SECURITY.md](docs/SECURITY.md) and [docs/VictorVault-Guide.md](docs/VictorVault-Guide.md).
Read [NOTES.md](NOTES.md) before starting and add a dated entry when you finish.

## What it is

An offline-first Android password manager (planned id `com.victorious.vault`) that fills logins in any
app and browser through Android's autofill framework.

## Current phase

**Phase 1 (offline core vault) built** in PR #3; it still needs the phone check in
[docs/PHASE1_DEVICE_CHECK.md](docs/PHASE1_DEVICE_CHECK.md). Next is Phase 2 (autofill), on the owner's word.

## Build and test

JDK 17, Android SDK 35. CI (`.github/workflows/android.yml`) runs, in order:

```bash
./gradlew :crypto:test
./gradlew assembleDebug
./gradlew testDebugUnitTest
python3 scripts/check-manifest.py
```

`.github/workflows/docs.yml` runs `python3 scripts/check-docs.py` (required docs exist, relative links
resolve). Run it before you push. `:crypto` is pure JVM, so its tests need no Android SDK.

## Rules for working here

- Keep docs true to the code. Mark every feature planned or built. Never claim a build, test or security
  property that was not actually checked.
- Label claims [Certain], [Likely] or [Guessing].
- No `INTERNET` permission until the owner approves Phase 5. No other permission beyond the allowed list
  in ROADMAP.md. No exported components except the autofill service (and, in Phase 6, the credential
  provider).
- Crypto changes follow [docs/SECURITY.md](docs/SECURITY.md). Do not swap primitives, lower Argon2id
  parameters or change the file format without updating that document and the stress tests.
- A vault that fails to decrypt is an error, never an empty vault. Never save over it.
- Never commit vault files, exports, test passwords that look real, keystores or release keys.
- New permissions go into `scripts/check-manifest.py`'s allowed list only together with a ROADMAP.md change
  that the owner approved.
- Write VictorVault's own code. Code from the owner's Victorious Browser may be ported with a source note.
  Do not copy code from Victor2FA/Aegis (GPL-3.0) or any other app.
- 2FA/TOTP belongs in Victor2FA (formerly VictorAuth), not here.
- Commit author: `Victorious <Victorious93@users.noreply.github.com>`. Brand: "Victorious".
- Open a PR; it merges when CI is green. Do not release, tag or deploy unless the owner asks.

---
Victorious Framework · written 2026-12-27

## Standing documentation rule

Whenever you add a feature, add new code, or merge a PR that changes behavior in this repo, you MUST:

1. Update this repo's README to mirror the change, so a reader knows what the project does now.
2. Record the change for the Fleet Guide handbook (the offline fleet to-do manual maintained by the Fleet Guide bot), so the handbook stays current.

Shared fleet standard: [victorious-fleet CLAUDE.md](https://github.com/Victorious93/victorious-fleet/blob/main/CLAUDE.md) and [fleet-manifest ROADMAP.md](https://github.com/Victorious93/fleet-manifest/blob/main/ROADMAP.md).
