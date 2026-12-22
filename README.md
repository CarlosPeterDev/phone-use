# Phone Use

Let an AI client you already use operate your own Android phone, within what you allow. Phone Use is an MCP server that runs on the phone itself: no computer, no Termux, no domain, no API key.

<p><img src="docs/screenshots/ready.png" width="190" alt="Home"> <img src="docs/screenshots/connect.png" width="190" alt="Connect"> <img src="docs/screenshots/activity.png" width="190" alt="Activity log"> <img src="docs/screenshots/notification.png" width="190" alt="Task finished notification"></p>

Screenshots are from the app running on an Android 14 emulator.

## Real limitations

- **The address is not permanent.** A free Cloudflare Quick Tunnel gets a new hostname whenever it restarts. Delete the old connector in your AI app, add the new one and test it. This takes about a minute and is expected.
- It needs Android's Accessibility service and a visible, ongoing session, and Android can stop it.
- Screenshots are allowed per session (always, with full control) and need Android 11 or later.
- Sending, paying, deleting, installing and similar actions ask you on the phone first (you can switch this off). The check reads button labels, so it can miss some, and it does not cover commands run in Linux.
- Your AI client must support custom remote MCP connectors. Not every plan, app or voice mode does.
- Not on Google Play, so Android may warn you. Keep Play Protect on.

## Install

1. Download `PhoneUse-<version>.apk` from [Releases](https://github.com/CarlosPeterDev/phone-use/releases) and check its SHA-256 against `SHA256SUMS.txt`.
2. Set a connection password (8 characters or more).
3. Turn on screen control in Accessibility settings. If the switch is greyed out: App info, ⋮, **Allow restricted settings**.
4. Allow notifications, and optionally the battery exemption.
5. Start a session, copy the address ending in `/mcp`, add it as a custom connector in your AI client and type the password.

Android 10 or later, ARM phones and tablets.

## How it works

```
AI client ──HTTPS──▶ Cloudflare Quick Tunnel ──▶ cloudflared (bundled)
                                                     │ 127.0.0.1 only
                                          OAuth 2.1 + MCP server (:core)
                                                     │
                          Accessibility service · storage · Alpine Linux
```

- **Transport:** Streamable HTTP in JSON-only mode (`GET /mcp` is 405), because Quick Tunnels [do not carry SSE](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/do-more-with-tunnels/trycloudflare/).
- **Auth:** OAuth 2.1 with dynamic registration and PKCE, approved with your password; or a bearer token for clients that set headers. See the [MCP specification](https://modelcontextprotocol.io/specification/2025-06-18/basic/transports).
- **One tool, `phone`,** with an `action` argument, so a client that asks permission per tool asks once: screen reading and gestures, text editing, waits, apps, links, settings, notifications, volume, brightness, sequences, lock, and a task report.
- **Lock and resume:** it can lock the phone, ask you to unlock with Android's own lock screen, and then continue. It never sees or types your PIN.
- **Full control** (off by default, one switch): all files (search, read, write, move, copy, delete, open), install or uninstall apps through Android's screens, and an Alpine Linux with your storage at `/sdcard`, where `phone '{"action":"get_screen"}'` drives the phone from scripts.
- **No root:** other apps' private data and protected system parts stay closed.
- **When a task ends** you get a notification with sound, and optionally a spoken "Task finished".

## Security

The server listens on the phone's loopback address only. Every `/mcp` request needs a token; only digests of OAuth tokens and client secrets are stored; passwords are hashed with PBKDF2. Screen reading never returns or types into password fields, Phone Use's own screens cannot be read or pressed, and requests are rate limited. Anyone who has both your address and your password can control the phone, so treat the password accordingly. Stop ends access at once.

Text read from the screen reaches your AI client, and could try to give it instructions. Watch tasks that touch untrusted content.

## Build

```
CLOUDFLARED_VERSION=2026.12.2 bash ci/build-cloudflared.sh   # needs Go and the Android NDK
python3 ci/fetch-linux.py
./gradlew :core:check :app:assembleDebug
```

Signing: [docs/SIGNING.md](docs/SIGNING.md). Specification: [docs/SPEC.md](docs/SPEC.md). Status: [continue.md](continue.md).

## Contributing

Fork, branch, and open a pull request. Server logic lives in `core/` (plain Kotlin, tested by `core/src/test`); Android code lives in `app/`. Do not add a tool that widens access without an owner-visible control.

MIT licence. Bundled programs and their licences: [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md).
