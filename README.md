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
- **In-app updates** from GitHub Releases with signature checking, never silent.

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

Add a provider under **Settings → Models and providers**, paste a key (stored encrypted with Android Keystore, never in the repo or logs), press *Test*, and list or add models. Mark what each model can do (tools, images, tier, prices). Set a spending cap per task; with prices left empty, cost is not tracked and only step and token limits apply.

## Permissions

Profiles only choose between *Allow* and *Ask*. *Never* is separate state, so changing profile never lifts a ban. Batches, permanent deletion and changes to another app's data are always shown first, whatever the profile. Text read from screens, files and messages is wrapped as untrusted data and cannot change permissions.

## Background execution

A running task keeps a foreground notification with Approve, Reject and Stop. Android may still stop apps on some phones; PhoneUse saves its state after every action and pauses, rather than repeats, an interrupted task. It does not claim to run forever.

## Install

Download the APK from the [latest release](https://github.com/CarlosPeterDev/phone-use/releases/latest) and open it. Compare the SHA-256 with `SHA256SUMS`. Builds named `build-N` under Releases are development builds signed with a public debug key, for testing only.

## Build

```bash
./gradlew :core:test            # unit tests
./gradlew assembleDebug         # development APK
```

Needs JDK 17 and the Android SDK (platform 36). minSdk is 30; the virtual display needs Android 12 (API 31).

## Signing and releases

Official releases are signed with a key that is never in the repository. Setup and the failure rules are in [docs/SIGNING.md](docs/SIGNING.md). The workflow builds, tests, signs, checks that the APK and AAB certificate equals `signing/official-cert-sha256.txt`, and publishes a GitHub Release only for a new version tag.

## Updates

**Settings → About and updates** checks the latest release, compares semantic versions, shows the notes, downloads, verifies the signature, and hands the file to Android's installer, which asks you. Automatic checks can be turned off. A release from a fork is not treated as official.

## Forking

Same applicationId apps cannot coexist, and an update must be signed by the same key, so a fork changes its id, update repository and key. [docs/FORKING.md](docs/FORKING.md).

## Security and privacy

No analytics, no PhoneUse servers, HTTPS only (plain HTTP just for a server on the phone itself). No root, no unrestricted shell: the only shell commands are fixed templates with checked arguments. See [SECURITY.md](SECURITY.md).

## Known limitations

- Developed and CI-tested on an emulator only. **Not yet verified on a physical device**: the virtual display, Wireless debugging pairing, the in-app update install, SAF and MediaStore access, and All files access.
- Real AI providers were exercised only through request-shape unit tests and a stand-in server.
- Sensitive-tap detection is a word-based heuristic; the notification shade may show content of apps you marked *Never*.
- Cost limits are checked between model replies. Pause takes effect between actions.
- Private storage of other apps cannot be read; see [docs/FILES.md](docs/FILES.md).
- Google Play restricts accessibility and All files access; distribution is through GitHub.

## Roadmap

Light-theme screenshots, physical-device test matrix, local-model helper docs, folder copy and restore of exported app data.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Licence: [MIT](LICENSE). Third-party notices: [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md).
