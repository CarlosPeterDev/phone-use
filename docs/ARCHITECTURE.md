# Architecture

Modules: `:core` (pure Kotlin, only coroutines), `:device` (Android library), `:app` (Compose UI).

**Agent loop** (`core/Agent.kt`): ask a model → validate each tool call against its schema → plan (what it would really do, to which app) → permission decision → ask the user if needed → check the screen did not change while waiting → run → show the model the result. Repeats until `finish`; stops on limits, three identical failures, pause or cancel.

**Providers** (`Llm.kt`, `Providers.kt`): one client for three request shapes; selection by ability and task tier; fallback never drops needed abilities and keeps history. On-device providers (localhost) are recognised so file contents read for them never go to an online model afterwards.

**Permissions** (`Permissions.kt`): action kinds, profiles, global and per-app *Never*, always-ask apps. Some actions (batches, permanent deletion, other apps' data) always require a yes.

**Tasks** (`Tasks.kt`): status state machine, checkpoint after every action, atomic JSON files. After a restart an in-flight task becomes Paused and the model is told the last action may or may not have happened.

**Files** (`Files.kt`): `Storage` primitives (SAF, MediaStore read-only, All files, composite) under one `FileManager`: verified copy/move, trash, batches with previews, zip, journal. `AdbCommands` builds the only shell commands.

**Device** (`device/`): accessibility service for the real screen; a helper process started over Wireless debugging owns a virtual display (adapted in structure from Vision OS, not copied).

## Decisions
- minSdk 30 (virtual display needs 31, detected at run time); target and compile SDK 36.
- JSON files instead of Room: tasks are few, whole-file atomic writes are simple and inspectable. Room can replace `TaskStore` behind the same API.
- Manual dependency wiring: the graph is tiny, no DI framework needed.
- No third-party HTTP or JSON library: fewer dependencies to audit.
