#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
repo_root=$(cd "$(dirname "$0")/../.." && pwd)
adb_bin="${ADB:-adb}"
serial="${ANDROID_SERIAL:-}"
if [[ -n "$serial" ]]; then
    adb=("$adb_bin" -s "$serial")
else
    devices=()
    while IFS= read -r device; do devices+=("$device"); done < <("$adb_bin" devices | awk 'NR > 1 && $2 == "device" {print $1}')
    if [[ ${#devices[@]} -ne 1 ]]; then
        echo "Connect exactly one authorized Android device or set ANDROID_SERIAL." >&2
        "$adb_bin" devices -l >&2
        exit 2
    fi
    serial=${devices[0]}
    adb=("$adb_bin" -s "$serial")
fi

remote() { "${adb[@]}" shell "$@"; }
model=$(remote getprop ro.product.model | tr -d '\r')
android=$(remote getprop ro.build.version.release | tr -d '\r')
user=$(remote am get-current-user | tr -d '\r')
free=$(remote df -k /data | awk 'END {print $4}')
macdroid=$(remote dumpsys package dev.macdroid.s21 | awk '/versionCode=/ {print $1; exit}' | tr -d '\r')
upstream=$(remote dumpsys package dev.idroid.panel | awk '/versionCode=/ {print $1; exit}' | tr -d '\r')

if [[ -z "$model" || -z "$android" || -z "$user" || -z "$free" ]]; then
    echo "Could not read device identity or storage." >&2
    exit 3
fi
if [[ "$macdroid" != versionCode=* ]]; then macdroid="not-installed"; fi
if [[ "$upstream" != versionCode=* ]]; then upstream="not-installed"; fi

provider="unknown"
providers=$(remote cmd package query-content-providers --user "$user" --components 2>/dev/null || true)
if printf '%s\n' "$providers" | grep -q 'dev.macdroid.s21/.BuildProvider'; then
    provider="registered"
else
    provider="not-registered-in-installed-app"
fi

printf 'Android device preflight\n'
printf 'Model: %s\nAndroid: %s\nAndroid user: %s\n' "$model" "$android" "$user"
printf 'ADB target: connected and authorized\n'
printf 'Free /data: %s KiB\n' "$free"
printf 'MacDroid package: %s\niDroid package: %s\n' "$macdroid" "$upstream"
printf 'Build provider: %s\n' "$provider"
printf 'Smoke project: %s\n' "$repo_root/fixtures/xcode/SmokeApp.xcodeproj"
printf 'Next: follow docs/development/device-test.md\n'
