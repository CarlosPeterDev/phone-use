# Forking

Two apps with one applicationId cannot be installed together, and Android only updates an app with an APK signed by the same key. So a fork must:

1. Change `applicationId` and `officialRepo` in `app/build.gradle.kts`.
2. Generate its own key, set the four secrets in its own repository, and replace `signing/official-cert*.{pem,txt}` with its own certificate.

A fork cannot update the official app and the official app will not update a fork. The in-app updater only trusts releases of its own repository and signing certificate.
