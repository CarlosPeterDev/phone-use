# Engineering handoff (2026-12-30)

**Open after PR #5 review (2026-12-31):** one Codex finding is not fixed. In the notification shade, a one-time
code in its own node (the word "code" in one node, the digits in a sibling) is not masked by `get_screen` or
`scroll_to`; masking works when both are in one text. A fix needs the whole notification's context in `labelOf`
and `element()`, plus an emulator check. The shared-storage delete check is a text heuristic and will not catch
every way of writing a command.

## 2.7.0 (PR #5, merged; released 2026-12-31)

v2.7.0 is Latest, from main 0d0b24f (release run 52905096387). One emulator check on Android 15 ("the pairing code
dialog opens") failed once and passed on re-run. The push run after the merge failed on a dependency download.
Added: `tap` with `label`, `scroll_to`, `core/Matching.kt` (apps and controls by name), `core/Screen.kt` (`ScreenText`),
id hints for unlabelled controls, `ci/check-alignment.py` (16 KB report in the build log, warns only).
Fixed: tiny swipes bypassed approval; typing into a focused password field on the virtual display; "address" treated
as a search box (submitted without asking); approval cards cut long text; recycled element pressed by an old number;
reading under a point renumbered elements; `open_app` guessed partial names and reported success when not in front;
Linux could delete in storage despite the delete rule; public address shown reachable for ever; a throwing link
attempt stopped reconnection; `wm dismiss-keyguard` allowed in the shell.
Decisions: `LinkKeeper` backoff left at 15 s on purpose (phones switch Wireless debugging off when nothing connects).
The Linux delete check needs `/sdcard` or `/storage` in the command text; variables or a script file get round it.
Local testing: `dl.google.com` and Maven are blocked in the sandbox; core tests run with `kotlin-compiler@2.2.21`
from npm (`kotlinc core/src/main/kotlin core/src/test/kotlin -include-runtime -d t.jar; java -cp t.jar SelfTestKt`).

## 2.6.0 (PR #3 and #4, merged)
Connection kept by `core/LinkKeeper.kt` whenever Wireless debugging is on; see `docs/WIRELESS_ADB.md` for design and the
device checklist. The owner asked to release before reporting a physical-device test. Not confirmed: that an open
connection stops the phones that switch Wireless debugging off by themselves.

## 2.5.0 (branch `feature/2.5`, PR #2)
Added: `shell` action (`ShellActions.kt`, `AdbLink.exec`, ADB shell protocol v2), `core/Jobs.kt`, `core/Shell.kt` (parser and
policy), `core/ReleaseSections.kt`, `core/SafeFiles.kt`, `core/Redact.kt`, `Capabilities.kt`, diagnostics report.
Decisions: the owner asked for free shell commands, replacing "no free shell"; it is off by default, asks even when
"ask before risky actions" is off, refuses `input`/lock/own-permission commands, and jobs are cancelled when an
approval card appears. The string checks are a guard, not a security boundary.
Also added: MCP `notifications/cancelled` stops the call (queued or running); job records survive a restart as
`interrupted`; `op=wait` with `offset`; `picked_folders` (`Places.kt`, SAF); Phone status screen; tablet rail.
Codex review on PR #2: five rounds of findings fixed; check the PR for any raised after the last commit.
Not done from the 2.5 brief: automatic fallback between execution layers (only listing and reading other apps'
folders falls back to ADB), server streaming (the tunnel carries no SSE; clients ask again), multiple ADB devices
(Phone Use pairs only with its own phone), new README screenshots of every screen, any real-device test.
Published: v2.5.0 as Latest on 2026-12-27 from main 49321c2 (release run 52143191540): build, tests, lint,
official certificate check and emulators on Android 10, 14 and 15 passed. APK and AAB checksums verified after
download. `legacy-backup` unchanged (ef3123b). No physical device test.


## State
- 2.4.0 on branch `feature/2.4`, to be published as `2.4.0-beta.1` (prerelease). No stable 2.4.0 without the owner's word.
- `legacy-backup` (ef3123b) holds the earlier app and must never be changed. The Wireless debugging and virtual
  display code in `app/.../adb/` was copied from it.
- README design is the owner's; edit sections, do not rewrite it.

## 2.4 decisions
- One MCP tool, id `phone` (ids cannot contain spaces), title "Phone Use". New actions: `task_context`, `adb`,
  `virtual_display`; `display=virtual` on screen actions (`Routing.kt`).
- Rules are Allow, Ask or Never per kind of action (`Rules.kt`, `Config.kt`).
- `run_sequence`: up to 30 steps, `delay_ms` per step, stops when another app comes to the front.
- "Task finished" is spoken by default, announced on every `report`; idle fallback default is 60 s.
- Screenshot permission is stored, not per session.
- Updates are checked on each return to the foreground; release text is the GitHub release body only.

## Layout
- `core/`: HTTP, OAuth, MCP (`Mcp.kt`), actions, lock waiting (`LockGate.kt`), task tracking. Tests: `./gradlew :core:check`.
- `app/`: service, tunnel, actions (`DeviceTools.kt`, `MoreActions.kt`), notifications, Linux, Compose UI, updater.
- `ci/`: cloudflared build, Linux download, emulator test `e2e.py` (Android 10, 14, 15). Evidence is in `ci-evidence-<api>` branches.

## Tested
See `result.txt` on each evidence branch for what passed on which Android version.
2.4 (commit b735553): 107 core checks, lint and all emulator checks passed on Android 10, 14 and 15, including a real
virtual display on 14 and 15, the update prompt and release text, timed sequences and the finished notification.
Changed for 2.4: `core/` (Mcp, Tools, Tasks, Updates, Markdown, Rules, TaskContext, AdbCommands, tests), `app/`
(adb/, VirtualScreen, Routing, AdbActions, UpdateCheck, Announcer, Config, ui/), `ci/e2e.py`.
beta.2: on the owner's tablet beta.1 failed Test connection (port not announced, stale saved port). Fixed with a
search of 127.0.0.1 and an exit-line read; the emulator test now pairs for real and starts the helper over it.
beta.3: floating virtual-display window (`FloatingScreen`, accessibility overlay, hidden during phone gestures and
screenshots), screen choice (AI / virtual only / phone only, `Routing.kt`), three tabs, grouped settings with search,
Permissions page, themes, Arabic (`Arabic.kt`, English is the key; new UI text needs an entry). Passed on the
emulators (commit 37ce03d); not on a device. Composio as a middle layer for ChatGPT was suggested to the owner, untested.
beta.4: page back stack (`core/BackStack.kt`); Wireless debugging checklist and `wireless`/`composio` guides;
permissions by level; `help` action, unknown or bad requests answered with help; port scan also on the phone's own
IPv4 addresses (pairing and connect); `open_app` presses Home when an assistant holds the front; virtual `get_screen`
waits, then attaches a screenshot when there are no controls. The owner saw Gemini fail on Duolingo on their device:
neither the overlay fix nor the blind-app fallback is confirmed there.
beta.4 published (2026-12-25) after all emulator checks passed on 29/34/35 (commit 24d64dc; the API 35 job needed two
re-runs for unrelated emulator flakes: a dropped emulator, then a scroll with nothing to move). Not on a device.
2.4.0 published as latest (2026-12-25) at the owner's request, then PR #1 merged to main. Adds floating window
sizes, hide and show from the notification, and app switching on the virtual display. All emulator checks passed on
29/34/35 (API 29 needed one re-run after a start-up crash of the test). Still not confirmed on a physical device by us.
Remaining: confirm beta.2 on the owner's device (helper start failed there once, cause unknown); merge PR 1 and publish stable 2.4.0 when the owner says so.

## Not tested
A physical phone; a real Gemini session with the new actions; Claude or ChatGPT accounts; tunnel behaviour on internet loss; fingerprint or face unlock; Android 11-13 and 16; spoken alerts;
updater install; restart after process death.
Added in 2.4 and not tested anywhere but where the evidence says: pairing with Wireless debugging (the emulator test
starts the helper through plain `adb shell` instead), the `adb` action over a real pairing, the virtual display on a
physical phone, and whether the voice alert is audible.

## Differences from docs/SPEC.md
- Approval is a label heuristic plus every press in system settings and installers; it does not cover Linux commands.
- No start at boot, no named tunnel. Arabic covers the screens, not notifications, errors or tool results.

## Releasing
Run the Build workflow with a version. A version with a suffix (`-beta.1`) is a prerelease and does not become Latest.
