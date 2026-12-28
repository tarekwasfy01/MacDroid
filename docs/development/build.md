# Development and build setup

## Workflow simulation

Install JDK 17, Python 3.9 or later, and `tar`, then run:

```sh
bash tests/test.sh
```

This verifies the Mac CLI and Java build engine against the local ADB fixture. The simulation includes project upload, SDK/scheme queries, build and archive requests, logs, download, job failure, cancellation, queue operation, and workspace isolation. It never invokes Xcode.

## Android source packaging inputs

`tools/android/build-preflight.sh` validates packaging inputs without producing an app. `tools/android/build.sh` packages the Android app outside the repository. It expects `SDK_WORK` to contain the local JDK 17, Android build tools, Android platform jar, official iDroid `base.apk`, and bundletool. `BUNDLETOOL` points to the pinned bundletool jar; `KEY_DIR` points to a private persistent Android signing-key directory. The script checks required input hashes and writes outputs under `outputs/`.

Release 1.0.1 uses version code 17 and the standard release packaging path.
The recorded Xcode evidence marker is from successful real iOS and macOS
project builds on the Poco with Xcode 27.3. Go 1.23 or later is required to
build the bundled local MCP server. The authenticated root MCP changes in the
release source still need installation and live validation on the Poco.

For an explicitly requested private S21 test, `tools/android/build-test-apk.sh` builds and signs only `outputs/MacDroid-1.0.0-test.apk` with version code 4. It does not create an AAB; it is separate from the release packaging path.

The iDroid v0.12.0 source archive and matching base APK are supplied locally using `UPSTREAM_ARCHIVE`; see [upstream source instructions](../../upstream/iDroid/README.md). Never commit the archive, signing keys, Apple software, or generated packages.

An optional [experimental FSEvents kernel](experimental-kernel.md) can be
selected with a checksum-pinned public iDroid beta APK. It remains unverified
on the Poco and does not change the default runtime.

## Android integration checks

The target device is the Galaxy S21. Start with the read-only [device test checklist](device-test.md) and `tools/android/device-preflight.sh`. Connect through USB debugging or paired wireless debugging, install the app built from this checkout, and choose **Mac VM** or **XcodeServer** in the home screen. Verify that real provider requests are gated until XcodeServer is selected, while status checks and demo jobs remain available in either mode. Then verify caller authorization, UI status, and CLI `status`, `server-profile`, `probe`, and `sdks` output. The headless guest profile and its limits are described in [XcodeServer test profile](server-profile.md). Preserve device build logs with their date, OS build, model, and app revision so they can be compared over time.

## Xcode guest checks

Real Xcode 27.3 project builds are recorded in [Poco real-project evidence](../testing/evidence/poco-real-projects-2026-12-26.md). The iOS run compiled Swift and assets for a generic iOS destination; the macOS run built arm64 and x86_64 products with Quick Look extensions. Both were unsigned. A later [macOS Store upload](../testing/evidence/poco-macos-store-upload-2026-12-27.md) used a Poco-built app signed on the Mac and reached VALID at Apple. iOS distribution export and App Review remain unverified.

See [host and toolchain constraints](host-constraints.md) before choosing where to run this check. Xcode 27 is Apple-silicon-only, so the current Intel Mac cannot serve as the real Xcode 27 build host.
