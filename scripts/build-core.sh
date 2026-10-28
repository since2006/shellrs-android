#!/bin/sh
# Builds the ShellRS core from a checkout of shell-rs and puts it where the
# :core module looks for it, none of which is committed:
#
#   core/src/main/jniLibs/<abi>/libshellrs_mobile.so  the library (arm64-v8a, x86_64)
#   core/src/main/kotlin/com/shellrs/core/            its Kotlin interface and Tls.kt
#   core/host/libshellrs_mobile.dylib (.so on Linux)  a build for this computer,
#                                                     which the JVM unit tests load
#
# Then writes the list of open-source licenses again (app/src/main/assets/
# licenses.json, committed: a change in the core's dependencies shows in its
# diff).
#
#   SHELLRS_DIR       the shell-rs checkout, ../shell-rs unless set
#   ANDROID_NDK_HOME  the NDK (r28 or later), the newest in the Android SDK unless set
#
# core/core-revision names the shell-rs commit this app goes with. A checkout
# at another commit, or with changes to its crates, is built all the same,
# with a warning.
#
# Needs what shell-rs's scripts/build-android.sh needs: `cargo install
# cargo-ndk` and `rustup target add aarch64-linux-android x86_64-linux-android`.
set -eu
cd "$(dirname "$0")/.."
module="$PWD/core"
shellrs=$(cd "${SHELLRS_DIR:-../shell-rs}" && pwd)

revision=$(git -C "$shellrs" rev-parse HEAD)
expected=$(cat "$module/core-revision")
if [ "$revision" != "$expected" ]; then
    echo "warning: shell-rs is at $revision; this app goes with $expected" >&2
fi
if [ -n "$(git -C "$shellrs" status --porcelain -- crates Cargo.lock)" ]; then
    echo "warning: shell-rs has changes not committed" >&2
fi

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
    ANDROID_NDK_HOME=$(ls -d "$sdk"/ndk/* 2>/dev/null | sort -V | tail -n 1)
    [ -n "$ANDROID_NDK_HOME" ] || { echo "error: no NDK in $sdk/ndk; set ANDROID_NDK_HOME" >&2; exit 1; }
    export ANDROID_NDK_HOME
fi

ANDROID_PLATFORM=26 "$shellrs/scripts/build-android.sh"

built="$shellrs/target/mobile/android"
rm -rf "$module/src/main/jniLibs" "$module/src/main/kotlin" "$module/host"
mkdir -p "$module/src/main" "$module/host"
cp -R "$built/jniLibs" "$module/src/main/"
cp -R "$built/kotlin" "$module/src/main/"
case "$(uname)" in
    Darwin) cp "$shellrs/target/debug/libshellrs_mobile.dylib" "$module/host/" ;;
    *) cp "$shellrs/target/debug/libshellrs_mobile.so" "$module/host/" ;;
esac
echo "The core is in $module"

# The licenses of what the core links, for 设置 › 开源许可.
SHELLRS_DIR="$shellrs" python3 scripts/licenses.py
