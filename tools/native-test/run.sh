#!/usr/bin/env bash
set -euo pipefail
testdir=$(cd "$(dirname "$0")" && pwd)
jni=$(cd "$1/ZalithLauncher/src/main/jni" && pwd)
JAVA_HOME=${JAVA_HOME:?Set JAVA_HOME to JDK17}
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
vulkanflags=()
if [[ ! -e /usr/include/vulkan/vulkan_core.h ]]; then
  ndk=${ANDROID_NDK_HOME:-${ANDROID_HOME:?Set ANDROID_HOME or ANDROID_NDK_HOME}/ndk/25.2.9519653}
  mkdir -p "$out/headers"
  ln -s "$ndk/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include/vulkan" "$out/headers/vulkan"
  vulkanflags=(-I"$out/headers")
fi
cc -std=gnu11 -shared -fPIC -I"$testdir" "${vulkanflags[@]}" "$testdir/mock-pojav.c" -ldl -o "$out/libpojavexec.so"
cc -std=gnu11 -Wno-error=incompatible-pointer-types -D_GNU_SOURCE -I"$testdir" -I"$jni" -I"$jni/sdl3/include" "${vulkanflags[@]}" -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" "$jni/sdl3/"*.c "$testdir/bridge-test.c" -ldl -lm -pthread -o "$out/test"
LD_LIBRARY_PATH="$out:${LD_LIBRARY_PATH:-}" "$out/test"
