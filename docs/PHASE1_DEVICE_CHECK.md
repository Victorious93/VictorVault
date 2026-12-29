# Phase 1 device check

The last exit criterion for Phase 1 (see [ROADMAP.md](../ROADMAP.md#phase-1-core-vault-no-autofill)).
CI cannot do this: it needs a real phone with a fingerprint set up. Use made-up test logins only, never
real passwords.

Get the APK from the latest green **Android CI** run on `main` (artifact `victorvault-debug-apk`), or
build it with `./gradlew assembleDebug`. Install with `adb install app-debug.apk`.

| # | Step | Expected | Result |
|---|---|---|---|
| 1 | Open the app the first time | Setup screen with the no-recovery and not-reviewed warnings | |
| 2 | Create a master password (10+ characters) | "Setting up your vault…", then an empty list. Note how long it took | |
| 3 | Add three logins, one with a website and an app package | They appear, sorted by title; search finds each | |
| 4 | Copy a password, wait 30 s, paste elsewhere | Paste is empty after 30 s; Android 13+ preview hides the value | |
| 5 | Take a screenshot on any vault screen | Blocked; recent-apps thumbnail is blank | |
| 6 | Lock with the lock icon | Locked screen; wrong password says so; right password opens | |
| 7 | Settings → turn on fingerprint unlock | Fingerprint prompt; switch stays on | |
| 8 | Lock, then unlock with fingerprint | Opens. "Use master password" falls back to the field | |
| 9 | Turn the screen off and on | Vault is locked | |
| 10 | Auto-lock 30 s: leave the app for 40 s | Locked on return | |
| 11 | Leave the app untouched for 5 minutes | Locked | |
| 12 | Settings → Change master password | Old one fails, new one works, fingerprint still works | |
| 13 | Settings → Export (save the file outside the app) | "Exported 3 entries" | |
| 14 | Android settings → clear VictorVault's storage, reopen | Setup screen | |
| 15 | Restore from the export file, set a master password | Same three logins with all fields | |
| 16 | Add a new fingerprint in Android settings, open VictorVault | Fingerprint unlock is turned off with a message; password works | |
| 17 | Settings → About | Shows the Argon2id settings the phone picked | |

Record the phone model, Android version, the Argon2id settings from step 17 and any failure in
[NOTES.md](../NOTES.md).
