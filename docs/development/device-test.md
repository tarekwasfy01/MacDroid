# Android device test checklist

This checklist gets a short MacDroid test session ready without installing an app or changing the guest.

## 1. Check the phone connection

Connect the S21 with paired wireless debugging or USB debugging, then run:

```sh
ADB="/path/to/platform-tools/adb" tools/android/device-preflight.sh
```

If more than one device is connected, set its ADB serial:

```sh
ADB="/path/to/platform-tools/adb" ANDROID_SERIAL="DEVICE-SERIAL" \
  tools/android/device-preflight.sh
```

The preflight is read-only. It prints the model, Android version, user, free `/data`, installed app versions, provider availability, and smoke-project location. Do not start a firmware download unless the phone has the actual free storage the installer reports.

## 2. Verify MacDroid on the phone

Open MacDroid and check the home screen and interactive **Mac VM** / **XcodeServer** selection. Use **Install macOS** or, below the estimated peak, **Try with current storage & install** to start directly from the home screen. The Poco has MacDroid 1.0.1 (version code 17) installed; Xcode 27.3 is detected and real iOS/macOS builds are recorded in [the version 17 report](../testing/evidence/poco-real-projects-v17-2026-12-26.md). Check other phones with the read-only preflight before running a guest install.

When free storage is below the firmware peak estimate, **Try with current storage & install** offers an explicit confirmation to bypass the preflight threshold. The app still reports measured free bytes. Firmware downloads resume from saved chunks after a storage-full failure; the firmware install phase currently restarts from its beginning after failure. Home-screen progress should show a spinner, percentage, transferred/total bytes, and current state. Do not treat this option as evidence that the full guest and Xcode will fit.

During a transfer or install, the install button should be disabled. Reopening the app or tapping the button again must not reset a live install's progress. If the worker has stopped, a stale **Connecting** state should reconcile to **Firmware ready** when all firmware members are present, or **Download paused** when they are not. The 1.0.1 source includes status recovery; verify those UI states separately on each target phone.

**Check for updates** is at the bottom of the home screen. It checks the public GitHub release feed automatically at most every six hours and prompts before opening a release.

To test remote networking, choose **XcodeServer**, tap **Network access → Start server**, then share the Codex guide. On a paired Mac in the same LAN or VPN, set `MACDROID_TOKEN` and `MACDROID_CERT_PIN` from the phone and run `tools/cli/macdroid --server https://<phone-ip>:8765 status`. Check that a wrong token is rejected, a wrong pin fails before the request, stopping the server closes the port, and project upload/status/log/download work over HTTPS. Do not copy the bearer token into a repository or commit it.

## 3. Current release evidence

Release 1.0.1 uses Android version code 17 and produces both a signed APK and AAB. The Poco was updated through the Android Package Installer after its direct USB `adb install` path returned `INSTALL_FAILED_USER_RESTRICTED`. The update preserved the existing guest; the app detected `xcodebuild` afterward.

The final APK signature, AAB signature and bundle format were validated. The Xcode 27.3 iOS and macOS project builds were repeated through version 17 on the Poco, and both result archives were retrieved. Root MCP startup and uid-0 CLI access were verified. A later [macOS Store upload](../testing/evidence/poco-macos-store-upload-2026-12-27.md) validated and reached VALID after Mac-side signing of a Poco build. iOS IPA export and guest-side distribution signing remain unverified; see [release readiness](release.md).

The short UI pass is:

1. Install/update MacDroid and launch it.
2. Select **Mac VM**, confirm it stays selected after closing and reopening the app, and verify the setup/guest action remains available.
3. Select **XcodeServer** and verify that the mode persists.
4. On the Mac, run `tools/cli/macdroid status`, `server-profile`, and `probe`; check that status reports `xcode_server` and that missing guest/Xcode is reported clearly.
5. Upload `fixtures/xcode/SmokeApp.xcodeproj`, list its scheme, then run a generic iOS or macOS build on the target guest.

The smoke project and exact Swift, Objective-C, asset, Metal, iOS, macOS, and archive commands are in [the fixture guide](../../fixtures/xcode/README.md).
