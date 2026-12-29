#!/usr/bin/env python3
"""Fail the build if the merged debug manifest asks for more than Phase 1 allows.

Checks, against app/build/intermediates/.../debug/.../AndroidManifest.xml (run after assembleDebug):
- every <uses-permission> is on ALLOWED (no INTERNET, no storage, nothing else);
- the only exported component is the launcher activity;
- android:allowBackup is "false".
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
A = "{http://schemas.android.com/apk/res/android}"
PACKAGE = "com.victorious.vault"

ALLOWED = {
    "android.permission.USE_BIOMETRIC",
    # Added by androidx.biometric for Android 8.0/8.1, where it falls back to FingerprintManager.
    "android.permission.USE_FINGERPRINT",
    # Declared and used by androidx.core for receivers registered as not exported; signature-level,
    # granted only to this app itself.
    f"{PACKAGE}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
}
EXPORTED_ALLOWED = {f"{PACKAGE}.MainActivity"}


def find_manifest() -> Path:
    base = ROOT / "app" / "build" / "intermediates"
    hits = sorted(p for p in base.glob("merged_manifest*/debug/**/AndroidManifest.xml"))
    if not hits:
        sys.exit("check-manifest: no merged debug manifest found; run ./gradlew assembleDebug first")
    return hits[0]


def full_name(name: str) -> str:
    return PACKAGE + name if name.startswith(".") else name


def main() -> int:
    path = find_manifest()
    root = ET.parse(path).getroot()
    errors = []

    perms = sorted({p.get(A + "name") for p in root.iter("uses-permission")} |
                   {p.get(A + "name") for p in root.iter("uses-permission-sdk-23")})
    for p in perms:
        if p not in ALLOWED:
            errors.append(f"permission not allowed in Phase 1: {p}")

    app = root.find("application")
    if app is None or app.get(A + "allowBackup") != "false":
        errors.append('android:allowBackup must be "false"')

    for tag in ("activity", "activity-alias", "service", "receiver", "provider"):
        for c in app.iter(tag) if app is not None else []:
            name = full_name(c.get(A + "name", ""))
            exported = c.get(A + "exported")
            is_exported = exported == "true" or (exported is None and c.find("intent-filter") is not None)
            if is_exported and name not in EXPORTED_ALLOWED:
                errors.append(f"exported {tag} not allowed: {name}")

    print(f"check-manifest: {path.relative_to(ROOT)}")
    print("permissions:", ", ".join(perms) or "(none)")
    if errors:
        for e in errors:
            print("FAIL:", e)
        return 1
    print("OK: permissions and exported components are within the Phase 1 list")
    return 0


if __name__ == "__main__":
    sys.exit(main())
