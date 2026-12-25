<div align="center">

<img src="docs/icon.png" width="112" alt="Phone Use app icon">

# Phone Use

### Your AI. Your Android phone. Your rules.

Let the AI app you already use operate your Android phone through one MCP tool — while you stay in control.

<p>
  <a href="https://github.com/CarlosPeterDev/phone-use/releases/latest"><img src="https://img.shields.io/github/v/release/CarlosPeterDev/phone-use?display_name=tag&style=for-the-badge&logo=android&logoColor=white&label=LATEST" alt="Latest release"></a>
  <img src="https://img.shields.io/badge/ANDROID-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10 and newer">
  <a href="LICENSE"><img src="https://img.shields.io/badge/LICENSE-MIT-6478FF?style=for-the-badge" alt="MIT licence"></a>
</p>

<p>⭐ <strong>If you like Phone Use, please consider giving this repository a star!</strong></p>

<p>
  <a href="https://github.com/CarlosPeterDev/phone-use/releases/latest"><strong>⬇ Download APK</strong></a>
  &nbsp;·&nbsp;
  <a href="#quick-start">Quick start</a>
  &nbsp;·&nbsp;
  <a href="#connect-your-ai">Connect an AI</a>
  &nbsp;·&nbsp;
  <a href="#security--privacy">Security</a>
</p>

<sub>Free and open source · Runs on your phone · No computer, Termux, domain, API key or Phone Use subscription required</sub>

</div>

---

## See Phone Use in action

<div align="center">
  <img src="docs/screenshots/ready.png" width="190" alt="Phone Use home screen showing a ready session">
  <img src="docs/screenshots/connect.png" width="190" alt="Connect screen with the MCP address">
  <img src="docs/screenshots/approval.png" width="190" alt="On-device approval options">
  <img src="docs/screenshots/activity.png" width="190" alt="Activity log">
</div>

> “Open Settings and show me how much storage is left.” Your AI can read the screen, tap, scroll and report back — while you watch.

## Why Phone Use?

Phone Use turns your Android device into a remote tool for the AI assistant you already use.

- **One MCP tool:** your AI interacts through a single `phone` tool.
- **Real device interaction:** read screens, tap, swipe, type and open apps.
- **Optional virtual screen:** with Wireless debugging (Android 12+), the AI works on a second screen while you use your phone. Watch it in a floating window you can resize or hide.
- **Optional full control:** work with files, install apps through Android's own screens and use a bundled Alpine Linux environment.
- **On-device control:** start, pause or stop a session from your phone.
- **Open source:** MIT licensed, with builds published through GitHub Actions.

## Quick start

