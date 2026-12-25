# Third-party software in the APK

## Separate programs

Each runs as its own program and is not linked into Phone Use.

- cloudflared, Apache-2.0, built from https://github.com/cloudflare/cloudflared
- PRoot, GPL-2.0, Termux build. Source: https://github.com/termux/proot
- talloc, LGPL-3.0: https://talloc.samba.org
- libandroid-shmem, BSD: https://github.com/termux/libandroid-shmem
- Alpine Linux minimal root filesystem, per-package licences: https://alpinelinux.org

## Libraries linked into the app (Wireless debugging)

- libadb-android (MuntashirAkon), Apache-2.0 or GPL-3.0; used under Apache-2.0: https://github.com/MuntashirAkon/libadb-android
- spake2-java (comes with libadb-android), LGPL-3.0, unmodified: https://github.com/MuntashirAkon/spake2-java
- Conscrypt, Apache-2.0: https://github.com/google/conscrypt
- Bouncy Castle, MIT-style: https://www.bouncycastle.org
