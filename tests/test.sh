#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
cd "$(dirname "$0")/.."
REPO_ROOT=$PWD
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s tests -p 'test_*.py'
export FIXTURE=$(mktemp -d)
trap 'rm -rf "$FIXTURE"' EXIT
export ADB="$PWD/tests/adb-fixture"
mkdir -p "$FIXTURE/classes" "$FIXTURE/source/Demo App.xcodeproj" "$FIXTURE/source/Demo.xcworkspace"
echo fixture > "$FIXTURE/source/Demo App.xcodeproj/project.pbxproj"
echo fixture > "$FIXTURE/source/Demo.xcworkspace/contents.xcworkspacedata"
touch "$FIXTURE/source/omit.p8"
cat > "$FIXTURE/source/ExportOptions.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict><key>method</key><string>development</string></dict></plist>
PLIST
# Stub only the Android provider/UI bridge; keep the real build worker and
# engine in this platform-independent fixture compile.
javac --release 8 -d "$FIXTURE/classes" tests/java-stubs/dev/idroid/panel/BuildProvider.java tests/java-stubs/dev/idroid/panel/MacDroidPanelControl.java app/src/main/java/dev/macdroid/s21/BuildEngine.java app/src/main/java/dev/macdroid/s21/DemoTools.java app/src/main/java/dev/macdroid/s21/GuestRestartGuard.java app/src/main/java/dev/macdroid/s21/GuestDiagnostics.java app/src/main/java/dev/macdroid/s21/GuestBuildWorker.java tests/java/Driver.java tests/java/XipExpander.java tests/java/GuestRestartGuardTest.java tests/java/GuestDiagnosticsTest.java
java -cp "$FIXTURE/classes" dev.idroid.panel.GuestRestartGuardTest
java -cp "$FIXTURE/classes" dev.idroid.panel.GuestDiagnosticsTest
cli="$PWD/tools/cli/macdroid"
"$cli" --help | grep -q 'cancel-all'
"$cli" --help | grep -q 'clean-all'
cd "$FIXTURE"
demo() { "$cli" --demo "$@"; }
driver() { java -cp classes dev.idroid.panel.Driver "$FIXTURE" "$@"; }
driver output-check unused
id=$(demo upload "source/Demo App.xcodeproj")
second=$(demo upload source/Demo.xcworkspace)
[[ ! -e simulation/inbox/$id/src/omit.p8 ]]
demo jobs | grep "job=$id"
demo probe
demo sdks
demo server-profile | grep '^profileReady=true'
demo server-profile | grep '^previousRealBuild=simulation_only'
demo server-profile | grep '^simulatorBuilds=false'
simroot="$FIXTURE/simulation/mac/root"
mkdir -p "$simroot/Library/Developer/CoreSimulator/Profiles/Runtimes/Unused.simruntime"
echo fixture > "$simroot/Library/Developer/CoreSimulator/Profiles/Runtimes/Unused.simruntime/marker"
demo trim-plan | grep '^candidate=Library/Developer/CoreSimulator/Profiles/Runtimes'
demo trim-simulators | grep '^trimApplied=true'
[[ ! -e "$simroot/Library/Developer/CoreSimulator/Profiles/Runtimes" ]]
demo schemes "$id"
demo resolve "$second" --scheme Demo
demo build "$id" --scheme Demo --deployment 17.0
demo log "$id" | grep CompileSwift
demo archive "$second" --scheme Demo --sdk macosx
demo export "$second" | tee "$FIXTURE/export.log"
grep -q -- '-exportArchive' "$FIXTURE/export.log"
if grep -q -- '-workspace' "$FIXTURE/export.log"; then exit 1; fi
demo download "$second"
tar xOf "SIMULATION-$second.tar.gz" SIMULATION.txt | grep -- '-archivePath'
tar -tzf "SIMULATION-$second.tar.gz" | grep 'Exported/SIMULATION.ipa$'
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
driver clean-all-gate "$id"
driver gates "$id"
demo cancel-all | grep '^cancelled=0$'
demo clean "$second"
[[ ! -e "simulation/inbox/$second" ]]
[[ ! -e "simulation/mac/root/Users/darwin/MacDroid/$second" ]]
demo clean-all | grep '^cleanedJobs=2$'
demo jobs | grep '^jobs=0 active=0$'
[[ ! -e "simulation/inbox/$id" && ! -e "simulation/inbox/$smoke" ]]
echo 'PASS: simulated CLI upload, SDKs, schemes, resolve, build, archive, logs and retrieval'
