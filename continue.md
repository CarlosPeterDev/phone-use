# Engineering handoff (2026-12-22)

## State
- 2.1.0 (single `phone` tool, full control) passed its tests but was not published on its own; it ships inside 2.2.0.
- `main`: 2.2.0 work (33 more actions, lock/unlock, lock recovery test). See CHANGELOG.
- `legacy-backup` (ef3123b) holds the earlier app and must never be changed.

## Layout
- `core/`: HTTP, OAuth, MCP (`Mcp.kt`), actions, lock waiting (`LockGate.kt`), task tracking. Tests: `./gradlew :core:check`.
- `app/`: service, tunnel, actions (`DeviceTools.kt`, `MoreActions.kt`), notifications, Linux, Compose UI, updater.
- `ci/`: cloudflared build, Linux download, emulator test `e2e.py` (Android 10, 14, 15). Evidence is in `ci-evidence-<api>` branches.

## Tested
See `result.txt` on each evidence branch for what passed on which Android version.

## Not tested
A physical phone; a real Gemini session with the new actions; fingerprint or face unlock; Android 11-13 and 16; spoken alerts;
updater install; restart after process death.

## Differences from docs/SPEC.md
- Approval is a label heuristic plus every press in system settings and installers; it does not cover Linux commands.
- No start at boot, no named tunnel, no Arabic translation.

## Releasing
Run the Build workflow with a version. A version with a suffix (`-beta.1`) is a prerelease and does not become Latest.
