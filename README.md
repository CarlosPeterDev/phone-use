<div align="center">

<img src="docs/icon.png" width="112" alt="Phone Use app icon">

# Phone Use

### Your AI. Your Android phone. Your rules.

Let the AI app you already use operate your Android phone through one MCP tool — while you stay in control.

<p>
  <a href="https://github.com/CarlosPeterDev/phone-use/releases/latest"><img src="https://img.shields.io/github/v/release/CarlosPeterDev/phone-use?display_name=tag&style=for-the-badge&logo=android&logoColor=white&label=LATEST" alt="Latest release"></a>
  <a href="https://github.com/CarlosPeterDev/phone-use/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/CarlosPeterDev/phone-use/build.yml?style=for-the-badge&logo=githubactions&label=BUILD" alt="Build status"></a>
  <img src="https://img.shields.io/badge/ANDROID-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10 and newer">
  <a href="LICENSE"><img src="https://img.shields.io/badge/LICENSE-MIT-6478FF?style=for-the-badge" alt="MIT licence"></a>
</p>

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
| **Claude** | [Connectors](https://claude.ai/customize/connectors) → **+** → Add custom connector | All plans; Free allows one custom connector |
| **ChatGPT** | [Plugins](https://chatgpt.com/plugins) → **+** → Add custom MCP server | Paid plans, on the web; some plans may be read-only |
| **Gemini** | [Connected Apps](https://gemini.google.com/apps) → Custom apps → Add | Personal account, 18+, US, History on, English |

All three use OAuth with your Phone Use password.

**Compatibility status:** Gemini has been linked by a person using this app. Claude and ChatGPT support follows their documentation but has not yet been tested with real accounts. [Share your experience](https://github.com/CarlosPeterDev/phone-use/issues).

Other MCP clients may also connect if they support remote Streamable HTTP servers with OAuth or a bearer-token header.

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
- Screenshots require your permission for each session, unless full control is enabled.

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

- **Temporary address:** a free Quick Tunnel gets a new address after it restarts. Remove the old connector, add the new address and test the connection. This usually takes about a minute.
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

**Not yet tested:** automated tests on a physical phone; Claude or ChatGPT with real accounts; fingerprint or face unlock; Android 11–13 and 16; spoken alerts.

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

If Phone Use is useful to you, consider giving the repository a ⭐.

</div>
