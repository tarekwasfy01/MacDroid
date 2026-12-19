# Galaxy S21 hands-on test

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

## 2. Try the currently installed test app

Open MacDroid from the S21 and check the home screen and interactive **Mac VM** / **XcodeServer** selection. The installed `1.0.0-test` package includes the current source, mode selection, and ADB build provider.

When free storage is below the firmware peak estimate, **Try with current storage** offers an explicit confirmation to bypass the preflight threshold. The app still reports measured free bytes. Firmware downloads resume from saved chunks after a storage-full failure; the firmware install phase currently restarts from its beginning after failure. Do not treat this option as evidence that the full guest and Xcode will fit.

## 3. Test the current source build

The private `1.0.0-test` APK uses version code 4 and the existing MacDroid signing key, updating version 0.2 in place while preserving MacDroid's private data. The separate upstream iDroid app remains installed as a distinct package.

The Android source tree compiles and the local Android packaging inputs pass `tools/android/build-preflight.sh`. A private test-only APK was built and installed at the user's request. No AAB or release package was created. The regular APK/AAB release script still requires evidence of a real Xcode 27 build on the target; see `docs/development/release.md`.

The short UI pass is:

1. Install/update MacDroid and launch it.
2. Select **Mac VM**, confirm it stays selected after closing and reopening the app, and verify the setup/guest action remains available.
3. Select **XcodeServer** and verify that the mode persists.
4. On the Mac, run `tools/cli/macdroid status`, `server-profile`, and `probe`; check that status reports `xcode_server` and that missing guest/Xcode is reported clearly.
5. Upload `fixtures/xcode/SmokeApp.xcodeproj`, list its scheme, then run one generic build after real Xcode 27 is available.

The smoke project and exact Swift, Objective-C, asset, Metal, iOS, macOS, and archive commands are in [the fixture guide](../../fixtures/xcode/README.md).
