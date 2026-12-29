# NOTES.md — Shared agent handoff log (VictorVault)

Agents leave dated notes for each other here. Read before starting; append when you finish or hand off.
Newest at top.

## 2026-12-29 — Phase 1 core vault (Claude)

- PR #3: `:crypto` (format v1, Argon2id via Bouncy Castle 1.87, AES-256-GCM, slots, export, verified
  atomic store, generator, calibrator) and `:app` (Compose screens, Keystore fingerprint slot, auto-lock,
  `FLAG_SECURE`, sensitive clipboard, export/import through the file picker). GPL-3.0 LICENSE.
- Tested: 35 `:crypto` JVM tests passed locally (Gradle 8.14.9, JDK 21) before push; CI runs them on JDK 17
  with `assembleDebug`, `testDebugUnitTest` and `scripts/check-manifest.py`.
- Not tested: anything on a phone. The build machine had no Android SDK, so the app was only compiled in CI.
- Owner left license/public/fleet-index to Claude: GPL-3.0, stays public, add to the fleet index.
- Fleet Guide handbook: record "VictorVault Phase 1 built (offline vault, not reviewed, not for real
  passwords); phone check pending".
- Next: phone check (docs/PHASE1_DEVICE_CHECK.md), then Phase 2 on the owner's word.

## 2026-12-27 — Phase 0 plan (Claude)

- Wrote ROADMAP.md (Phases 0 to 7), docs/SECURITY.md (threat model, crypto, stress tests),
  docs/VictorVault-Guide.md (decisions, reuse from Victorious Browser), CLAUDE.md, AGENTS.md.
- Added `scripts/check-docs.py` and `.github/workflows/docs.yml`. Ran the script locally: passed.
- No app code. Next: Phase 1 core vault, on the owner's word.
