#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (c) 2026 Tarek Wasfy
# Read-only service checks. Never print identities, certificate contents or secrets.
set -u
d=$(mktemp -d) || exit 1
trap 'rm -rf "$d"' EXIT
x=/Applications/Xcode.app/Contents/Developer/usr/bin/xcodebuild
check() {
    label=$1
    shift
    "$@" >"$d/out" 2>&1
    result=$?
    printf '%s exit=%s\n' "$label" "$result"
}
echo '=== Guest service checks ==='
id -u
check launchd-system launchctl print system
check launchd-gui-501 launchctl print gui/501
check system-root-store security find-certificate -a -Z /System/Library/Keychains/SystemRootCertificates.keychain
check signing-identities security find-identity -v -p codesigning
check system-executable-signature codesign --verify --strict /usr/bin/true
check xcode-executable-signature codesign --verify --strict "$x"
check xcode-version "$x" -version
echo 'Exit codes describe this execution context. Signature failures alone do not identify a corrupt certificate.'
