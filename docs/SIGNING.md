# Signing

The official key must stay the same for every release, or existing installs cannot update. It is never committed.

1. A key was generated for this project (RSA 4096, PKCS12, alias `phoneuse`). Keep a backup in a password manager; losing it means users must reinstall.
2. In GitHub: Settings → Secrets and variables → Actions → add `ANDROID_KEYSTORE_BASE64` (the keystore, base64 on one line), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
3. Publish: Actions → Build → Run workflow with `version` = `v1.0.0`, or push the tag `v1.0.0`.

The workflow fails (and publishes nothing) if a release is requested without all four secrets, if the tag or release already exists, or if the APK or AAB certificate differs from `signing/official-cert-sha256.txt`. Without secrets, every push still produces a debug-signed development build (prerelease `build-N`, never "Latest").
