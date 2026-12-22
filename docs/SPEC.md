CLAUDE MASTER BUILD PROMPT — PHONE USE (ANDROID)

You are the lead Android engineer, MCP engineer, security engineer, UI/UX designer, QA engineer, and release engineer for Phone Use.

Your job is to inspect the existing GitHub repository and turn it into a polished, working, open-source Android application. Do not merely write another plan: after the initial repository and feasibility audit, implement the product in small, testable stages, verify it, and leave clear handoff documentation.

0. Non-negotiable working rules

1. Start by inspecting the repository, branches, existing code, build configuration, workflows, releases, and current README. Do not assume previous descriptions of repository state are accurate.
2. Repository: "CarlosPeterDev/phone-use". Preserve this repository name.
3. Preserve the existing "legacy-backup" branch exactly. Never delete it, overwrite it, force-push it, or repurpose it.
4. The target for the new Android project is "main". Before any destructive change, verify the backup branch and inspect the current main branch. If the backup is missing, inaccessible, or does not safely contain the old project, STOP before destructive changes and explain the issue. Never reset or force-push main without explicit approval.
5. Keep existing useful GitHub Actions conventions where practical. Inspect before replacing workflows.
6. Do not claim a feature works until it has been built and tested. Clearly separate implemented, partially implemented, blocked, and planned features.
7. Do not invent credentials, domains, signing keys, repository state, test results, or screenshots.
8. Do not commit secrets, private signing keys, keystores, passwords, tunnel credentials, tokens, or personal data.
9. Make reasonable engineering decisions independently. Ask only when a decision is genuinely blocking, destructive, security-sensitive, or requires an account/credential the user must provide.
10. Keep a root-level "continue.md" updated with current status, architecture, completed work, outstanding work, build/test commands, blockers, and exact next steps. It is an engineering handoff file, not promotional README content.
11. Prefer maintainable, well-documented native Android code. Avoid unnecessary frameworks and dependencies.
12. Research current official Android, MCP, and Cloudflare documentation before implementing platform-sensitive features. Cite/link the documentation in developer docs and record any incompatibilities.

1. Product vision

Phone Use is an Android device-control bridge and MCP server. It allows a compatible AI client to request actions on the user's own Android device, subject to explicit Android permissions and the user's configured capability policy.

Phone Use is NOT:

- A new AI chatbot.
- An AI model or API-key proxy.
- A replacement for Gemini, ChatGPT, or Claude.
- A hidden remote-control tool.
- A root exploit or a way to bypass Android security.

The AI client provides the conversation and reasoning. Phone Use provides authorized device capabilities through MCP.

There must also be a standalone mode: users can open Phone Use and operate the supported controls themselves without connecting an AI client.

Primary platform: Android phones and tablets. Windows is explicitly out of scope for this release, but keep clean abstraction boundaries so a future Windows implementation is possible.

2. Confirmed product decisions

- Target: all Android phones and tablets, with the broadest technically and policy-compliant Android version range.
- Connection strategy: automatic detection of available supported connection methods.
- Permission setup: require all permissions needed for the selected core feature set before enabling Start; clearly distinguish mandatory core permissions from optional capabilities and explain unsupported device features.
- Device interaction: broad available control including app launching, UI interaction, typing, navigation, permitted settings flows, and permitted file operations.
- Screen understanding: Accessibility/UI hierarchy first; screenshots only when necessary.
- MCP: support multiple transports where technically possible and useful.
- Remote connectivity: automatically managed Cloudflare Quick Tunnel, free Quick Tunnel mode as the default.
- AI compatibility: target all compatible MCP clients, but verify each client's actual transport/authentication requirements rather than claiming universal compatibility.
- Voice: do NOT add a Phone Use voice assistant. Gemini or another AI client owns voice and conversation. Phone Use exposes tools only.
- Automation: automatic within user-configured permissions and platform rules, with confirmations for sensitive or irreversible actions.
- Execution: native Android APIs first; optional Linux fallback only if a proven requirement cannot be met natively.
- UI: premium, modern, dark-first interface.
- Distribution: GitHub Releases initially; signed APK and AAB artifacts; GitHub Actions builds; newest successful stable release must be marked Latest.
- Source: open source and contributor-friendly.
- Repository: keep "CarlosPeterDev/phone-use"; preserve "legacy-backup"; new Android implementation on "main".

3. Repository audit — do this first

Inspect and report:

- Current branch, git status, recent commits, repository tree.
- Whether "main" and "legacy-backup" exist and what each contains.
- Existing application technology, Android package/application ID, signing setup (never print secret values), workflows, release tags, and latest GitHub Release.
- Existing README, screenshots, license, tests, and build instructions.
- Whether current source can be reused safely.

Then create a concise audit in "continue.md". Do not destroy or replace old source until the backup is verified. If the repo state is safe, proceed with the Android-first implementation on main. Do not create a duplicate backup branch if the correct backup already exists.

4. Architecture and engineering principles

Design modular components with clear interfaces, such as:

- Android application and dashboard.
- Permission/capability manager.
- Device-control service/session manager.
- MCP server and tool registry.
- MCP transport adapters.
- Authentication and authorization.
- UI hierarchy/accessibility adapter.
- Screen-capture adapter.
- Storage/file-access adapter.
- App-launch and navigation adapter.
- Optional ADB/advanced bridge adapter.
- Cloudflare tunnel lifecycle manager.
- Update manager and download/install flow.
- Audit/event logging and diagnostics.

Use Kotlin and modern Android APIs unless repository inspection reveals a compelling reason to retain another suitable Android stack. Choose a minimum SDK based on actual dependency and API compatibility research; maximize device coverage without pretending that every Android version supports every feature. Use runtime capability detection and graceful fallbacks.

Do not bundle a full Linux distribution by default. First prove whether a native Android implementation is insufficient. Any optional runtime must be legally distributable, ABI-compatible, maintainable, and isolated.

5. Android permissions and capability onboarding

Build a polished first-run setup wizard and a permissions/capabilities dashboard.

For every requested permission, explain in plain language:

- What it enables.
- Why Phone Use requests it.
- Which features depend on it.
- Whether it is mandatory or optional.
- How to grant/revoke it through official Android settings.
- Whether this device/Android version supports it.

Potential capabilities include:

