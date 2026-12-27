# CLAUDE.md — VictorVault

Victorious Framework fleet app. Read this first, then [ROADMAP.md](ROADMAP.md),
[docs/SECURITY.md](docs/SECURITY.md) and [docs/VictorVault-Guide.md](docs/VictorVault-Guide.md).
Read [NOTES.md](NOTES.md) before starting and add a dated entry when you finish.

## What it is

An offline-first Android password manager (planned id `com.victorious.vault`) that fills logins in any
app and browser through Android's autofill framework.

## Current phase

**Phase 0 (plan) — no app code yet.** Next is Phase 1, the core vault. Do not start Phase 1 until the
owner says so.

## Build and test

Nothing to build yet. CI (`.github/workflows/docs.yml`) runs `python3 scripts/check-docs.py`, which checks
that the required docs exist and that relative Markdown links resolve. Run it before you push.

From Phase 1 the commands will be `./gradlew assembleDebug`, `./gradlew testDebugUnitTest` and
`./gradlew :crypto:test` (JDK 17). Update this section when they exist.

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
- Write VictorVault's own code. Code from the owner's Victorious Browser may be ported with a source note.
  Do not copy code from VictorAuth/Aegis (GPL-3.0) or any other app.
- 2FA/TOTP belongs in VictorAuth, not here.
- Commit author: `Victorious <Victorious93@users.noreply.github.com>`. Brand: "Victorious".
- Open a PR; it merges when CI is green. Do not release, tag or deploy unless the owner asks.

---
Victorious Framework · written 2026-12-27

## Standing documentation rule

Whenever you add a feature, add new code, or merge a PR that changes behavior in this repo, you MUST:

1. Update this repo's README to mirror the change, so a reader knows what the project does now.
2. Record the change for the Fleet Guide handbook (the offline fleet to-do manual maintained by the Fleet Guide bot), so the handbook stays current.

Shared fleet standard: [victorious-fleet CLAUDE.md](https://github.com/Victorious93/victorious-fleet/blob/main/CLAUDE.md) and [fleet-manifest ROADMAP.md](https://github.com/Victorious93/fleet-manifest/blob/main/ROADMAP.md).
