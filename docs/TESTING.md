# Testing

**Automated (every push)**: 49 unit tests in `:core` (providers, selection, fallback, tool validation, permissions, *Never* precedence, state transitions, checkpoints and recovery, untrusted-content wrapping, version comparison, update validation; and for files: browsing, search, verified copy/move, rename, duplicates, trash and restore, batches, zip safety, cancellation, interrupted-operation recovery, ADB command validation, permission enforcement, local-model rule). Android lint. A release build whose signer is verified.

**Emulator (API 34, CI)**: install, onboarding, every settings page screenshot, a task run against a stand-in AI server: open Settings, tap an entry (approval notification posted and approved), verify COMPLETED. Evidence is on the `ci-evidence` branch.

**Not verified, needs real devices**: virtual display and Wireless debugging pairing; real AI providers; SAF, MediaStore and All files access behaviour per Android version and maker; app-storage figures (Usage access); in-app update install; background survival on aggressive battery managers; light theme. The Android storage classes have no automated test of their own; their logic is covered through the shared `Storage` contract with local folders. Private app sandbox access over ADB has **not** been verified and is not claimed.