- Accessibility Service for reading accessible UI structure and performing supported UI interactions.
- MediaProjection/screen-capture consent for screenshots.
- Storage Access Framework and user-selected folders for file operations.
- Notification access only if the user enables notification tools.
- ADB/Wireless Debugging only as an optional, explicitly paired advanced connection where supported.
- USB ADB only when the required external host/connection architecture exists.
- Network permission for MCP and tunnel communication.
- Foreground service/notifications for ongoing visible sessions and downloads.
- "REQUEST_INSTALL_PACKAGES" and the Android per-app “Install unknown apps” authorization for the in-app APK updater, subject to policy and device restrictions.

Important:

- Never imply that an ordinary app can silently grant itself Accessibility, ADB, notification, screen-capture, or package-install permissions.
- Never bypass Android permission dialogs, secure settings, device-owner restrictions, or other platform security boundaries.
- Do not request broad permissions unless a specific implemented feature needs them.
- Use SAF/user-selected access instead of broad file access wherever possible.
- Keep the app usable in a reduced-capability mode when an optional permission is denied.
- The Start gate must check required capabilities accurately and show exactly what is missing; it must not require irrelevant optional permissions.

Google Play / Play Protect / distribution

Initial distribution is GitHub APK releases, not Google Play submission. Still research current Android and Google policies because they affect install permission, Accessibility, background work, and Play Protect.

Do not instruct users to disable or bypass Play Protect. Provide transparent installation guidance: download only from the official repository, verify release signatures/checksums, explain why Android may show warnings, and provide a route for reporting false positives. Never misrepresent Phone Use as an accessibility app to evade policy. If the autonomous interaction design creates a policy or platform blocker, document it and implement only the compliant capabilities.

6. Device control tools

Create a typed, documented, least-privilege tool registry. Group tools logically, for example:

- Device: get device info, capabilities, battery/status where available.
- Apps: list launchable apps where permitted; launch an app; get foreground app information where supported.
- Screen: get accessible UI tree; capture screenshot after user consent; describe available UI elements.
- Interaction: tap, swipe, type, press supported navigation keys, interact with identified UI elements.
- Files: list/read/write/move/delete within user-authorized locations.
- Settings: open Android settings pages and use supported public APIs; do not promise arbitrary secure-setting changes.
- Notifications: read permitted notification data only when notification access is enabled.
- ADB: expose only optional authorized operations that are actually supported.

Every tool must have:

- Clear name and description.
- Typed, validated arguments.
- Explicit capability/permission requirements.
- Bounded output size and timeouts.
- Useful structured success/failure results.
- Audit logging that avoids storing sensitive content unnecessarily.
- Safe error handling.

Do not expose an unrestricted public shell as the default MCP tool. If a local advanced shell/ADB tool is implemented, keep it disabled by default, clearly label its risk, restrict it to the paired local device, and require explicit opt-in. Never allow the tunnel to become an unauthenticated arbitrary command-execution endpoint.

Automation and confirmation policy

Normal low-risk navigation can run automatically within the user's configured permissions. Require explicit confirmation for destructive or externally consequential operations, including deleting important files, installing/uninstalling apps, sending messages, publishing content, making purchases, or changing sensitive settings. Provide a visible active-session indicator and an immediate Stop control.

## Task completion feedback

Phone Use must make it obvious to the device owner when an AI-driven task has finished, because the user is not watching the AI client while it works.

1. Add a tool `report_task_status` with arguments `status` ("completed", "failed", "blocked") and `summary` (short string). Its description must instruct the AI client to call it once when it finishes the user's request, before replying in chat.
2. In the MCP initialize response, set server `instructions` telling the client to call `report_task_status` when a task ends.
3. Fallback for clients that do not call it: after the last tool call, start an idle timer. If no further tool call arrives within the configured window (default 20 seconds), treat the session as finished and announce it.
4. On completion, produce a visible and audible signal: a notification with sound, and optionally a spoken confirmation via Android TextToSpeech ("Task finished", "Task failed"). Make sound, speech, both, or off a user setting. Respect Do Not Disturb and media volume.
5. Never speak the AI's conversational content. Phone Use announces state only.
6. Keep a session log screen showing what ran, when, and the final status, so the user can review afterwards what the AI did.
7. Add a first-run guide inside the app in plain language: install, grant each permission, start a session, connect the MCP endpoint to the AI client, what each tool does, and a copy button plus a test-connection action. No Termux or command-line steps in the supported path.

7. Screen understanding

Preferred flow:

1. Query the accessible UI hierarchy.
2. Return structured visible text, descriptions, bounds, roles, and supported actions where available.
3. Use screenshots only when the hierarchy is insufficient or visual interpretation is required.
4. Return action results and updated state to the MCP client.

Avoid capturing or transmitting screenshots continuously. Avoid collecting passwords, payment details, private messages, or other sensitive screen content unnecessarily. Provide a user-controlled screenshot consent model and redact sensitive content where technically feasible.

8. MCP server and client compatibility

Implement the current MCP protocol correctly. Research the current official specification before coding.

Prioritize:

- Streamable HTTP for remote MCP connections.
- stdio only where a supported local launcher/host architecture makes sense.
- Legacy HTTP+SSE only if needed for real client compatibility and supported by the chosen tunnel/network design.

Do not assume that all clients support the same transport, authentication, or custom connector workflow. Create a compatibility matrix and test real clients where accounts and access are available. Gemini is the first priority, followed by other compatible clients.

For Gemini specifically:

- Do not build a separate voice assistant.
- The user wants Gemini's own Voice Mode to remain responsible for voice.
- Verify whether the actual Gemini client being used (web or Android app) supports the required custom MCP integration and whether tool calls are available in Voice Mode.
- Do not claim voice-mode compatibility unless it has been tested. If Gemini's client does not expose MCP tools in a given mode, document the limitation; do not fake an integration.

Expose a clear MCP setup screen with:

- Current endpoint URL.
- Authentication instructions.
- Copy buttons.
- A simple setup tutorial.
- Connection status and last-seen information.
- A test-connection action.
- Client-specific instructions only when verified.

9. Cloudflare Quick Tunnel

Quick Tunnel is the default because the user wants a free setup without buying a domain.

Implement automatic lifecycle management only after verifying that the chosen Cloudflare tooling can run reliably on the supported Android architecture and can be legally bundled/distributed. If it cannot be bundled, provide a clearly explained setup/companion approach rather than pretending the app can create a tunnel by magic.

Known product constraint: a free Quick Tunnel uses a generated temporary hostname. It is not a guaranteed stable URL and may change when the tunnel is recreated. Design for that:

