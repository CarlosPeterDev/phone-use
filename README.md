<div align="center">

<img src="docs/screenshots/home.png" width="220" alt="PhoneUse home screen"/>

# PhoneUse

**An open-source AI agent that operates your Android phone, and asks before it does anything that matters.**

[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![Platform: Android 11+](https://img.shields.io/badge/platform-Android%2011%2B-3ddc84.svg)
[![Latest release](https://img.shields.io/github/v/release/CarlosPeterDev/phone-use?label=release)](https://github.com/CarlosPeterDev/phone-use/releases/latest)
[![Build](https://github.com/CarlosPeterDev/phone-use/actions/workflows/build.yml/badge.svg)](https://github.com/CarlosPeterDev/phone-use/actions/workflows/build.yml)

</div>

You describe a task in plain language. PhoneUse asks an AI model of your choice what to do next, then carries it out on the phone with a fixed set of validated tools: open apps, read the screen, tap, scroll, type, and manage files. You can watch, pause, stop or take over at any time. There is no PhoneUse server: your keys, tasks and files stay on your phone and go only to the AI provider you configured.

## Screenshots

Taken from the app running on an Android 14 emulator in CI (see [docs/TESTING.md](docs/TESTING.md)).

| Onboarding | Providers | Permissions | Files | Approval | Task result |
|---|---|---|---|---|---|
| <img src="docs/screenshots/onboarding.png" width="130"/> | <img src="docs/screenshots/providers.png" width="130"/> | <img src="docs/screenshots/permissions.png" width="130"/> | <img src="docs/screenshots/files.png" width="130"/> | <img src="docs/screenshots/approval.png" width="130"/> | <img src="docs/screenshots/after-task.png" width="130"/> |

## Features

- **Two ways to run**: *Real screen* (accessibility service, you see everything) or *Virtual display* (a private screen the agent uses while you keep using the phone, started through Android's own Wireless debugging, no root, no Shizuku). See [Device control](#device-control).
- **Bring your own AI**: Gemini, OpenAI, Anthropic, OpenRouter, or any OpenAI-compatible server, including one running on the phone. Several providers, preferred and fallback order, per-model abilities, automatic model choice by task difficulty with a manual override, and hard limits on steps, tokens and spending. Fallback never uses a model that lacks a needed ability, and keeps the conversation.
- **Permissions that are enforced, not requested**: Strict, Balanced and Autonomous profiles, editable per action, with *Never* rules (per action and per app) that beat every profile. Checks run between the model and the device.
- **Tasks you can follow**: live steps, approvals, pause, resume, stop, history, and recovery after the process dies (an interrupted action is never repeated blindly).
- **File and storage management**, optional and off by default: browse, search, duplicates by SHA-256, storage reports, verified copy and move, batch organise and rename, zip backups, a trash with restore, and an operation history. See [docs/FILES.md](docs/FILES.md).
- **Floating status bar** when the agent uses the real screen and you leave PhoneUse: a small draggable bubble with what it is doing, Pause/Continue and Stop.
- **Virtual screen in the chat**: watch the private screen live; pause, tap, swipe or type yourself, then press Continue.
- **Guided setup**: a first-run walkthrough and a Setup checklist showing which permissions are allowed, with one-tap fixes.
- **Model flow editor, key rotation, free keyless models and a daily-updated online list**, token saver, and per-task limits you can switch off. See [Providers](#providers).
- **More tools** for the agent: find and tap by text, wait for text, notes, time, phone info, and a guarded web page fetch (always asks first, https public hosts only).
- **In-app updates** from GitHub Releases with signature checking, never silent, checked on every open.

## Architecture

```mermaid
flowchart LR
  U[You] --> UI[app: Compose UI, notifications, service]
  UI --> TC[TaskController]
  TC --> A[core: Agent loop]
  A -->|chat + tools| LLM[LlmClient: Gemini / OpenAI / Anthropic / compatible]
  A -->|every call| P{Permission check}
  P -->|allowed or approved| D[device: RealScreen / VirtualScreen]
  P -->|allowed or approved| F[FileManager]
  F --> S1[SAF folders]
  F --> S2[MediaStore, read-only]
  F --> S3[All files access]
  P -->|approved| ADB[Fixed ADB commands]
  D --> AS[AccessibilityService]
  D --> VD[Helper process on a virtual display]
```

`:core` is pure Kotlin with unit tests (agent loop, permissions, providers, tools, tasks, file engine, update rules). `:device` is Android specific (screen, storage, ADB). `:app` is the Compose UI. More in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Device control

| | Real screen | Virtual display |
|---|---|---|
| Needs | Accessibility service you enable | Wireless debugging on, paired once (Android 12+) |
| You see | The actual screen, with Pause and Stop overlay | A live view inside PhoneUse; you can touch it |
| Limits | Passwords are never read or typed; PhoneUse's own screens and Android's permission and install dialogs are off limits | No home, recents or links; apps must support secondary displays |

If a mode cannot be used, PhoneUse says why and does not pretend.

## Providers
Open **Settings → Models and providers**. Pick a ready-made provider from the list (Gemini, OpenRouter, Groq, Cerebras, Mistral, GitHub Models, NVIDIA NIM, SambaNova, Hugging Face, OpenAI, Anthropic, DeepSeek, xAI, Together, Fireworks, Ollama, LM Studio) or add your own **custom provider** with any OpenAI-compatible HTTPS base URL (plain HTTP is accepted only for a server on the phone itself). Keys are stored encrypted with Android Keystore, never in the repo or logs. You can add several keys per provider and PhoneUse rotates them when one hits a rate limit.

- **Model flow** is an n8n-style chain: start, then boxes (provider, model, which key), with an arrow "if it fails" to the next box. Reorder, disable, or add steps. A model that lacks a needed ability (tools, images) is skipped.
- **Free models** (no key) are optional and off by default. They are public services shared by many people: **prompts sent to them may be logged by the operator, so PhoneUse never sends screenshots or file contents to them** and never uses them for tasks marked local-only. See [docs/FREE_MODELS.md](docs/FREE_MODELS.md) for the list, the privacy notes and the online list format.
- **Models on this phone**: PhoneUse scans RAM, storage and chip, recommends a model that fits, and can download it (resumable, https only). Downloaded models run on the phone with Google's LiteRT-LM (GPU first, CPU as fallback) and are used last in the flow; nothing leaves the phone. They are text-only and call tools through a JSON prompt, so expect weaker results than online models.
- **Limits** per task: steps, tokens and spending. Each can be set to **No limit** or a custom number. Hitting a limit *pauses* the task; **Continue** gives a fresh budget and keeps the progress.
- **Token saver**: old tool results are shortened, repeated unchanged screens are collapsed, huge results are capped, and the agent keeps a short note of progress (`save_note`) that is re-sent each time, so a long task survives a small context. State is saved after every tool call.

## Permissions
Profiles only choose between *Allow* and *Ask*. *Never* is separate state, so changing profile never lifts a ban. Batches, permanent deletion, web fetches and changes to another app's data are always shown first, whatever the profile. Text read from screens, files, web pages and messages is wrapped as untrusted data and cannot change permissions.

### Why PhoneUse asks for each Android permission

The setup screen shows each one with **Allowed** or **Not allowed**, and a button that opens the right Android page.

| Permission | Why | If you refuse |
|---|---|---|
| Accessibility service | The only Android-supported way to read the screen and tap, scroll and type for you. It also draws the floating Pause/Stop bar. PhoneUse never reads password fields. | Real-screen mode cannot work |
| Notifications | Task progress, approval requests, and the Approve/Reject/Stop buttons while you are in another app | Approvals are only visible inside PhoneUse |
| Battery: unrestricted | Stops the system killing a long task in the background | Tasks may pause when the screen is off; PhoneUse resumes from its saved state |
| All files access (optional) | Only if you turn on file management for folders outside the folders you picked | File tasks work only in folders you chose |
| Usage access (optional) | Lets the agent know which app is in front | Slightly less accurate app detection |
| Install unknown apps (optional) | Only to hand an update to Android's installer, which still asks you | Update APK must be installed by hand |
| Wireless debugging (optional) | Virtual-display mode, paired by you in Android settings | Virtual-display mode is unavailable |

### "Google Play Protect" warning

PhoneUse is installed from GitHub, not Google Play, and apps that use the accessibility service are flagged by Play Protect as a matter of course. If it blocks or warns on install: tap **More details → Install anyway**, or temporarily turn off *Play Protect → Scan apps with Play Protect* and turn it back on afterwards. Check the APK first: its SHA-256 is in `SHA256SUMS.txt` on the release, and its signing certificate is `5a81b396e80b7b938bf78e32b32ca1226308372adbb3e66ca5903d2dfbb7a4df`. The code is open and every release is built by GitHub Actions from this repository.

## Background execution

A running task keeps a foreground notification with Approve, Reject and Stop. Android may still stop apps on some phones; PhoneUse saves its state after every action and pauses, rather than repeats, an interrupted task. It does not claim to run forever.

## Install
Every push to `main` is built by GitHub Actions and published automatically as the **Latest** release (`v1.0.N`, N is the run number), signed with the official key when the signing secrets are configured. Without them, a clearly named *development* build is published instead. Download the APK from the [latest release](https://github.com/CarlosPeterDev/phone-use/releases/latest), compare the SHA-256 with `SHA256SUMS.txt`, and open it. See the Play Protect note above.

## Build

```bash
./gradlew :core:test            # unit tests
./gradlew assembleDebug         # development APK
```

Needs JDK 17 and the Android SDK (platform 36). minSdk is 30; the virtual display needs Android 12 (API 31).

## Signing and releases
Official releases are signed with a key that is never in the repository. Setup and the failure rules are in [docs/SIGNING.md](docs/SIGNING.md). On every push to `main` the workflow builds, tests (including an emulator run), signs, checks that the APK and AAB certificate equals `signing/official-cert-sha256.txt`, and publishes a GitHub Release marked Latest. It refuses to publish an official release that is signed by any other key.

## Updates
PhoneUse checks for a new release **every time it opens** (at most once a minute, can be turned off in **Settings → About and updates**) and shows a banner on Home. Update: it downloads, verifies the signature, and hands the file to Android's installer, which asks you. It never installs silently. A release from a fork is not treated as official. The online free-model list is refreshed at the same moment.

## Forking

Same applicationId apps cannot coexist, and an update must be signed by the same key, so a fork changes its id, update repository and key. [docs/FORKING.md](docs/FORKING.md).

## Security and privacy

No analytics, no PhoneUse servers, HTTPS only (plain HTTP just for a server on the phone itself). No root, no unrestricted shell: the only shell commands are fixed templates with checked arguments. See [SECURITY.md](SECURITY.md).

## Known limitations

- Developed and CI-tested on an emulator only. **Not yet verified on a physical device**: the virtual display, Wireless debugging pairing, the in-app update install, SAF and MediaStore access, and All files access.
- Real AI providers were exercised only through request-shape unit tests and a stand-in server.
- **Free keyless services** (OVHcloud AI Endpoints, Kilo Gateway, AI Horde) could not be called from the build environment. Their model ids and limits come from public documentation and may be wrong or change; use *Refresh models* and *Send a test* on the Free models page, and fix the list through the online list. They are slow or rate limited by nature (OVH: about 2 requests a minute per model).
- **On-device models are untested.** The engine is built in and its text adapter is unit tested, but no model was downloaded or run (the CI emulator has no model). Download links, sizes and licence gating are unverified, and screen images are not sent to them.
- The floating bar, live virtual screen with take-over, and the new setup status rows were tested on an emulator only.
- Sensitive-tap detection is a word-based heuristic; the notification shade may show content of apps you marked *Never*.
- Cost limits are checked between model replies. Pause takes effect between actions.
- Private storage of other apps cannot be read; see [docs/FILES.md](docs/FILES.md).
- Google Play restricts accessibility and All files access; distribution is through GitHub.

## Roadmap

Vision input for on-device models, light-theme screenshots, physical-device test matrix, folder copy and restore of exported app data.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Licence: [MIT](LICENSE). Third-party notices: [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md).
