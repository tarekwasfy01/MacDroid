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

## 2. Try the currently installed app

Open MacDroid from the S21 and check the home screen and interactive **Mac VM** / **XcodeServer** selection. The currently installed MacDroid 0.2 does not contain the new build provider, so its CLI provider test is expected to report that the provider is unavailable. This is a useful baseline for checking the app launch and device UI, but it does not exercise current source changes.

## 3. Test the current source build

An updated install needs a newly built APK. The configured 1.0.0 package uses version code 4, above the installed app's code 3. The existing private MacDroid signing key matches the installed MacDroid APK certificate, so an update can preserve the app and its private data. The separate upstream iDroid app uses a different signer and remains installed as a distinct package.

The Android source tree compiles and the local Android packaging inputs pass `tools/android/build-preflight.sh`. The packaging script still stops before packaging unless it receives evidence of a real Xcode 27 build on the target. `docs/development/release.md` records that gate. No debug/test APK has been generated as part of this preparation.

Once an authorized test APK is available, the short UI pass is:

1. Install/update MacDroid and launch it.
2. Select **Mac VM**, confirm it stays selected after closing and reopening the app, and verify the setup/guest action remains available.
3. Select **XcodeServer** and verify that the mode persists.
4. On the Mac, run `tools/cli/macdroid status`, `server-profile`, and `probe`; check that status reports `xcode_server` and that missing guest/Xcode is reported clearly.
5. Upload `fixtures/xcode/SmokeApp.xcodeproj`, list its scheme, then run one generic build after real Xcode 27 is available.

The smoke project and exact Swift, Objective-C, asset, Metal, iOS, macOS, and archive commands are in [the fixture guide](../../fixtures/xcode/README.md).