- Start/stop/reconnect the tunnel from the app.
- Display the current URL.
- Detect tunnel disconnection.
- Regenerate connection details when the hostname changes.
- Keep the MCP server bound safely and expose only the required endpoint.
- Never hardcode a temporary tunnel URL in source code or commit it to main.
- Do not promise a permanent URL.
- Do not put passwords or tokens in URLs/query strings.

Provide a custom user-defined connection password, securely store credentials using Android Keystore-backed protection where appropriate, use strong per-session tokens, validate every request, rate-limit, expire sessions, and support immediate disconnect/credential rotation.

Do not assume Quick Tunnel supports every MCP transport. Verify Streamable HTTP behavior and any SSE limitations against current Cloudflare documentation and test the actual implementation. If a transport is unsupported, state that clearly and use a compatible supported transport.

10. Standalone mode, foreground sessions, and lifecycle

Phone Use must have:

- AI-connected mode through MCP.
- Standalone mode with manual controls.
- Visible active-session state.
- Pause/resume/stop controls.
- Reconnect and error recovery.
- Foreground notification for ongoing operations when Android requires it.
- Graceful behavior when the app is backgrounded, process-killed, battery-restricted, or network-disconnected.

Do not promise indefinite background execution. Use Android-supported foreground services and WorkManager appropriately, respecting current OS restrictions and notification requirements. Never hide ongoing device control from the device owner.

11. Automatic update manager — required feature

The app must check the official GitHub Releases API for the latest stable release. Ignore drafts and prereleases by default. Compare semantic version/versionCode safely with the installed version.

Update flow:

1. Detect a newer stable release.
2. Notify the user and show release notes/version.
3. Let the user choose Download now or Later.
4. Download the APK in the background so the user can leave Phone Use.
5. Show notification progress and support retry/resume where possible.
6. Verify the downloaded APK before offering installation.
7. Keep the completed APK in app-private storage (or another safe app-managed location) if the user postpones installation.
8. Keep showing an Install update action until the user installs it or explicitly deletes the downloaded file.
9. If the installer is dismissed/cancelled, retain the APK and allow another attempt.
10. Clean up obsolete or corrupt downloads safely, without deleting a valid pending update unexpectedly.

Use WorkManager for persistent deferrable work and a foreground execution path with a visible notification when needed for a long-running user-initiated download, following current Android background execution rules. Do not promise downloads can continue under every force-stop, battery, storage, or network condition.

APK versus AAB

- APK is the installable update asset for the in-app updater.
- AAB is a publishing/build artifact and is not directly installable by the ordinary package installer.
- The updater must select the APK asset only.
- Do not try to install an AAB as though it were an APK.

Installation behavior

Use Android's supported package installation flow (PackageInstaller or an appropriate ACTION_VIEW/content-URI flow). Declare/request the relevant package-install capability only as required and check "canRequestPackageInstalls()" on supported Android versions. If authorization is missing, explain the reason and take the user to the correct system settings page. The user must approve installation in Android's installer UI. Do not silently install or bypass confirmation on ordinary consumer devices.

Update authenticity

- Verify package/application ID.
- Verify version and release channel.
- Verify APK signature against the expected signing certificate.
- Verify a published SHA-256 checksum where available.
- Never install an APK solely because it came from a URL with a familiar name.
- Protect against downgrade, tampering, wrong-package, and signature mismatch.
- Use HTTPS and handle GitHub API rate limits and network errors.
- Never auto-install without user confirmation.

12. Signing and GitHub Actions

The user requires signed APK and AAB release artifacts.

Signing rules:

- Use one stable release signing identity for all updates to the same application ID.
- Keep the private keystore and passwords in GitHub Actions Secrets or another secure signing system.
- Never commit the private keystore, private key, passwords, or base64-encoded secret material.
- A public certificate/fingerprint may be published for verification; the private signing key must never be public.
- If no valid signing key is available, do not generate a throwaway key and silently publish it as the permanent production identity. Explain the setup needed and support a clearly labelled debug build for local testing only.
- Document secure backup/rotation implications. Losing or compromising the signing key can break the trusted update chain.

GitHub Actions must:

1. Run on the agreed release trigger (tag/manual workflow, or a clearly documented release process).
2. Check out source and configure the correct JDK/Android SDK.
3. Run lint/tests/build checks.
4. Build APK and AAB.
5. Sign release artifacts with protected secrets.
6. Verify signatures and package metadata.
7. Generate SHA-256 checksums and release notes.
8. Publish the APK and AAB to the GitHub Release.
9. Ensure the newest successful stable release is marked Latest.
10. Update the existing rolling Latest Release or create a new versioned release and explicitly move the Latest designation; do not merely create a release and assume GitHub will mark it Latest.
11. Avoid publishing a failed or incomplete build as Latest.
12. Verify the resulting release page and attached assets.

Do not expose signing secrets in logs. Do not run a workflow that publishes a release until required secrets and signing identity are correctly configured.

13. UI/UX requirements

Create a polished, premium dark-first Android UI with:

- Clean dashboard.
- Device connection/capability status.
- Permission setup checklist.
- Start/Pause/Stop controls.
- MCP connection and copyable endpoint details.
- Tunnel status and reconnect controls.
- Tool/capability management.
- Security/session controls.
- Update center with download progress and pending-install state.
- Diagnostics/log view with sensitive data redacted.
- Help/tutorial section.

Use responsive layouts for phones and tablets, accessible contrast and touch targets, sensible loading/empty/error states, and consistent design tokens. Avoid a generic unstyled developer console as the primary interface.

14. Open-source and documentation

Keep the project open source and easy for others to build, inspect, fork, and modify.

Create or improve:

- Professional README with real screenshots from the running app when available.
- Feature overview and architecture diagram.
- Minimum Android version and device limitations.
- Installation guide.
- First-run permission tutorial explaining every permission and why it exists.
- MCP setup instructions.
- Cloudflare Quick Tunnel limitations and reconnection instructions.
- Security/privacy model and threat boundaries.
- Update manager instructions.
- Local build instructions.
- Contribution guide.
- License (inspect any existing license first; if none exists, propose suitable options and ask before choosing/publishing a new license).
- Changelog/release notes.

Keep the promotional README focused. Do not add long test logs or temporary development notes to it. Put detailed engineering status in "continue.md".

15. Testing and acceptance criteria

Test on real Android devices where possible, including different Android versions and at least one phone/tablet layout. If physical devices are unavailable, clearly state that and provide emulator/build evidence without pretending physical testing occurred.

Minimum acceptance criteria:

