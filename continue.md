# Engineering handoff (2026-12-21)

## Repository audit
- `main` held only a README before this work. `legacy-backup` (ef3123b, = tag v1.0.31) holds the earlier agent app and was not touched.
- Same application id and signing key as the earlier app, so 2.x installs over 1.x.

## Layout
- `core/`: HTTP server, OAuth, MCP, task-completion tracking, update rules. No dependencies. Tests: `./gradlew :core:check` (44 checks).
- `app/`: foreground service, tunnel, accessibility tools, Compose UI, updater.
- `ci/`: cloudflared build, emulator end-to-end test (`e2e.py`). Evidence is pushed to the `ci-evidence` branch.

## Tested (CI, Android 14 x86_64 emulator)
OAuth link, MCP initialize/list/call, the same through a real Quick Tunnel, accessibility tools, screenshot consent, approval prompt (deny and allow), completion notification, idle fallback, app's own address check, session start/stop, signed APK/AAB certificate check.

## Not tested
A physical phone or tablet; Gemini or any real AI client; Android 10-13 and 15; spoken and audible output; Do Not Disturb; files tools; updater download/install; upgrade from 1.x; restart after process death; network changes; restricted-settings flow; RTL.

## Differences from docs/SPEC.md
- Screenshots use the accessibility service with a per-session switch, not MediaProjection. Android 11+.
- Installer opens through ACTION_VIEW, not a PackageInstaller session.
- No start at boot, no notification or ADB tools, no named tunnel, no `target_window`, no per-app launch allowlist, no Arabic translation.
- Standalone mode is minimal (Home, notifications, recents).
- Approval is a label heuristic (`Sensitive`), plus every press in system settings and installers. Custom-drawn or unlabelled buttons and swipe actions are not caught.

## Next steps
1. Test the beta on a real phone: link Gemini, run a task, turn the screen off, switch Wi-Fi to mobile.
2. Fix findings, then publish `v2.0.0` (becomes Latest).