1. Download the latest `PhoneUse-<version>.apk` from [GitHub Releases](https://github.com/CarlosPeterDev/phone-use/releases/latest). You can verify it with `SHA256SUMS.txt`.
2. Install the APK and create a connection password (at least 8 characters).
3. Open Android **Accessibility settings** and enable **Phone Use** screen control. If Android blocks the switch, open App info → ⋮ → **Allow restricted settings**.
4. Allow notifications. The battery exemption is optional but can help some devices keep a session running.
5. Return to Phone Use and tap **Start session**.
6. Open **Connect**, copy the address ending in `/mcp`, and add it to your AI client below.

The app includes illustrated, step-by-step tutorials. Requires Android 10 or later on an ARM phone or tablet.

## Connect your AI

Each provider has its own availability rules. The information below was checked on 22 December 2026 and may change.

| AI client | Where to add the connector | Availability |
|:--|:--|:--|
| **Claude** | [Connectors](https://claude.ai/customize/connectors) → **+** → Add custom connector | Website or phone app (beta). All plans; Free allows one |
| **ChatGPT** | [Plugins](https://chatgpt.com/plugins) → **+** → Add custom MCP server | **Website only.** May work on Free; OpenAI lists paid plans |
| **Gemini** | [Connected Apps](https://gemini.google.com/apps) → Custom apps → Add | **Website only.** Personal account, 18+, US, History on, English |

### What to choose

Start a session first, and copy the address ending in `/mcp`. All three sign in with your Phone Use password.

**Claude** (claude.ai, desktop, or the Claude phone app, where adding is in beta)

1. Open [Connectors](https://claude.ai/customize/connectors) → **Add custom connector**.
2. **MCP server URL:** your address.
3. **Authentication:** `Sign in now`.
4. **OAuth client:** `Register automatically`. Do not choose `Claude's published identity` (the app does not support it) or `No sign-in`.
5. Leave the advanced settings as they are → **Add** → type your password.

**ChatGPT** (website only, not the ChatGPT app)

It may work on a free account. OpenAI's own pages list paid plans, so yours may not offer it. If **Add custom MCP server** is missing, turn on Developer mode in Settings → Security and sign-in.

1. Open [Plugins](https://chatgpt.com/plugins) → **+** → **Add custom MCP server**.
2. **Name:** Phone Use. **Server URL:** your address.
3. **Authentication:** `OAuth`, not `No authentication`. Leave client ID and secret empty; if asked how to register, choose Dynamic Client Registration (DCR).
4. Accept the risk notice → **Create as a plugin** → install it → type your password.

**Gemini** (website only; then usable in the phone app)

1. Open [Connected Apps](https://gemini.google.com/apps) → **Custom apps** → **Add a custom app**.
2. Paste your address.
3. Do **not** open **Show more** or enter any client ID or secret.
4. **Next** → type your password.

**Compatibility status:** Gemini has been linked by a person using this app. Claude and ChatGPT support follows their documentation but has not yet been tested with real accounts. [Share your experience](https://github.com/CarlosPeterDev/phone-use/issues).

Other MCP clients may also connect if they support remote Streamable HTTP servers with OAuth or a bearer-token header.

## When you need a new connector

The free tunnel address is temporary. When it changes, the old connector stops working for good.

| What happened | New connector? |
|:--|:--|
| You pressed **Stop**, then **Start** | **Yes** |
| The app was killed: swiped away on some phones, force stopped, battery saver, low memory | **Yes** |
| Phone restarted, switched off or battery died (the session does not start by itself) | **Yes** |
| Phone Use updated or reinstalled (reinstalling also removes your password) | **Yes** |
| The tunnel program stopped, or Cloudflare dropped the tunnel | **Yes** |
| Internet lost, or Wi-Fi ↔ mobile data | Usually no: it reconnects by itself. If **Test connection** still fails with internet back, Stop, Start and add it again |
| Screen off or phone locked | No, unless the battery saver closes the app |
| **Pause**, or screen control switched off by Android | No: resume, or switch it on again |

**To add it again:** open Phone Use → Start session → copy the new address → delete the old connector in your AI app → add a new one → Test connection.

The app warns you when it gets a new address, but after a force stop you may get no warning, so open it and check. The internet-loss behaviour comes from how the tunnel program works and has not been tested on a real phone. Battery exemption makes unwanted stops less likely.

## What it can do

Your AI sees one tool named `phone` with an `action` argument.

| Capability | Available actions |
|:--|:--|
| **See** | `get_screen`, `screenshot`, `get_element_details`, `get_foreground_app`, `get_device_state` |
| **Touch** | `tap`, `double_tap`, `long_press`, `swipe`, `scroll`, `drag_drop`, `draw_path`, `multi_touch`, `press_key` |
| **Text** | `type`, `append_text`, `clear_text`, `select_text`, `clipboard`, `get_clipboard` |
| **Wait** | `wait`, `wait_for_element`, `wait_for_text`, `wait_for_screen_change`, `wait_for_app` |
| **Apps** | `apps`, `open_app`, `app_info`, `open_app_settings`, `open_url`, `share_content` |
| **Phone** | `settings`, `open_quick_settings`, `open_notification_shade`, `volume_control`, `brightness_control` |
| **Notifications** | `get_notifications`, `notification_action` |
| **Files · optional full control** | `list_files`, `find_files`, `read_file`, `write_file`, `make_folder`, `move`, `copy`, `delete`, `open_file` |
| **Advanced · optional full control** | `install_app`, `uninstall_app`, `linux`, `job` |
| **Session** | `get_capabilities`, `get_task_status`, `log`, `request_access`, `lock_device`, `unlock_device` |

### Optional full control

Full control is a separate switch and is **off by default**. When enabled, it adds file operations, app installation through Android's own screens and an Alpine Linux environment with access to your shared storage.

For example, a command inside Linux can call the phone tool:

```sh
phone '{"action":"get_screen"}'
```

### Lock and resume

The AI can lock the phone. When it needs the screen again, you unlock it using Android's own lock screen and the task can continue. Phone Use never sees, stores or types your PIN.

### Task completion

When a task ends, Phone Use can send a notification with sound and optionally speak “Task finished”.

## You stay in charge

<div align="center">
  <img src="docs/screenshots/approval.png" width="230" alt="Approval prompt with Allow once, Always allow and Deny">
</div>

- Sensitive actions such as sending, paying, deleting and installing can show **Allow once**, **Always allow** or **Deny** on your phone.
- You can review and revoke saved **Always allow** rules in Settings.
- **Pause** and **Stop** are available from the app or its notification.
- Actions are recorded in the on-device activity log.
- Screenshots are off until you allow them, and stay allowed until you switch them off.

## More screens

<div align="center">
  <img src="docs/screenshots/setup.png" width="155" alt="Initial setup">
  <img src="docs/screenshots/tutorials.png" width="155" alt="Tutorials">
  <img src="docs/screenshots/settings.png" width="155" alt="Settings">
  <img src="docs/screenshots/lock-recovery.png" width="155" alt="Lock recovery">
  <img src="docs/screenshots/notification.png" width="155" alt="Task finished notification">
  <img src="docs/screenshots/password.png" width="155" alt="Password page">
</div>

<sub>Images are from the app running on an Android 14 emulator. Android settings screens may differ by device.</sub>

## How it works

<div align="center">

```text
       Your AI client
             │
          HTTPS
             ▼
   Cloudflare Quick Tunnel
             │
       cloudflared
             │
      127.0.0.1 only
             ▼
     OAuth 2.1 + MCP
          server
             │
      ┌──────┼───────────┐
      ▼      ▼           ▼
 Accessibility  Storage  Alpine Linux
      │
      ▼
 Android device
```

</div>

- **Transport:** Streamable HTTP in JSON-only mode (`GET /mcp` returns 405), because Quick Tunnels [do not carry SSE](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/do-more-with-tunnels/trycloudflare/).
- **Authentication:** OAuth 2.1 with dynamic client registration and PKCE, approved using your password; bearer-token authentication is also available for clients that support custom headers.
- **Server:** plain Kotlin in `core/`, without Android dependencies, so it can be tested on a computer.

## Security & privacy

- The server listens only on the phone's loopback address.
- Every `/mcp` request requires a token.
- Only digests of OAuth tokens and client secrets are stored; passwords are hashed with PBKDF2.
- Screen reading does not return or type into password fields.
- Phone Use's own screens cannot be read or pressed through its screen-control service.
- Requests are rate limited.

**Important:** anyone who has both your temporary tunnel address and your connection password can control the phone. Use a strong password and stop the session when you finish.

Text read from the screen is sent to your AI provider. Untrusted on-screen content could try to influence the AI, so supervise tasks involving content you do not trust.

## Limitations

- **Temporary address:** a free Quick Tunnel gets a new address after it restarts. See [when you need a new connector](#when-you-need-a-new-connector).
- **No uptime guarantee:** the free Cloudflare tunnel can be slow or unavailable, and some work or public networks block it.
- **Background operation:** Android Accessibility and an active session are required. Android or a device battery manager may stop the service.
- **Approval checks:** the approval system uses button-label heuristics. It can miss some actions and does not cover commands executed inside Linux. It can also be switched off.
- **Android sandbox:** without root, other apps' private data and protected system areas remain inaccessible.
- **Screenshots:** require Android 11 or later.
- **Distribution:** Phone Use is not on Google Play, so Android may show a warning. Keep Play Protect enabled.

## FAQ

**Is Phone Use free?**  
The app and tunnel are free. Your AI provider may require a paid plan; see the compatibility table above.

**Does my data go through a Phone Use server?**  
No. There is no Phone Use server. Traffic goes from your AI provider through Cloudflare's tunnel to your phone. Content read by the AI is handled under that provider's policies.

**My connector stopped working. What should I check?**  
The Quick Tunnel address may have changed. Start a session, copy the new address from Connect, update the connector in your AI client and test it.

## Testing

Every release is built by GitHub Actions and tested on Android 10, 14 and 15 emulators. Coverage includes setup, sign-in over a real tunnel, screen actions, approvals, lock and resume, full control and Linux.

Test evidence is available in the `ci-evidence-29`, `ci-evidence-34` and `ci-evidence-35` branches.


## Build from source

```sh
CLOUDFLARED_VERSION=2026.12.2 bash ci/build-cloudflared.sh   # needs Go and the Android NDK
python3 ci/fetch-linux.py
./gradlew :core:check :app:assembleDebug
```

## Project links

| Resource | |
|:--|:--|
| Signing guide | [docs/SIGNING.md](docs/SIGNING.md) |
| Specification | [docs/SPEC.md](docs/SPEC.md) |
| Engineering status | [continue.md](continue.md) |
| Changelog | [CHANGELOG.md](CHANGELOG.md) |
| Third-party licences | [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md) |
| Issues & feedback | [GitHub Issues](https://github.com/CarlosPeterDev/phone-use/issues) |

## Contributing

Bug reports and pull requests are welcome, especially reports from real devices. Server logic lives in `core/` and Android code lives in `app/`. Please do not add anything that widens access without a control the device owner can see.

MIT licence. Bundled programs and their licences: [THIRD_PARTY](docs/THIRD_PARTY.md).

---

<div align="center">

Made with care by [Carlos Peter](https://github.com/CarlosPeterDev).


</div>