- Project builds reproducibly.
- First-run setup correctly identifies required and optional capabilities.
- Permission denial produces clear, recoverable states.
- Standalone mode works for implemented capabilities.
- MCP server starts/stops reliably.
- Authentication rejects missing/invalid credentials.
- No unrestricted public shell is exposed.
- UI hierarchy is preferred over screenshots.
- Screenshot capture works only with required consent.
- Basic app launch and UI interaction work on supported devices.
- File operations stay within authorized locations.
- Tunnel URL is dynamically displayed and never hardcoded.
- Tunnel disconnect/reconnect is handled safely.
- MCP client compatibility claims are evidence-based.
- Background session behavior is tested and documented.
- Update checker distinguishes stable release from prerelease.
- APK download can continue after navigating away under supported Android conditions.
- Downloaded APK remains available when installation is postponed.
- Signature/package/version verification rejects invalid artifacts.
- Android installer confirmation is respected.
- Release APK and AAB are correctly signed with the stable identity.
- GitHub Actions publishes and verifies the correct Latest Release.
- "legacy-backup" remains untouched.
- README screenshots are genuine app screenshots.
- "continue.md" accurately records state and next steps.

16. Implementation sequence

Work in these phases. Do not stop after writing this plan.

Phase 0 — Repository and feasibility audit

- Inspect repo/branches/workflows.
- Verify backup safety.
- Research Android/MCP/Cloudflare constraints.
- Identify blockers and minimum viable feature set.

Phase 1 — Android foundation

- App shell, design system, dashboard.
- Capability/permission manager.
- Session lifecycle and diagnostics.

Phase 2 — Native device capabilities

- Accessibility/UI hierarchy.
- User-consented screenshots.
- App launching and UI interaction.
- Scoped file access.
- Optional notifications and optional advanced bridge only when feasible.

Phase 3 — MCP

- Tool registry, authentication, transport.
- Connection setup UI and client testing.

Phase 4 — Remote tunnel

- Quick Tunnel lifecycle, reconnect, dynamic URL, secure credentials.
- Verify supported MCP transport end to end.

Phase 5 — Update manager

- Stable release check, background APK download, integrity checks, pending install, user-approved installer flow.

Phase 6 — Release engineering

- Signing configuration.
- GitHub Actions APK/AAB pipeline.
- Latest Release verification.

Phase 7 — Polish and documentation

- Real screenshots.
- README, tutorial, contribution docs, license decision.
- Full test report and updated "continue.md".

At the end of each phase:

- Build and run relevant tests.
- Fix failures before moving on.
- Update "continue.md".
- Report what is genuinely complete and what remains blocked.

17. Final response format

When finished or when you reach a genuine blocker, report:

1. Repository branch and commit changed.
2. Features implemented.
3. Features partially implemented or blocked, with reasons.
4. Build/test results and the exact commands used.
5. Android permissions required and why.
6. MCP clients/transports actually tested.
7. Tunnel behavior and limitations.
8. Update/download/install behavior tested.
9. GitHub Actions and Latest Release status.
10. Signing setup status without revealing secrets.
11. README and screenshots status.
12. Exact next steps for the user.

Start now with Phase 0: inspect the repository and verify branch/backup safety. Then proceed with implementation only when it is safe. Never fabricate success, never weaken Android security to make a demo appear to work, and never destroy the existing backup.

## Addendum A — First-version failure modes and edge cases

Scope: each item below is a failure the first build will hit, the Android reason it happens, and the requirement or fallback to implement. Treat every **Require** line as acceptance criteria.

### A1. Process death, restart, and what the user sees

