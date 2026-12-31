# Changelog

## 2.7.1

What's new:
- A small privacy release, with nothing new to learn.

Fixed:
- A one-time code is hidden from the AI in the notification shade also when the digits are on a separate line from the words.

## 2.7.0

What's new:
- The AI can press a control by the words on it, and scroll until it finds one, with fewer screen readings.
- Icon buttons without a label now show their name to the AI, and more screen states (disabled, selected, focused).
- The capability report says whether Android may stop Phone Use to save battery.

Fixed:
- A swipe too small to be a swipe now asks like a press, and so do sideways swipes that start on a risky control.
- Linux commands that delete in phone storage follow your rule for deleting.
- On the virtual display, the AI can no longer type into a focused password field.
- Submitting an e-mail or delivery address is asked about; approval cards show the end of long commands and messages.
- A control that changed since the AI saw it is no longer pressed by its old number.
- Taps and waits no longer renumber the screen elements behind the AI's back.
- Opening an app no longer guesses between similar names, and says so when the app did not come to the front.
- The Home screen stops showing a public address as reachable after it stops answering.
- One-time codes are also hidden when the notification shade is read.

## 2.6.0

What's new:
- Phone Use connects as soon as Wireless debugging is on, without waiting for the AI or a session, and reconnects by itself.
- The Wireless debugging screen shows the state of the connection.
- The AI's capability report names the switch that is off and shows Phone Use's storage part by part.

Fixed:
- A saved pairing key is no longer replaced when it cannot be read for a moment.
- Listing installed apps works on phones with a work profile or a second user.
- A missing file, a forbidden one and a lost connection are now reported differently.
- Switching Wireless debugging off for the AI also stops a command that is running.

## 2.5.0

What's new:
- Free ADB shell commands over Wireless debugging, for what no other action can do. Off until you switch it on, and you approve commands on the phone.
- Long commands run as jobs with status, output, time limit and Stop.
- A structured report of what this phone can do right now, for the AI.
- Diagnostics can be copied as a report with secrets removed.
- Folders you pick yourself, including an SD card or a cloud app, that the AI can work in.
- A Phone status screen showing what works right now, and a side bar layout on tablets.
- The AI can cancel a call, follow a command's output as it arrives, and see which command was interrupted if the app was stopped.

Fixed:
- The update screen shows only What's New and Fixed, not the whole release description.
- A downloaded update is no longer deleted when a newer download starts and fails.
- Replacing a file and copying files or folders can no longer leave half a file behind.
- Passwords, tokens and tunnel addresses are removed from the app's log.

## 2.4.0

What's new:
- The tool is now called "Phone Use". It reports whether the screen changed, keeps the plan of a longer task, and stops a touch aimed at a screen that changed under it.
- Optional Wireless debugging: a virtual display the AI can work on while you use your phone, and fixed file and app queries.
- Several taps and swipes in one step, each with its own wait, for easy and known controls.
- Approvals can be set to Allow, Ask or Never for each kind of action.
- A floating window shows the virtual screen over your other apps while the AI uses it, even with Phone Use closed. Watch it, touch it, or close the window while the AI carries on.
- You can use the virtual screen yourself: open apps on it, touch it and type.
- Choose whether the AI picks the screen, works only on the virtual one, or only on yours.
- A simpler layout with three tabs, grouped settings with search, and one Permissions page.
- Dark, light or follow-the-phone theme, and the app's screens in Arabic.
- Help & Guides is in Settings.
- The floating window has bigger and smaller buttons (only your view changes, not what the AI sees) and remembers the size. Hide it and the AI keeps working; the notification brings it back.
- Several apps on the virtual screen: the AI is told what is open and switches between them, and your window has an Apps button.
- Wireless debugging is a four-step checklist with a picture guide, and shows the phone's own address.
- Home has a Recommended permissions button; the intro and the Permissions page say why each one is needed.
- A "help" action for the AI, returned also when a request is not understood.
- A guide for using ChatGPT through Composio (not yet tested).
- Update checks each time the app is opened; What's New shows the full release description with pictures.

Fixed:
- "Task finished" is now spoken: the voice alert is on unless you switch it off, is said again when the AI reports the end, and has a "Hear it now" test.
- The screenshot permission stays on until you switch it off, instead of ending with the session.
- Wireless debugging connects when Android does not announce its port: the app finds it on the phone.
- Back returns to the page you came from.
- Pairing and connecting also try every port at the phone's own address when the usual way fails.
- Opening an app closes an assistant overlay that keeps the screen.
- A virtual screen with no readable controls now returns a picture and says to tap by position.
- "Another action is still running" waits longer before giving up.
- Commands sent over Wireless debugging no longer hang until they time out.
- If the virtual display's helper cannot start, the message now says why.

## 2.3.1

What's new:
- Before updating, the app shows what is new and what was fixed, including versions you skipped.
- The guides say where to add each app: Claude on the website or phone app, ChatGPT and Gemini on the website only.

Fixed:
- ChatGPT guidance no longer says a paid plan is always needed, and explains Developer mode.

## 2.3.0

What's new:
- Approvals offer Allow once, Always allow and Deny; Always allow can be taken back in Settings.
- Guides for Claude, ChatGPT and Gemini, and when a new connector is needed.
- Tutorials with pictures.

Fixed:
- Permissions already granted show "Allowed" instead of a button.
- The password is typed once, with a show button, in the app and on the sign-in page.
- Pause now also drops a task held for unlock.

## 2.2.0

What's new:
- 33 new actions in the single `phone` tool: gestures, text editing, waits, app and device information, notifications,
  sharing, volume, brightness, sequences.
- Lock the phone; when it is locked, ask the owner to unlock, then resume the held task.
- Lock recovery tutorial and test.

Fixed:
- Tested on Android 10, 14 and 15 emulators.

## 2.1.0

- One `phone` tool instead of many.
- Full control: all files, app install and uninstall, a built-in Alpine Linux connected to storage and to the phone controls.
- Floating Stop button removed (stop from the notification or the app).
- Connector icon.

## 2.0.0 (beta)

Complete rewrite. Phone Use is now an MCP bridge for your own AI client instead of an agent with API keys. The earlier app is on the `legacy-backup` branch.
