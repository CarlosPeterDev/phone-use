# Signing

One key signs every release; if it is lost, users must uninstall and grant permissions again. It is never committed. `signing/debug.keystore` is public and used only for development builds.

GitHub → Settings → Secrets and variables → Actions: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. The workflow refuses a key whose certificate differs from `signing/official-cert-sha256.txt`.

Publish: run the Build workflow with `version`, or push a tag. `v2.0.0` is marked Latest; `v2.0.0-beta.1` is a prerelease that the in-app updater ignores. Nothing is published unless the emulator test passes.
