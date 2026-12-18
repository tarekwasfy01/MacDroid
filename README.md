# MacDroid 0.3 — source preview

This revision targets a dedicated Mac guest on Android. The Android screens default to English. The app removes upstream release prompts, automatic update requests, beta settings, release downloads and matching search entries. The firmware installation flow remains available. It requires separate Apple software. The standard setup expects 65 GB of free storage before installing the guest. Build data and a user-supplied Xcode installation need additional space.

## Verification

Run `bash tests/test.sh` with JDK 17, Python 3.9 or later and tar. The test runs the real CLI with a local transport fixture and the Java build engine. It covers compilation requests, uploads, log streaming, an archive request, a downloaded simulation report, failed jobs, cancellation, queue progression and separation from the real workspace. The fixture replaces Android Binder and ADB. It does not run Apple tools or generate an app. See simulation.log.

Android resources linked to a directory and the Java sources compiled against API 37. The compiler emitted Kotlin annotation and deprecation warnings. Testing the new Android provider, UI and real Xcode jobs on the phone is pending. The installed 0.2 app uses its earlier CLI. Keep that pairing until the upgrade.

## New CLI for a future 0.3 installation

The Android provider checks the caller UID and requires the DUMP permission. It accepts requests from the authorized ADB shell and exposes no TCP listener. Use trusted computers and projects only. Xcode projects may execute build scripts. Install Android Platform Tools, put adb on PATH and connect by USB or paired wireless debugging. Use -s SERIAL before the action to select a device. status returns JSON.

```sh
./macdroid devices
./macdroid status
./macdroid probe
./macdroid sdks
JOB=$(./macdroid upload "/path/to/App.xcworkspace")
./macdroid schemes "$JOB"
./macdroid resolve "$JOB" --scheme App
./macdroid build "$JOB" --scheme App --sdk iphoneos --deployment 17.0
./macdroid status "$JOB"
./macdroid log "$JOB"
./macdroid download "$JOB"
```

Use archive instead of build for project-configured signing. Use cancel JOB in another terminal for a running request. Use --demo before each action for an isolated simulation with the Demo, Fail and Slow schemes. The demo output archive contains SIMULATION.txt. Downloaded archives use exclusive file creation. Move an existing download before repeating the same job.

Upload copies the parent folder or an explicit --root, skipping symlinks, common credentials and build directories. Use a dedicated source folder. The worker checks /Applications/Xcode.app and Xcode major version 27. It uses a separate loader session with two build workers. Full XPC and keychain support, headless builds, IPA export and app delivery are unverified. The queue is in memory. Simulation results cannot establish real tool availability.

## Release requirements

Do not package before a complete real Xcode 27 build on the target. build.sh requires a reviewed device log via XCODE_TEST_LOG and rejects simulation logs. This text check is an additional safeguard. Verify artifact identity and provenance separately. APK and AAB packaging paths are untested. No store submission has been made.

The release script expects SDK_WORK with JDK 17 under jdk-17*/Contents/Home, Android build tools 36 under android-16, android-37.0/android.jar and the official v0.10 APK named base.apk. BUNDLETOOL points to Google's bundletool 1.18.3 jar. KEY_DIR is a private persistent directory containing the existing Android signing key and password files. No credentials are included.

## Upstream attribution and notices

MacDroid is based on [tiann/iDroid v0.10](https://github.com/tiann/iDroid/tree/v0.10) under GPL-3.0-or-later. The source archive and license are included at the repository root. Read [upstream notices](upstream-notices/README.md) before redistribution. The upstream trademark notice is preserved in the same folder. MacDroid uses a distinct app name, package identifier and original logo.

## Attribution

Based on [tiann/iDroid v0.10](https://github.com/tiann/iDroid/tree/v0.10), GPL-3.0-or-later. See LICENSE and the original source archive. MacDroid changes dated December 19, 2026 include the app identity and logo, guest selection, setup controls, removal of upstream updating, the ADB provider, job engine, CLI and simulation. The build references native files and assets from the [upstream release](https://github.com/tiann/iDroid/releases/tag/v0.10). Preserve component licenses and notices. Apple's [Xcode and SDKs agreement](https://www.apple.com/legal/sla/docs/xcode.pdf) restricts execution to Apple-branded hardware running macOS.
