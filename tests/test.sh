#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
cd "$(dirname "$0")/.."
REPO_ROOT=$PWD
export FIXTURE=$(mktemp -d)
trap 'rm -rf "$FIXTURE"' EXIT
export ADB="$PWD/tests/adb-fixture"
mkdir -p "$FIXTURE/classes" "$FIXTURE/source/Demo App.xcodeproj" "$FIXTURE/source/Demo.xcworkspace"
echo fixture > "$FIXTURE/source/Demo App.xcodeproj/project.pbxproj"
echo fixture > "$FIXTURE/source/Demo.xcworkspace/contents.xcworkspacedata"
touch "$FIXTURE/source/omit.p8"
javac --release 8 -d "$FIXTURE/classes" app/src/main/java/dev/macdroid/s21/BuildEngine.java app/src/main/java/dev/macdroid/s21/DemoTools.java tests/java/Driver.java
cli="$PWD/tools/cli/macdroid"
"$cli" --help | grep -q 'guest-restart'
cd "$FIXTURE"
demo() { "$cli" --demo "$@"; }
driver() { java -cp classes dev.idroid.panel.Driver "$FIXTURE" "$@"; }
id=$(demo upload "source/Demo App.xcodeproj")
second=$(demo upload source/Demo.xcworkspace)
[[ ! -e simulation/inbox/$id/src/omit.p8 ]]
demo probe
demo sdks
demo server-profile | grep '^profileReady=true'
demo server-profile | grep '^simulatorBuilds=false'
demo schemes "$id"
demo resolve "$second" --scheme Demo
demo build "$id" --scheme Demo --deployment 17.0
demo log "$id" | grep CompileSwift
demo archive "$second" --scheme Demo --sdk macosx
demo download "$second"
tar xOf "SIMULATION-$second.tar.gz" SIMULATION.txt | grep -- '-archivePath'
smoke=$(demo upload "$REPO_ROOT/fixtures/xcode/SmokeApp.xcodeproj" --root "$REPO_ROOT/fixtures/xcode")
demo schemes "$smoke"
demo resolve "$smoke" --scheme MacDroidSmoke --sdk iphoneos
demo build "$smoke" --scheme MacDroidSmoke --sdk iphoneos --deployment 17.0
demo build "$smoke" --scheme MacDroidSmoke --sdk macosx --deployment 14.0
demo archive "$smoke" --scheme MacDroidSmoke --sdk iphoneos --deployment 17.0
demo download "$smoke"
tar xOf "SIMULATION-$smoke.tar.gz" SIMULATION.txt | grep -- 'SmokeApp.xcodeproj'
rc=0
demo build "$id" --scheme Fail || rc=$?
[[ $rc == 65 && ! -e simulation/inbox/$id/latest ]]
echo 'PASS: failed build cannot publish stale products'
driver concurrency "$id" "$second"
driver gates "$id"
echo 'PASS: simulated CLI upload, SDKs, schemes, resolve, build, archive, logs and retrieval'