**A1.1 One process holds everything, and it will die.**
Failure: the MCP session, the tunnel, the projection token, the accessibility connection and all tool state vanish at once.
Why: the server, the tunnel child process and the UI share one Linux process. Android kills it under memory pressure, and from Android 14 the cached-app freezer freezes a cached process 10 seconds after it leaves the screen and terminates its active TCP sockets when all of its processes are frozen ([cached apps freezer](https://source.android.com/docs/core/perf/cached-apps-freezer)).
Require: one persisted state object (DataStore or a JSON file) written on every transition, holding install id, token hash, last tunnel URL and its creation time, accessibility flag, projection-granted timestamp, last completed tool call id and the last 200 log lines. Cold start reads it and renders from it. Never render a blank dashboard.

**A1.2 The dashboard must be a state machine.**
States: `Unconfigured`, `PermissionsPending(missing[])`, `ServerStarting`, `TunnelConnecting`, `Online(url, token, since)`, `Degraded(reason: accessibility_off | projection_lost | tunnel_down | no_network)`, `Stopped(reason)`. Require: a single session-state flow drives the whole UI; every screen shows the current state plus the one action that moves it forward. Relaunching after a kill lands on the last state, not on step one.

**A1.3 A restarted service gets a null intent.**
Failure: crash loop on restart, or a silently dead server.
Why: when the system recreates a started service it may call `onStartCommand` with a null intent, and `START_STICKY` does not restore your fields.
Require: handle `intent == null` by rebuilding from persisted state, return `START_STICKY`, and run the same bootstrap path as a cold start. Log every restart with its cause.

**A1.4 The tunnel dies with the process, and on its own.**
Why: a spawned cloudflared binary is a child of your process, so it dies with you; it can also exit by itself when the network drops.
Require: supervise the process, capture stdout and stderr, restart with backoff, parse the `https://*.trycloudflare.com` line from stdout, and treat "no URL parsed within 30 s" as a hard error shown in the UI. A new URL invalidates the old one everywhere.

**A1.5 "Accessibility enabled" is not "service connected".**
Why: the system binds the service, not the app; after a process death the binding is re-established asynchronously.
Require: on every start and every `onResume`, check `AccessibilityManager.getEnabledAccessibilityServiceList()` and your own `onServiceConnected` flag separately, and stay in `Degraded(accessibility_off)` until both are true.

**A1.6 Announce recovery instead of hiding it.**
Require: on any transition into `Online` with a URL different from the previous one, post a notification with the new URL and a copy action, and mark the old URL expired in the app.

### A2. Foreground service types and notifications

**A2.1 A missing or wrong type crashes the service on start.**
Why: apps targeting Android 14+ must declare a type for every foreground service and hold the matching `FOREGROUND_SERVICE_*` permission. `startForeground()` throws `MissingForegroundServiceTypeException` when no type is declared and `SecurityException` when the permission is missing ([FGS types required](https://developer.android.com/about/versions/14/changes/fgs-types-required)).
Require: manifest declares `android:foregroundServiceType="connectedDevice|specialUse"` with `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` and `FOREGROUND_SERVICE_SPECIAL_USE`, and the code calls `ServiceCompat.startForeground(...)` with an explicit type integer.

**A2.2 Which types are legal for a long-running MCP server.**
`connectedDevice` covers "interactions with external devices that require a Bluetooth, NFC, IR, USB, or network connection" and needs at least one of `CHANGE_NETWORK_STATE`, `CHANGE_WIFI_STATE`, `NFC`, `TRANSMIT_IR` or a Bluetooth runtime permission in the manifest ([FGS service types](https://developer.android.com/develop/background-work/services/fgs/service-types)). Use it as the primary type and declare `CHANGE_NETWORK_STATE`. `specialUse` is the honest fallback for "a server that must stay reachable": it needs `FOREGROUND_SERVICE_SPECIAL_USE` plus the `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` manifest property with a short description. Do not use `dataSync`: from Android 15 the system allows 6 hours per 24 hours, then calls `Service.onTimeout()` and afterwards throws `ForegroundServiceStartNotAllowedException` ([Android 15 FGS timeouts](https://developer.android.com/about/versions/15/behavior-changes-15)). A bridge that runs all day cannot be a `dataSync` service.

**A2.3 Add the capture type when capture starts, not at boot.**
Require: `mediaProjection` is a second type on the same service. Call `startForeground` again with `FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION` when capture begins, and drop back to `connectedDevice` when it ends.

**A2.4 Boot start is narrower than it looks.**
Why: from Android 15, `BOOT_COMPLETED` receivers cannot launch `dataSync`, `camera`, `mediaPlayback`, `phoneCall`, `mediaProjection` or `microphone` foreground services, and the attempt throws `ForegroundServiceStartNotAllowedException`; starting any foreground service from the background has been restricted since Android 12 ([background-start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)).
Require: at boot start only the `connectedDevice` server. Never restore capture at boot; require the user to open the app and press Start capture. Catch `ForegroundServiceStartNotAllowedException` and fall back to a "tap to resume" notification.

**A2.5 Denying POST_NOTIFICATIONS fails silently.**
Why: from Android 13 the permission is runtime; denying it does not prevent the foreground service, but the ongoing notification is hidden and the service is only visible in the Task Manager ([notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission)).
Require: ask once at the end of first run with a one-line reason. If denied, show a persistent in-app banner ("session running, stop it here") and keep an in-app Stop control. Deep-link to the app's notification settings; do not re-prompt on every launch.

### A3. MediaProjection

**A3.1 The consent token is single-use and dies with the process.**
Why: "a session is a single call to `createVirtualDisplay()`. A `MediaProjection` token must be used only once." On Android 14, passing the same consent `Intent` to `getMediaProjection()` twice, or calling `createVirtualDisplay()` twice on one instance, throws `SecurityException`, and calling `createVirtualDisplay()` without a registered `Callback` throws `IllegalStateException` ([Media projection](https://developer.android.com/media/grow/media-projection), [Android 14 behavior changes](https://developer.android.com/about/versions/14/behavior-changes-14)).
Require: capture is an explicit user action every session. Model it as `CaptureOff | CaptureRequesting | CaptureOn`, register the `MediaProjection.Callback` before `createVirtualDisplay`, and on `onStop` release the virtual display and surface and return to `CaptureOff`.

**A3.2 A screenshot after a restart must fail loudly, not black.**
Require: the `screenshot` tool checks capture state first and returns a structured error such as `{"error":"projection_not_granted","next":"open Phone Use and press Start capture"}`. Apply the same rule to a frame whose pixels are all zero, which is what screen-off and secure windows produce.

**A3.3 Start the service before asking for the projection.**
Why: the `mediaProjection` type must be declared and the service started with `startForeground()` before capture begins ([Media projection](https://developer.android.com/media/grow/media-projection)).
Require: the order is start foreground service with the type, then launch `createScreenCaptureIntent()`, then `getMediaProjection()`, then `createVirtualDisplay()`. Never call `getMediaProjection()` from a background-only service.

**A3.4 On Android 14 the user may share one app, not the screen.**
Why: `createScreenCaptureIntent()` now offers app-only sharing, so the captured region can be a single window ([Media projection](https://developer.android.com/media/grow/media-projection)).
Require: handle `onCapturedContentResize` and `onCapturedContentVisibilityChanged`, size the virtual display from those callbacks rather than from `WindowMetrics`, and state in the tool result what was captured.

**A3.5 Capture loss must not stop the bridge.**
Require: losing projection degrades only screenshot and vision-dependent tools. The server, the tunnel and every accessibility tool keep running.

### A4. Accessibility and sideloading

**A4.1 Enabled survives reboot, not reinstall.**
Failure: after an uninstall/reinstall, or a signature change, the service is off and every UI tool fails.
Why: the grant lives in system settings for that package and is cleared when the package is removed. An in-place update through `PackageInstaller` with the same signing key keeps it.
Require: the updater always updates in place (A10.5). On launch, distinguish "never granted" from "granted, then lost" using a persisted flag, and show the matching recovery card.

**A4.2 Sideloaded apps hit Restricted settings on Android 13+.**
Why: an app installed outside a store cannot enable accessibility or notification access until the user allows restricted settings for that app ([Android Help: restricted settings](https://support.google.com/android/answer/12623953)).
Require: detect the block (the toggle is greyed out, or the service never binds after the user says it is on) and show the exact path with a screenshot: Settings, Apps, Phone Use, the three-dot menu, Allow restricted settings, then Accessibility. Deep-link to `ACTION_APPLICATION_DETAILS_SETTINGS` to get them close. Never script, bypass or advise disabling device security features, and never request accessibility for an app the user did not install.

**A4.3 Declare the service honestly.**
Why: when `android:isAccessibilityTool` is false, the system shows a notification about the privacy implications of the service ([AccessibilityServiceInfo](https://developer.android.com/reference/android/accessibilityservice/AccessibilityServiceInfo)).
Require: set `isAccessibilityTool="false"`, say plainly in first-run text that the app reads the screen and acts on it, and keep the service declaration minimal: `BIND_ACCESSIBILITY_SERVICE`, the accessibility intent filter, `canRetrieveWindowContent`, and `FLAG_RETRIEVE_INTERACTIVE_WINDOWS` only if multi-window is really supported.

**A4.4 The app cannot start its own accessibility service.**
Why: only the system binds it ([AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)).
Require: the button opens Settings and says so. `onServiceConnected` is the only proof of life, re-checked on every foreground transition.

### A5. Cloudflare Quick Tunnel on Android

**A5.1 Quick Tunnels do not support SSE.**
Why: "Quick Tunnels do not support Server-Sent Events (SSE)" ([Quick Tunnels](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/do-more-with-tunnels/trycloudflare/)). MCP's Streamable HTTP transport allows a server to answer a POST with `application/json` instead of `text/event-stream`, and to answer the GET stream request with 405; clients must support both ([MCP transports](https://modelcontextprotocol.io/specification/2025-06-18/basic/transports)).
Require: ship a JSON-only MCP mode as the default. POST returns one `application/json` object, GET returns 405, and no server-initiated notifications are sent. If streaming or server push is needed later, switch to a named Cloudflare Tunnel on your own domain instead of a Quick Tunnel.

**A5.2 The hostname changes on every start.**
Why: "The hostname changes each time you create a Quick Tunnel", there is no uptime guarantee, in-flight requests are capped at 200 with 429 beyond that, and "anyone with the URL can access your local service" ([Quick Tunnels](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/do-more-with-tunnels/trycloudflare/)).
Require: treat the URL as session-scoped. Show it large with copy and share, push a notification when it changes, and keep a paste-ready block with the full MCP endpoint including `/mcp`. Do not display a URL until a request through it has returned 200 from inside the app.

**A5.3 Email auth is not an option for an MCP client.**
Why: `--allowed-mail` needs an interactive browser session ([Quick Tunnels](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/do-more-with-tunnels/trycloudflare/)), which an MCP client cannot complete.
Require: bearer token only (A9.1). Do not offer email auth in the UI.

**A5.4 Can cloudflared run inside the app? State the honest options.**
- A downloaded binary cannot be executed: apps targeting Android 10+ cannot `execve()` files in their own home directory ([Android 10 behavior changes](https://developer.android.com/about/versions/10/behavior-changes-10)).
- The only in-app route is shipping the binary as a native library: place a pinned `cloudflared` build at `jniLibs/arm64-v8a/libcloudflared.so`, keep `useLegacyPackaging = true` (the `android:extractNativeLibs="true"` behavior) so the file is extracted and executable, and launch it with `ProcessBuilder` from `applicationInfo.nativeLibraryDir` ([application element](https://developer.android.com/guide/topics/manifest/application-element)).
- Go/gomobile: cloudflared is a CLI with no supported embedding API, so wrapping it with gomobile means maintaining a fork. `ngrok-go` is a Go library that does bind, but it changes the vendor and needs an account for a stable domain.
- Termux as an external dependency works today, but it contradicts the no-Termux requirement and adds a second app whose lifecycle you do not control.
Require: for v1 ship the bundled `arm64-v8a` binary, no Termux, and show "tunnel engine: bundled" in diagnostics. Keep the tunnel behind an interface so a named-tunnel implementation (stable hostname, token from the dashboard) can be added without touching the server. Note that Android 15+ devices may use 16 KB page sizes, so any bundled native binary must be built for 16 KB alignment ([16 KB page sizes](https://developer.android.com/guide/practices/page-sizes)).

**A5.5 Tunnel egress can be blocked by the network.**
Why: cloudflared reaches Cloudflare outbound on port 7844 over UDP (QUIC) and TCP, and networks that drop UDP make the QUIC handshake time out ([connectivity pre-checks](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/troubleshoot-tunnels/connectivity-prechecks/), [tunnel configuration](https://developers.cloudflare.com/tunnel/configuration/)).
Require: try QUIC first, then retry once with `--protocol http2` after the first handshake failure, and log which transport won. Do not loop on QUIC behind a UDP-blocking carrier or VPN.

### A6. ADB as an optional path

**A6.1 There are two ports, and both move.**
Why: wireless debugging exposes a pairing port (shown in the pairing dialog) and a separate connect port (shown on the Wireless debugging screen) that `adbd` listens on. The connect port changes when wireless debugging is toggled, after a reboot and on network change. Even Shizuku, which does on-device pairing properly, states the start steps "need to be performed again after each reboot" ([Shizuku setup](https://shizuku.rikka.app/guide/setup/)).
Require: never treat a cached connect port as valid across a reboot or a network change; invalidate it on `BOOT_COMPLETED` and on `NetworkCallback.onAvailable`.

**A6.2 Discover the port; do not guess it.**
Why: `adbd` binds a random port and advertises it over mDNS as `_adb-tls-connect._tcp`, with pairing as `_adb-tls-pairing._tcp`; that is what `adb mdns track-services` reads ([adb](https://developer.android.com/tools/adb)).
Require: try `NsdManager` discovery for `_adb-tls-connect._tcp` first, then fall back to scanning the ephemeral range with a short connect timeout, stopping at the first port that completes an ADB `CNXN` handshake, with visible progress and a manual port field. Never scan without a cap.

**A6.3 Pairing is the hard part, so scope it.**
Why: pairing is a SPAKE2 exchange with a six-digit code, and there is no public Android API for it.
Require: do not ship a "pair" button that only connects. Either implement the pairing protocol (a project in itself, the way Shizuku does) or scope the v1 ADB path to devices already paired with a computer, exposing only the connect step. Say in the UI which one this build does.

**A6.4 Accessibility is the default; ADB is advanced.**
Require: ADB behind an Advanced section that warns it needs Developer options, stops working after reboot, and grants shell-level access. The app must be fully functional without it, and no first-run step may require it.

### A7. Battery, Doze and OEM killers

**A7.1 Doze is not the main risk; the OEM is.**
Why: a running foreground service keeps the app out of the idle and standby states ([Doze and App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby)), but Doze still suspends device network access outside maintenance windows, and manufacturer task killers stop foreground services anyway on Xiaomi, Huawei, Samsung, Oppo, Vivo and others.
Require: every tool call survives a network failure with a typed error and one idempotent retry; a heartbeat ("last reachable 12 s ago") is visible in the app; and no copy or UI claims permanent background execution. Say "runs until Android or your phone's battery manager stops it".

**A7.2 Offer the battery exemption with its cost stated.**
Why: `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` exists but is restricted by Play policy, which does not apply to a GitHub-distributed app ([Doze and App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby)).
Require: a keep-running screen that checks `isIgnoringBatteryOptimizations()` and offers the intent with one sentence on what it does, followed by a per-OEM checklist for autostart and "no restrictions".

**A7.3 A killed session must announce itself.**
Require: on service destroy or an unexpected tunnel exit, post a "session ended: reason" notification with a Restart action, so a dead bridge is never mistaken for a slow model.

### A8. Network changes

**A8.1 Wi-Fi to mobile, VPN, captive portal.**
Why: a validated network is not the same as a connected one. `NET_CAPABILITY_VALIDATED` is false behind a captive portal, and a VPN can capture or block the tunnel's UDP traffic.
Require: register a `NetworkCallback`; treat "no validated network" as `Degraded(no_network)` and stop retrying until a validated network appears; restart the tunnel with exponential backoff and jitter capped at 30 s, resetting on validation. Show the current network and transport in diagnostics.

**A8.2 The local server must not move.**
Require: bind the MCP server to `127.0.0.1` on a fixed port (with a persisted fallback range), so a Wi-Fi change never exposes it to the LAN and never changes the tunnel's upstream target. Keep serving across network changes; only the tunnel reconnects.

**A8.3 A reconnect is a new URL.**
Require: every tunnel restart runs the URL-changed flow from A1.6: notification, new copy block, old URL marked expired, and one line of explanation on the client-instructions screen.

### A9. Security of a public endpoint

**A9.1 Anyone with the URL can drive the phone.**
Why: a Quick Tunnel is open to the internet and authenticates nobody by itself ([Quick Tunnels](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/do-more-with-tunnels/trycloudflare/)).
Require: a 256-bit bearer token generated on first run, stored in `EncryptedSharedPreferences` backed by the Android Keystore, required in the `Authorization` header on every request, compared in constant time. Never accept it in a query string. Return 401 with `WWW-Authenticate: Bearer`, and provide rotate-token and revoke-all controls.

**A9.2 Validate Origin and rate limit.**
Why: the MCP transport requires `Origin` validation to prevent DNS rebinding ([MCP transports](https://modelcontextprotocol.io/specification/2025-06-18/basic/transports)), and a public URL is scanned within minutes of appearing.
Require: reject any browser `Origin` you did not configure; per-token and global rate limits starting at 60 requests per minute; 429 with `Retry-After`; a cap on concurrent sessions; a log entry for every rejected request with its reason.

**A9.3 Sessions must expire.**
Why: the spec lets a server terminate a session at any time and then requires 404 so the client re-initializes ([MCP transports](https://modelcontextprotocol.io/specification/2025-06-18/basic/transports)).
Require: session ids expire after 30 minutes idle, return 404 on expiry, and log it. Expose an unauthenticated `GET /health` that returns only `{"state":"online"}`.

**A9.4 What the tool surface must never include.**
Require: no shell tool, no arbitrary path read or write, no `am`/`pm` passthrough, no uninstall, no settings mutation, no credential access. Files scoped to one app-owned directory. App launch limited to an allowlist. Destructive actions (send a message, delete, pay) require an in-app confirmation. Screenshots of `FLAG_SECURE` windows are black by design; do not attempt to defeat that.

### A10. The in-app updater

**A10.1 Unauthenticated GitHub API is 60 requests per hour per IP.**
Why: unauthenticated REST requests are limited to 60 per hour, counted per originating IP, which on mobile CGNAT is shared ([GitHub rate limits](https://docs.github.com/en/rest/using-the-rest-api/rate-limits-for-the-rest-api)).
Require: check at most every 6 hours, send `If-None-Match` with the stored ETag, honor `Retry-After` and `X-RateLimit-Reset`, and treat 403 as "try later", never as "up to date". Do not check on every app open.

**A10.2 Verify the signature before offering install.**
Why: release assets are public, which makes the update path the softest target in a sideloaded app.
Require: download to app storage, then compare the archive's signing certificate via `PackageManager.getPackageArchiveInfo(path, GET_SIGNING_CERTIFICATES)` and its package name against the installed app's; refuse and delete on any mismatch. Compare `versionCode` and refuse downgrades.

**A10.3 Install needs a permission the user grants by hand.**
Require: `REQUEST_INSTALL_PACKAGES` in the manifest, plus a first-run step that opens `ACTION_MANAGE_UNKNOWN_APP_SOURCES` for your package when `canRequestPackageInstalls()` is false. Install through a `PackageInstaller` session and abandon stale sessions on start.

**A10.4 Postponing must not corrupt the next attempt.**
Require: keep the downloaded APK outside `cacheDir`, record its `versionCode` and hash, re-verify before install, and re-download if it is missing. If the user postpones, remind at most once a day and keep running the current version. On failure, translate the `PackageInstaller` status code into plain language.

**A10.5 The signing key is a product constraint, not a build detail.**
Why: an in-place update preserves the accessibility grant, while a reinstall loses it (A4.1) and a signature change forces a reinstall.
Require: the GitHub Actions release workflow signs with a keystore held as an encrypted repository secret, the same key for every release, and the README states it is unrecoverable. Losing it means every user must uninstall and re-grant accessibility.

### A11. Version spread that changes the above

- **Android 10 (API 29):** cannot execute binaries from the app home directory, which rules out download-and-run for the tunnel (A5.4); no wireless debugging, so no self-ADB path at all (A6); scoped storage for the files tool.
- **Android 11 (API 30):** wireless debugging and pairing appear; package visibility filters `getInstalledPackages` and `queryIntentActivities`, so declare `<queries>` for anything you enumerate or launch ([Android 11 behavior changes](https://developer.android.com/about/versions/11/behavior-changes-11)); unused-app permission auto-reset can quietly remove runtime grants.
- **Android 12 (API 31):** background foreground-service starts are restricted ([background-start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)); `android:exported` is mandatory on any component with an intent filter, or the app will not install ([Android 12 behavior changes](https://developer.android.com/about/versions/12/behavior-changes-12)); `PendingIntent` mutability flags are required.
- **Android 13 (API 33):** `POST_NOTIFICATIONS` runtime permission (A2.5); Restricted settings for sideloaded apps (A4.2); per-app language.
- **Android 14 (API 34):** foreground service types and per-type permissions (A2); single-use MediaProjection consent plus mandatory callback (A3); cached-app freezer at 10 seconds with TCP socket termination (A1.1); `mlock` capped at 64 KB per process, which matters if you pin capture buffers ([Android 14 all-app changes](https://developer.android.com/about/versions/14/behavior-changes-all)).
- **Android 15 (API 35):** 16 KB page sizes on new devices, so bundled native binaries must be aligned (A5.4); the `dataSync` 6-hour cap (A2.2); `BOOT_COMPLETED` cannot start projection (A2.4); the `SYSTEM_ALERT_WINDOW` background-start exemption now requires a visible overlay; edge-to-edge is enforced, so the dark-first UI must handle insets ([Android 15 behavior changes](https://developer.android.com/about/versions/15/behavior-changes-15)).

Require: `minSdk 29`, `targetSdk 35`, and a test matrix with at least one device each on Android 12, 13, 14 and 15.

### A12. Cheap to specify now, expensive to retrofit

**A12.1 First-run order must be resumable.**
Require: notifications, then accessibility (leaves the app), then Start capture (activity result), then battery exemption, then token and URL, then client instructions. Each step re-checks on `onResume`, and the wizard resumes at the first incomplete step rather than at the beginning.

**A12.2 Every denial gets a card.**
Require: one card per missing permission stating what breaks without it and deep-linking to the fix. The app stays usable in reduced mode, and tools that cannot work are absent from the tool list rather than failing at call time.

**A12.3 Screen off and locked.**
Why: a dark display produces black frames, and a locked screen blocks input injection.
Require: check `PowerManager.isInteractive` and `KeyguardManager.isKeyguardLocked` before capture or gesture work and return `{"error":"screen_off"}` or `{"error":"device_locked"}`. Never hold a wake lock beyond a single bounded task, and say so in the tool description.

**A12.4 Split screen and multi-window.**
Why: `getWindows()` order is not a guarantee, and in split screen the active app is not necessarily the one the model means.
Require: choose the window containing the focused node, expose a `target_window` parameter on every UI tool, and include package and window title in every tool result so the model can notice it acted on the wrong app.

**A12.5 RTL and Arabic.**
Require: `android:supportsRtl="true"`, `start`/`end` instead of `left`/`right`, and no assumption that element order in tool output runs left to right. Accessibility coordinates stay absolute; your own overlay and onboarding must mirror correctly. Run the whole first-run flow in `ar` before release.

**A12.6 Long-running tools need their own clock.**
Require: every tool returns within 20 seconds or returns a job id, because the MCP client will time out first. Keep a ring buffer of the last 200 tool calls with duration and outcome, and expose it as a `get_session_log` tool so a failed session can be explained without adb.

## Addendum B — First-run intro, and stating the real limits

The app must be honest with the user from the first screen. This is a product requirement, not documentation.

**B1. First-run intro.**
Require: on first launch, a short intro of 3 to 5 screens, skippable, that explains in plain language what Phone Use is, what it does, what it does not do, and what the user must set up. Written for someone who has never used Termux or an MCP client.

**B2. Pros and cons, stated plainly.**
Require: the intro contains an explicit "What works well" and "What is a real limitation" section. No marketing language. The cons list is not hidden behind a link or placed last.

**B3. The most important limitation must lead the cons.**
Require: state plainly that the MCP endpoint is not permanent. A free Cloudflare Quick Tunnel gets a new hostname every time the tunnel restarts, so the MCP URL changes. When that happens the user must, inside their AI client:
1. remove the previous custom MCP connector,
2. add a new connector with the current URL,
3. reconnect and test it.
Require: the intro must say this takes about a minute, that it is the expected behaviour and not a bug, and that the old connector must be deleted so a stale entry does not cause confusing failures.

**B4. The same content stays available after onboarding.**
Require: a permanent Help section containing the same pros and cons, plus a step-by-step "when the URL changes" checklist that ends with a test-connection action. The intro must not be the only place this is explained.

**B5. Never swap the URL silently.**
Require: when the tunnel restarts and the hostname changes, the app must show a prominent state change on the dashboard: the new URL, a copy button, and a clear "reconnect in your AI client" call to action. A stale URL must never be shown as if it were current.

**B6. State the other real limits in the same place.**
Require: the intro and Help both state that Phone Use needs the Accessibility service and a visible ongoing session; that it cannot run forever in the background; that screenshots need explicit consent each session; that sensitive or irreversible actions require confirmation; and that the app is distributed outside Google Play, so Android may show install warnings and Play Protect must not be disabled.


## Device control requirements (added 2026-12-22)

Every capability is an `action` of the single MCP tool `phone`; no second tool is ever added.

**Actions added:** double_tap, long_press, drag_drop, draw_path, multi_touch, scroll, press_key, clear_text, append_text,
select_text, get_element_details, wait_for_element, wait_for_text, wait_for_screen_change, wait_for_app, get_foreground_app,
app_info, open_app_settings, get_device_state, open_notification_shade, open_quick_settings, get_notifications,
notification_action, get_clipboard, share_content, volume_control, brightness_control, get_capabilities, get_task_status,
wait_for_unlock, run_sequence, lock_device, unlock_device. Earlier actions keep their names and arguments.

**Lock and unlock**

- `lock_device` uses the Accessibility lock action and reports success only once Android reports the phone locked.
- `unlock_device` never unlocks. It asks the owner to use Android's own lock screen and returns `user_action_required`.
- An action that needs the screen while locked is held (10 minutes) and returns `device_locked`. `wait_for_unlock` waits
  (up to 60 s per call), then runs the held work only after Android confirms the unlock. It reports timeout and
  cancellation. Pausing, stopping, the notification's Cancel task button and `notifications/cancelled` drop held work.
- `run_sequence` runs up to 15 steps through the same checks and approvals; steps left when the phone locks are held.

**Security boundary:** no recording, storing, sending or replaying of a PIN, pattern or password; no attempt to bypass
Keyguard or biometrics.

**Lock recovery test:** Settings, Lock recovery, Test Lock Recovery: the owner locks and unlocks by hand and a held test
task must resume.

**Other limits:** notifications need Android's Notification access and one-time codes are hidden (Android 15 also
withholds such notifications itself); brightness needs
"Modify system settings"; Android normally refuses clipboard reads to apps that are not in front.

## AI clients (checked 2026-12-22 against each vendor's documentation)

| | Claude | ChatGPT | Gemini |
|---|---|---|---|
| Add at | claude.ai/customize/connectors | chatgpt.com/plugins | gemini.google.com/apps |
| Who | all plans (free: one connector) | website only; free may work, OpenAI lists paid plans | personal account, 18+, US, English |
| Sign-in used here | OAuth with dynamic registration, or bearer token | OAuth with dynamic registration (no static tokens) | OAuth with dynamic registration |
| Return address | claude.ai/api/mcp/auth_callback | chatgpt.com/connector_platform_oauth_redirect or /connector/oauth/{id} | oauth-redirect.googleusercontent.com |

The server accepts any https return address at registration, requires PKCE S256, returns `iss`, and annotates the tool
as able to change things. Only Gemini has been linked by a person; Claude and ChatGPT have not been tried with a real account.
