# Wireless debugging: how it connects, what was wrong, what cannot be fixed

## How it works now
`adb/AdbLink.kt` talks to this phone's own `adbd`. While a session runs (`BridgeService`, already a foreground
service), `core/LinkKeeper.kt` keeps one connection ready. It reacts to Android's advertisement
(`_adb-tls-connect._tcp`), the Wireless debugging switch and Wi-Fi changes. Pairing uses `_adb-tls-pairing._tcp`.

| State | Meaning | What wakes it |
|---|---|---|
| DISABLED | Not allowed, switch off, or no session | the owner, the switch |
| NETWORK_UNAVAILABLE | Switch off and no Wi-Fi | Wi-Fi |
| PERMISSION_REQUIRED | Not paired | pairing |
| DISCOVERING / CONNECTING | Looking, then connecting | |
| CONNECTED | Socket open; checked every 60 s without sending anything | |
| RETRY_WAIT | 2, 4, 8 … 128 s; stops after 8 failures | the advertisement, switch or Wi-Fi |
| AUTHENTICATION_FAILED | Android rejected the key | pairing again |

No wake lock, no alarm, no heartbeat command. The background manager never scans ports.

## Root causes found (2.5.0)
| Observation | Cause | Kind |
|---|---|---|
| Nothing connected until the AI asked | No manager: every command discovered (up to 8 s), connected and disconnected | App |
| Slow, busy failures | A failed connect scanned ports 30000-65535 on loopback and each own address | App |
| Pairing could be lost silently | `AdbIdentity.load` replaced the saved key after any read error | App |
| `packages` SecurityException for user 10 | `pm list packages -3` asked for every user, including a work profile | App |
| Missing and forbidden looked alike | One `adb_failed` for all; search skipped unreadable folders silently | App |
| `adb_shell: permission_required` while fixed queries work | They are separate switches; the message did not say which was off | By design, unclear text |
| "paired, but Wireless debugging is off" | Android switches it off after a restart or Wi-Fi change | Android |
| Private app data refused | The shell user cannot read `/data/data`; only shared storage is offered | Android |
| Unknown operation refused | The tool only accepts the operations it lists | By design |

## Capabilities needed
- Fixed queries (`adb`): Full control, "Let the AI use Wireless debugging", paired, switch on.
- `shell`: the same, plus "Free shell commands" and approval per the owner's rules.
- Virtual display: "Let the AI use", paired, Android 12+.

## Limits that code cannot remove
- Apps cannot switch Wireless debugging on. Android turns it off after a restart and may after a network change.
- Android may not advertise the port (seen on the owner's tablet). Test connection, or any command, still finds
  it by searching this phone's ports; the background manager does not.
- A force stop, or an OEM battery manager killing the app, ends the session until it restarts.
- The 60 s check is not exact: Android may delay it in Doze.

## Storage
The release APK (2.5.0, 56.5 MB) holds, compressed: arm64 libraries 14.3 MB, 32-bit ARM libraries 14.0 MB, DEX
25.8 MB (code shrinking is off), the rest about 2.4 MB. `libcloudflared.so` is the largest native file (26 MB
unpacked); Alpine is 4 MB. The app ships **no** Python or GCC: they appear in the sandbox only when installed with
`apk add` / `pip` inside it. Nothing is removed for you; `pip cache purge` and `apk cache clean` free the caches.
`get_capabilities` with `format=json` now reports each part (`phone_use_storage`).

## Not verified
No physical device. CPU and battery use have not been measured. The connection manager's scenarios are covered
by simulated tests (`core/src/test/kotlin/LinkTest.kt`), not by a real phone.

## Device checklist (Android 14)
1. Start a session with Wireless debugging off, then switch it on: status shows CONNECTED.
2. Turn Wi-Fi off and on, switch Wireless debugging on again: reconnects without pairing.
3. Change networks. 4. Switch it off by hand: DISABLED, no retries in the log.
5. Leave the app in the background for an hour, then run `adb` `packages`.
6. `adb shell am kill dev.carlospeter.phoneuse`, wait, check the session and state.
7. Forget Phone Use in Android's paired devices: AUTHENTICATION_FAILED, no loop.
8. Battery: `adb shell dumpsys batterystats dev.carlospeter.phoneuse` before and after.
