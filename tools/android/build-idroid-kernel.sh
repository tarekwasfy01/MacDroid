#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
revision=231025678613d2036131341c8e0edf9a8f3a19c0
source_dir="${IDROID_SOURCE:?Set IDROID_SOURCE to a clean iDroid checkout}"
ndk="${ANDROID_NDK:?Set ANDROID_NDK to Android NDK r29}"
build_dir="${MACDROID_KERNEL_BUILD_DIR:-$root/build/idroid-kernel}"
serial=""
if [[ $# -gt 0 ]]; then
    [[ $# -eq 2 && "$1" == "--test-device" && -n "$2" ]] || {
        echo "Usage: $0 [--test-device SERIAL]" >&2
        exit 2
    }
    serial="$2"
fi
[[ "$(git -C "$source_dir" rev-parse HEAD)" == "$revision" ]] || {
    echo "Expected iDroid revision $revision" >&2
    exit 2
}
git -C "$source_dir" diff --quiet && git -C "$source_dir" diff --cached --quiet || {
    echo "iDroid checkout has tracked modifications" >&2
    exit 2
}
cmake -S "$source_dir" -B "$build_dir" -G Ninja \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-33
cmake --build "$build_dir" --parallel "${CMAKE_BUILD_PARALLEL_LEVEL:-4}"
shasum -a 256 "$build_dir/ikernel"
cp "$source_dir/LICENSE" "$build_dir/idroid-LICENSE.txt"
cp "$source_dir/TRADEMARKS.md" "$build_dir/idroid-TRADEMARKS.md"
digest=$(shasum -a 256 "$build_dir/ikernel")
printf '%s\n%s\n' "$revision" "${digest%% *}" > "$build_dir/kernel-manifest.txt"
echo "Native kernel only: $build_dir/ikernel"

if [[ -n "$serial" ]]; then
    adb="${ADB:-adb}"
    case "$(uname -s)" in
        Darwin) host=darwin-x86_64 ;;
        Linux) host=linux-x86_64 ;;
        *) echo "Unsupported NDK host" >&2; exit 2 ;;
    esac
    compiler="$ndk/toolchains/llvm/prebuilt/$host/bin/aarch64-linux-android33-clang++"
    test_binary="$build_dir/fsevents-test"
    (
        cd "$source_dir"
        "$compiler" -std=gnu++20 -O2 -fno-exceptions -fno-rtti \
            -ffunction-sections -fdata-sections -Wl,--gc-sections -Wl,--wrap=sendto \
            -static-libstdc++ tests/host/fseventsidtest.cpp kernel/fsevents.cpp \
            kernel/shm.cpp kernel/counter.cpp kernel/darwin.cpp kernel/log.cpp -o "$test_binary"
    )
    remote="/data/local/tmp/macdroid-fsevents-test-$$"
    cleanup() { "$adb" -s "$serial" shell rm -f "$remote" >/dev/null 2>&1 || true; }
    trap cleanup EXIT
    "$adb" -s "$serial" push "$test_binary" "$remote"
    "$adb" -s "$serial" shell chmod 755 "$remote"
    "$adb" -s "$serial" shell "$remote"
fi
