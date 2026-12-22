<div align="center">

<img src="docs/icon.png" width="96" alt="Phone Use icon">

# Phone Use

**Let the AI app you already use operate your own Android phone, within what you allow.**

An MCP server that runs on the phone itself. No computer, no Termux, no domain, no API key, no monthly bill.

[![Latest release](https://img.shields.io/github/v/release/CarlosPeterDev/phone-use?label=download)](https://github.com/CarlosPeterDev/phone-use/releases/latest)
[![Build](https://github.com/CarlosPeterDev/phone-use/actions/workflows/build.yml/badge.svg)](https://github.com/CarlosPeterDev/phone-use/actions/workflows/build.yml)
![Android 10+](https://img.shields.io/badge/Android-10%2B-3ddc84)
[![MIT](https://img.shields.io/badge/licence-MIT-blue)](LICENSE)

**[⬇ Download the APK](https://github.com/CarlosPeterDev/phone-use/releases/latest)** · [Connect your AI](#connect-your-ai) · [What it can do](#what-it-can-do) · [Safety](#you-stay-in-charge) · [Limitations](#limitations)

</div>

<p align="center">
<img src="docs/screenshots/ready.png" width="200" alt="Home screen">
<img src="docs/screenshots/connect.png" width="200" alt="Connect screen">
<img src="docs/screenshots/approval.png" width="200" alt="Approval: Allow once, Always allow, Deny">
<img src="docs/screenshots/activity.png" width="200" alt="Activity log">
</p>

> "Open Settings and show me how much storage is left." Your AI reads the screen, taps, scrolls, and tells you. You watch it happen.

## Contents

[Quick start](#quick-start) · [Connect your AI](#connect-your-ai) · [What it can do](#what-it-can-do) · [You stay in charge](#you-stay-in-charge) · [Screens](#screens) · [How it works](#how-it-works) · [Security](#security) · [Limitations](#limitations) · [Questions](#questions) · [Tested](#what-is-tested) · [Build](#build)

## Quick start

1. Download `PhoneUse-<version>.apk` from [Releases](https://github.com/CarlosPeterDev/phone-use/releases/latest). You can check it against `SHA256SUMS.txt`.
2. Install it and type a connection password (8 characters or more). The eye button shows what you typed.
3. Turn on **screen control** in Accessibility settings. Switch greyed out? App info → ⋮ → **Allow restricted settings**.
4. Allow notifications, and optionally the battery exemption.
5. Press **Start session**, open **Connect** and copy the address ending in `/mcp`.
6. Add it to your AI app (below) and type your password.

The app has step-by-step tutorials with pictures under **Tutorials**.

Needs Android 10 or later on an ARM phone or tablet.

## Connect your AI

Each AI company has its own rules. These are from their documentation, checked 22 December 2026, and can change.

| | Claude | ChatGPT | Gemini |
|---|---|---|---|
| Where to add it | [Connectors](https://claude.ai/customize/connectors) → **+** → Add custom connector | [Plugins](https://chatgpt.com/plugins) → **+** → Add custom MCP server | [Connected Apps](https://gemini.google.com/apps) → Custom apps → Add |
| Who can | All plans; Free allows one custom connector | Paid plans, on the web | Personal account, 18+, US, History on, English |
| Sign in | OAuth with your password | OAuth with your password | OAuth with your password |
| Good to know | | Asks before actions; some plans may be read-only | Add on the web, then it works in the phone app |
| Docs | [Anthropic](https://support.claude.com/en/articles/11175166) | [OpenAI](https://developers.openai.com/api/docs/guides/developer-mode) | [Google](https://support.google.com/gemini/answer/17209137) |

Gemini has been linked by a person with this app. Claude and ChatGPT support follows their documentation and has **not** yet been tried with real accounts. [Tell us how it goes](https://github.com/CarlosPeterDev/phone-use/issues).

Any other MCP client that supports remote Streamable HTTP servers with OAuth, or a bearer token header, should be able to connect too.

## What it can do

Your AI sees one tool, `phone`, with an `action` argument, so apps that ask permission per tool ask once.

| Group | Actions |
|---|---|
| See | `get_screen`, `screenshot`, `get_element_details`, `get_foreground_app`, `get_device_state` |
| Touch | `tap`, `double_tap`, `long_press`, `swipe`, `scroll`, `drag_drop`, `draw_path`, `multi_touch`, `press_key` |
| Text | `type`, `append_text`, `clear_text`, `select_text`, `clipboard`, `get_clipboard` |
| Wait | `wait`, `wait_for_element`, `wait_for_text`, `wait_for_screen_change`, `wait_for_app` |
| Apps | `apps`, `open_app`, `app_info`, `open_app_settings`, `open_url`, `share_content` |
| Phone | `settings`, `open_quick_settings`, `open_notification_shade`, `volume_control`, `brightness_control` |
| Notifications | `get_notifications`, `notification_action` |
| Files (full control) | `list_files`, `find_files`, `read_file`, `write_file`, `make_folder`, `move`, `copy`, `delete`, `open_file` |
| Advanced (full control) | `install_app`, `uninstall_app`, `linux`, `job` |
| Session | `get_capabilities`, `get_task_status`, `log`, `request_access`, `lock_device`, `unlock_device` |

**Full control** is one switch, off by default. It adds your files, installing apps through Android's own screens, and an Alpine Linux with your storage at `/sdcard`. Scripts inside it can drive the phone:

```sh
phone '{"action":"get_screen"}'
```

**Lock and resume.** The AI can lock the phone. When it needs the screen again, you unlock with Android's own lock screen and the task continues. Phone Use never sees, stores or types your PIN.

**When a task ends** you get a notification with sound, and optionally a spoken "Task finished".

## You stay in charge

- Sending, paying, deleting, installing and similar actions show **Allow once**, **Always allow** or **Deny** on your phone.
- Every "Always allow" is listed in Settings, where you can take it back.
- **Pause** and **Stop** work at any moment, from the app or the notification.
- Every action is written to the activity log on the phone.
- Screenshots need your yes each session (or full control).

## Screens

<p>
<img src="docs/screenshots/setup.png" width="180" alt="First setup">
<img src="docs/screenshots/tutorials.png" width="180" alt="Tutorials">
<img src="docs/screenshots/settings.png" width="180" alt="Settings">
<img src="docs/screenshots/lock-recovery.png" width="180" alt="Lock recovery test">
<img src="docs/screenshots/notification.png" width="180" alt="Task finished notification">
<img src="docs/screenshots/password.png" width="180" alt="Password page your AI app opens">
</p>

Pictures are from the app on an Android 14 emulator. Your phone's settings screens can look different.

## How it works

```
AI client ──HTTPS──▶ Cloudflare Quick Tunnel ──▶ cloudflared (bundled)
                                                     │ 127.0.0.1 only
                                          OAuth 2.1 + MCP server (:core)
                                                     │
                          Accessibility service · storage · Alpine Linux
```

- **Transport:** Streamable HTTP in JSON-only mode (`GET /mcp` is 405), because Quick Tunnels [do not carry SSE](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/do-more-with-tunnels/trycloudflare/).
- **Sign-in:** OAuth 2.1 with dynamic client registration and PKCE, approved with your password; or a bearer token for clients that set headers.
- **Server:** plain Kotlin in `core/`, with no Android code, so it can be tested on any computer.

## Security

The server listens only on the phone's loopback address. Every `/mcp` request needs a token; only digests of OAuth tokens and client secrets are stored; passwords are hashed with PBKDF2. Screen reading never returns or types into password fields, Phone Use's own screens cannot be read or pressed, and requests are rate limited.

**Anyone who has both your address and your password can control the phone.** Use a strong password and Stop the session when you finish.

Text read from the screen reaches your AI, and could try to give it instructions. Watch tasks that touch content you do not trust.

## Limitations

- **The address is temporary.** A free Quick Tunnel gets a new one each time it restarts. Delete the old connector, add the new one, test. About a minute.
- It needs Android's Accessibility service and an ongoing session, and Android or a battery manager can stop it.
- The approval check reads button labels, so it can miss some, and it does not cover commands run in Linux. You can also switch it off.
- Without root, other apps' private data and protected system parts stay closed.
- Screenshots need Android 11 or later.
- Not on Google Play, so Android may warn you. Keep Play Protect on.

## Questions

**Is it free?** The app and tunnel are. Your AI app may need a paid plan (see the table).

**Does my data go through your server?** There is no Phone Use server. Traffic goes from your AI provider through Cloudflare's tunnel to your phone, and what the AI reads is handled under that provider's policy.

**The connector stopped working.** The address probably changed. See Limitations.

## What is tested

Every release is built by GitHub Actions and run on Android 10, 14 and 15 emulators: setup, the sign-in flow over a real tunnel, screen actions, approvals, lock and resume, full control and Linux. Results are in the `ci-evidence-29`, `-34` and `-35` branches.

**Not tested:** a physical phone by the automated tests; Claude or ChatGPT with real accounts; fingerprint or face unlock; Android 11–13 and 16; spoken alerts.

## Build

```sh
CLOUDFLARED_VERSION=2026.12.2 bash ci/build-cloudflared.sh   # needs Go and the Android NDK
python3 ci/fetch-linux.py
./gradlew :core:check :app:assembleDebug
```

[Signing](docs/SIGNING.md) · [Specification](docs/SPEC.md) · [Status](continue.md) · [Changelog](CHANGELOG.md)

## Contributing

Bug reports and pull requests are welcome, especially reports from real phones. Server logic lives in `core/` (tested by `core/src/test`), Android code in `app/`. Do not add anything that widens access without a control the owner can see.

MIT licence. Bundled programs and their licences: [THIRD_PARTY](docs/THIRD_PARTY.md).

---

Made by [Carlos Peter](https://github.com/CarlosPeterDev). If it is useful to you, a ⭐ helps others find it.
