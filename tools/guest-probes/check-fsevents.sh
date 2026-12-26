#!/bin/sh
set -eu
here=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
x=/Applications/Xcode.app/Contents/Developer
sdk=$x/Platforms/MacOSX.platform/Developer/SDKs/MacOSX.sdk
echo '=== Xcode version ==='
"$x/usr/bin/xcodebuild" -version
echo '=== Worker launchd visibility ==='
launchctl print system/com.apple.fseventsd 2>&1 | head -5 || true
echo '=== FSEvents ==='
"$x/Toolchains/XcodeDefault.xctoolchain/usr/bin/clang" -isysroot "$sdk" "$here/fsevents.c" -framework CoreServices -framework CoreFoundation -o "$tmp/probe"
"$tmp/probe"
