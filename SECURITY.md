# Security

Report vulnerabilities privately through GitHub's "Report a vulnerability" (Security tab) on this repository. Please do not open a public issue. Expect a first reply within a week.

## Design rules
- API keys are encrypted with an Android Keystore key and sent only to the provider you set up, over HTTPS (plain HTTP only to localhost for a model on the phone). Redirects are not followed.
- Permission checks happen in `Agent`, between the model and the device. *Never* overrides profiles and per-app rules; switching profiles cannot lift it.
- Screen, file, link and message text is untrusted data, wrapped and never able to change permissions. PhoneUse's own screens and Android's permission and installer dialogs are off limits to the agent.
- No root, no Shizuku, no unrestricted shell. Over ADB only fixed command templates with checked arguments run, limited to `/sdcard`.
- Updates are verified against the official signing certificate and installed through Android's installer.
- Clear history and credentials from **Settings → Advanced**.

## Known gaps
See "Known limitations" in the README.
