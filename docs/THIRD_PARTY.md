# Third-party software

Please verify against each project's current licence before redistributing.

| Library | Use | Licence |
|---|---|---|
| libadb-android (MuntashirAkon) | Wireless debugging pairing and shell | Apache-2.0 (also offered under GPL-3.0; PhoneUse uses it under Apache-2.0) |
| spake2-java (transitive) | Pairing key exchange | LGPL-3.0, used as an unmodified library |
| Conscrypt | TLS for ADB | Apache-2.0 |
| Bouncy Castle | Certificates | Bouncy Castle (MIT-style) |
| AndroidX, Jetpack Compose, Material 3, WorkManager | UI and scheduling | Apache-2.0 |
| kotlinx.coroutines, Kotlin | Runtime | Apache-2.0 |

The virtual display helper follows the architecture of Vision OS; no code was copied.

- Google LiteRT-LM (`com.google.ai.edge.litertlm:litertlm-android` 0.12.0), Apache-2.0: runs downloaded models on the phone.
