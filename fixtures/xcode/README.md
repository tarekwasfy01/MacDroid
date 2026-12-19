# Xcode toolchain smoke project

`SmokeApp.xcodeproj` is a small, Apple-free project prepared for the real guest test. It compiles SwiftUI, an Objective-C bridge, an asset catalog, and a Metal kernel into an app target. Its shared scheme works with both supported generic destinations.

Upload it from the repository root:

```sh
JOB=$(./tools/cli/macdroid upload fixtures/xcode/SmokeApp.xcodeproj --root fixtures/xcode)
./tools/cli/macdroid schemes "$JOB"
./tools/cli/macdroid resolve "$JOB" --scheme MacDroidSmoke --sdk iphoneos
./tools/cli/macdroid build "$JOB" --scheme MacDroidSmoke --sdk iphoneos --deployment 17.0
./tools/cli/macdroid build "$JOB" --scheme MacDroidSmoke --sdk macosx --deployment 14.0
./tools/cli/macdroid archive "$JOB" --scheme MacDroidSmoke --sdk iphoneos --deployment 17.0
./tools/cli/macdroid log "$JOB"
./tools/cli/macdroid download "$JOB"
```

The supported SDK list intentionally has no simulator target. These commands exercise generic device and macOS builds without requiring an iOS Simulator. The project is unsigned and contains no Apple software, profiles, or credentials. A successful host build is useful fixture validation; only a build executed by original Xcode 27 inside the S21 guest counts as target evidence.
