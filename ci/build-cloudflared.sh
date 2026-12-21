#!/usr/bin/env bash
# Builds cloudflared for Android from its pinned source (Apache-2.0). The official Linux binary cannot
# resolve names on Android, so it is compiled against Android's own C library with the NDK.
set -euo pipefail
VERSION="${CLOUDFLARED_VERSION:?}"
OUT="$PWD/app/src/main/jniLibs"
NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:?}}"
TOOLS="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
work="$(mktemp -d)"
git clone -q --depth 1 --branch "$VERSION" https://github.com/cloudflare/cloudflared "$work/src"
cd "$work/src"
build() { # abi goarch compiler
  mkdir -p "$OUT/$1"
  GOOS=android GOARCH="$2" GOARM=7 CGO_ENABLED=1 CC="$TOOLS/$3" go build -trimpath \
    -ldflags "-s -w -X main.Version=$VERSION -extldflags=-Wl,-z,max-page-size=16384" \
    -o "$OUT/$1/libcloudflared.so" ./cmd/cloudflared
  ls -l "$OUT/$1/libcloudflared.so"
}
build arm64-v8a arm64 aarch64-linux-android29-clang
build armeabi-v7a arm armv7a-linux-androideabi29-clang
build x86_64 amd64 x86_64-linux-android29-clang
