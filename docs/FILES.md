# Files and storage

Off by default. **Settings → Files and storage** has three independent switches.

| Option | What it gives | Android mechanism |
|---|---|---|
| Standard storage access | Folders you pick (read/write); photos, videos, audio (read-only) | Storage Access Framework, MediaStore |
| Advanced file management | All shared storage | All files access (Android asks separately; Google Play may refuse it) |
| ADB shell for storage | Fixed commands on `/sdcard`, incl. `Android/data` listings | Wireless debugging pairing |

## Operations
Browse, search (words, type, size, age), file info with SHA-256, compare, duplicates (SHA-256 among equal sizes), storage report (by type, folder, largest), create folder, rename, copy, move, batch move, batch organise by type or month, batch rename, zip backup and extract, trash, restore, empty trash, operation history.

## Safety
- Nothing is overwritten; name clashes get " (2)".
- Copies go to a temporary name, are compared by SHA-256, then renamed; moves delete the source only after that. Moves are checked afterwards.
- "Delete" moves to `.phoneuse-trash` on the same storage; space is freed only by *Empty trash*, which asks first. Only empty folders are removed.
- Batches and permanent deletion show every file before running, in every profile. A file that changed after the preview is skipped.
- Interrupted operations are marked at start-up and half-written files removed; originals are intact.
- Large walks stop at 20,000 files and say so. Stop cancels work in progress.
- File names and contents are untrusted data. Contents are sent to an online model only after a "send file contents" approval; after contents go to an on-device model, no online model continues that task.

## Permission modes
Strict asks before every change and every ADB command, allows read-only inspection. Balanced allows plain non-destructive changes, asks for deletion, file contents, ADB and app data. Autonomous allows changes inside what you opened up, still asks for deletion, file contents and app data. *Never* beats all. Changes to another app's `Android/data`, `obb` or `media` always ask.

## Android and app sandbox limits
Shared storage, user-accessible app folders under `Android/…` (blocked or limited on Android 11+ without ADB), private app data, caches and protected system data differ. PhoneUse never uses root or `run-as`, and ADB shell does not bypass the sandbox: other apps' private data stays unreachable and the agent says so. App storage shows sizes only, via Usage access.

## ADB
Pair under Display mode. Only built-in command templates run (list, folder sizes, stat, free space, packages, package info, mkdir, copy, move, delete of one file), arguments checked to `/sdcard`, 25-second timeout, exit status checked. ADB deletes are permanent (no trash).

## Tested
Logic: JVM unit tests. Android: emulator API 34 for the app and Files screen start-up only. Everything else on this page is unverified on real devices.
