# Contributing

Thanks for helping. Please open an issue before large changes.

- Run `./gradlew :core:test :app:lintDebug` before a pull request. Core logic belongs in `:core` with a unit test.
- Security rules are not negotiable: permission checks live in the execution layer (`Agent`), *Never* beats everything, no tool may run free-form commands, text from the screen, files or messages is untrusted data.
- Do not claim a feature works on devices you have not tried it on; say what you tested.
- Never commit keys, keystores or tokens.
- Follow the [Code of Conduct](CODE_OF_CONDUCT.md). Contributions are licensed under MIT.
