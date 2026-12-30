# VictorVault

An offline-first password manager for Android, part of the Victorious Framework fleet. It is planned to
fill passwords in any app and any browser through Android's autofill service, so the fleet has one vault.

## Status

**Phase 1 (offline core vault) is built and passes CI. It has not been run on a phone yet.** [Certain]

- Built: a debug APK, from CI (the `victorvault-debug-apk` artifact on each Android CI run). No release.
- Tested: the `:crypto` module's JVM tests, including every stress test in
  [docs/SECURITY.md](docs/SECURITY.md#stress-tests). The Android screens, Keystore, fingerprint prompt,
  auto-lock and clipboard code compile in CI but have **not** been tested on a device.
- Security review: none. **Do not put real passwords in VictorVault until the independent review in
  Roadmap Phase 4 is done.**
- License: GPL-3.0 ([LICENSE](LICENSE)).

## Build

JDK 17 and the Android SDK (compileSdk 35).

```bash
./gradlew :crypto:test          # crypto and file-format tests, plain JVM
./gradlew assembleDebug         # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
python3 scripts/check-manifest.py   # after assembleDebug: permission and exported-component check
```

## Features

| Feature | Phase | State |
|---|---|---|
| Encrypted vault, master password, biometric unlock, generator, auto-lock | 1 | Built, not device-tested |
| Encrypted export/import (backup) | 1 | Built, not device-tested |
| Autofill in apps and browsers | 2 | Planned |
| CSV import, Victorious Browser migration | 3 | Planned |
| Hardening and independent security review | 4 | Planned |
| End-to-end encrypted backup to VictorCloud or VictorLinux | 5 | Planned |
| Passkeys (Android 14+) | 6 | Planned |
| Live sync | 7 | Not planned yet |

## Documents

- [ROADMAP.md](ROADMAP.md): phases and scope.
- [docs/SECURITY.md](docs/SECURITY.md): threat model, crypto choices, stress tests.
- [docs/VictorVault-Guide.md](docs/VictorVault-Guide.md): living guide and decisions.
- [docs/PHASE1_DEVICE_CHECK.md](docs/PHASE1_DEVICE_CHECK.md): the manual phone check that Phase 1 still needs.
- [CLAUDE.md](CLAUDE.md) and [AGENTS.md](AGENTS.md): rules for coding agents.

## Related

- [Victor2FA](https://github.com/Victorious93/VictorAuth) (formerly VictorAuth) handles 2FA codes. VictorVault does not.
- [Victorious Browser](https://github.com/Victorious93/victorious-browser) will move its saved passwords
  into VictorVault in Phase 3.

---
Victorious Framework

## Permissions

Phase 1 asks for `USE_BIOMETRIC` only. The merged manifest also carries `USE_FINGERPRINT` (added by
androidx.biometric for Android 8.0/8.1) and androidx.core's own signature-level
`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. There is no `INTERNET` permission. CI fails if anything else
appears or if any component other than the launcher activity is exported.

## Security checks

`.github/workflows/security-scan.yml` scans for committed secrets (gitleaks, full git history) and known-vulnerable dependencies (osv-scanner, plus direct Gradle dependencies) on every pull request, on pushes to `main` and weekly. It is report-only: findings show as warnings and in the run summary, with secret values redacted, and never block a merge.
