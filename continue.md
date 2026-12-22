# Engineering handoff (2026-12-22)

## State
- 2.3.0: approvals with Always allow, guides for Claude, ChatGPT and Gemini, when a new connector is needed, tutorials.
- `legacy-backup` (ef3123b) holds the earlier app and must never be changed.
- README design is the owner's; edit sections, do not rewrite it.

## Layout
- `core/`: HTTP, OAuth, MCP (`Mcp.kt`), actions, lock waiting (`LockGate.kt`), task tracking. Tests: `./gradlew :core:check`.
- `app/`: service, tunnel, actions (`DeviceTools.kt`, `MoreActions.kt`), notifications, Linux, Compose UI, updater.
- `ci/`: cloudflared build, Linux download, emulator test `e2e.py` (Android 10, 14, 15). Evidence is in `ci-evidence-<api>` branches.

## Tested
See `result.txt` on each evidence branch for what passed on which Android version.

## Not tested
A physical phone; a real Gemini session with the new actions; Claude or ChatGPT accounts; tunnel behaviour on internet loss; fingerprint or face unlock; Android 11-13 and 16; spoken alerts;
updater install; restart after process death.

## Differences from docs/SPEC.md
- Approval is a label heuristic plus every press in system settings and installers; it does not cover Linux commands.
- No start at boot, no named tunnel, no Arabic translation.

## Releasing
Run the Build workflow with a version. A version with a suffix (`-beta.1`) is a prerelease and does not become Latest.
