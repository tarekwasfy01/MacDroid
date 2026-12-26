#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail

# Run in the Android packaging directory after extracting base.apk assets/lib.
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
