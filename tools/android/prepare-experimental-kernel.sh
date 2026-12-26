#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail

# Run in the Android packaging directory after extracting base.apk assets/lib.
if [[ -n "${MACDROID_LOCAL_KERNEL_DIR:-}" ]]; then
    [[ -z "${MACDROID_EXPERIMENTAL_KERNEL_APK:-}" ]] || {
        echo 'Select either a local kernel or a beta APK' >&2; exit 2;
    }
    directory="$MACDROID_LOCAL_KERNEL_DIR"
    [[ -f lib/arm64-v8a/libikernel.so && -d assets ]] || { echo 'Extract base APK first' >&2; exit 2; }
    [[ -f "$directory/kernel-manifest.txt" && -f "$directory/ikernel" &&
       -f "$directory/idroid-LICENSE.txt" && -f "$directory/idroid-TRADEMARKS.md" ]] || {
        echo 'Incomplete local kernel build' >&2; exit 2;
    }
    revision=$(sed -n '1p' "$directory/kernel-manifest.txt")
    expected=$(sed -n '2p' "$directory/kernel-manifest.txt")
    [[ "$revision" == 231025678613d2036131341c8e0edf9a8f3a19c0 && "$expected" =~ ^[0-9a-f]{64}$ ]] || {
        echo 'Unexpected local kernel revision or checksum' >&2; exit 2;
    }
    actual=$(shasum -a 256 "$directory/ikernel")
    [[ "${actual%% *}" == "$expected" ]] || { echo 'Local kernel checksum mismatch' >&2; exit 2; }
    python3 - "$directory/ikernel" <<'PY'
import struct, sys
with open(sys.argv[1], "rb") as f:
    header = f.read(20)
if len(header) < 20 or header[:6] != b"\x7fELF\x02\x01" or struct.unpack_from("<H", header, 18)[0] != 183:
    raise SystemExit("Local kernel must be a little-endian AArch64 ELF")
PY
    cp "$directory/ikernel" lib/arm64-v8a/libikernel.so
    chmod 755 lib/arm64-v8a/libikernel.so
    mkdir -p assets/third_party_licenses
    cp "$directory/idroid-LICENSE.txt" "$directory/idroid-TRADEMARKS.md" assets/third_party_licenses/
    echo "Local experimental iDroid kernel selected, source $revision"
    exit 0
fi
if [[ -z "${MACDROID_EXPERIMENTAL_KERNEL_APK:-}" ]]; then exit 0; fi
apk="$MACDROID_EXPERIMENTAL_KERNEL_APK"
expected=acf8b90d94e37b81194cabc97aa877a49ae91010b7072eb38792f69e7b888956
actual=$(shasum -a 256 "$apk")
[[ "${actual%% *}" == "$expected" ]] || { echo 'Unexpected iDroid beta APK checksum' >&2; exit 2; }
[[ -f lib/arm64-v8a/libikernel.so && -d assets ]] || { echo 'Extract base APK first' >&2; exit 2; }
temporary=$(mktemp -d)
trap 'rm -rf "$temporary"' EXIT
unzip -p "$apk" lib/arm64-v8a/libikernel.so > "$temporary/libikernel.so"
actual=$(shasum -a 256 "$temporary/libikernel.so")
[[ "${actual%% *}" == 98f7832998737afc6ff44417f8f57f26975669ec398bcb1bccacd5994b470b17 ]] ||
    { echo 'Unexpected iDroid beta kernel checksum' >&2; exit 2; }
unzip -p "$apk" assets/NOTICES.txt > "$temporary/NOTICES.txt"
cp "$temporary/libikernel.so" lib/arm64-v8a/libikernel.so
mkdir -p assets/third_party_licenses
cp "$temporary/NOTICES.txt" assets/third_party_licenses/idroid-beta-NOTICES.txt
echo 'Experimental iDroid kernel selected, source 231025678613d2036131341c8e0edf9a8f3a19c0'
