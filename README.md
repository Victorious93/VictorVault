# VictorVault

An offline-first password manager for Android, part of the Victorious Framework fleet. It is planned to
fill passwords in any app and any browser through Android's autofill service, so the fleet has one vault.

## Status

**Plan only. No app code exists yet.** [Certain]

- Built: no. Nothing to install.
- CI: a docs check only (required files exist, relative links resolve).
- Security review: none. Do not put real passwords in VictorVault until the independent review in
  Roadmap Phase 4 is done.

## Planned features

| Feature | Phase | State |
|---|---|---|
| Encrypted vault, master password, biometric unlock, generator, auto-lock | 1 | Planned |
| Encrypted export/import (backup) | 1 | Planned |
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
- [CLAUDE.md](CLAUDE.md) and [AGENTS.md](AGENTS.md): rules for coding agents.

## Related

- [VictorAuth](https://github.com/Victorious93/VictorAuth) handles 2FA codes. VictorVault does not.
- [Victorious Browser](https://github.com/Victorious93/victorious-browser) will move its saved passwords
  into VictorVault in Phase 3.

---
Victorious Framework
