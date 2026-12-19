# MacDroid Control for macOS

MacDroid Control is a native SwiftUI companion for the XcodeServer CLI. It can start and stop the server, manage the guest, upload projects, inspect schemes, build, archive, export an IPA, browse jobs, retrieve logs/artifacts, clean job storage, cancel builds, and inspect or trim simulator data.

The app invokes the checked-in Mac CLI without a shell. The pairing bearer token is stored in the macOS Keychain; the HTTPS certificate pin and endpoint are stored in the app's preferences. The app does not bundle signing keys or provisioning profiles.

## Build

On a Mac with Xcode command line tools and Swift 5.9 or later:

```sh
./tools/macos/build-control-app.sh
open "outputs/MacDroid Control.app"
```

The app bundles `tools/cli/macdroid`. ADB actions require Android Platform Tools on the Mac and an authorized phone. The first server start requires the Android local-network permission to have been granted once in MacDroid. Select ADB transport to bootstrap the HTTPS server; the app stores the returned pairing token in Keychain and then switches to HTTPS.

The `trim-simulators` action is destructive and permanently removes installed simulator runtime data. Review the plan before applying it. It keeps Xcode, SDKs, frameworks, and macOS system files.

## Limits

The macOS UI controls the same job engine as the CLI; it does not make an Xcode 27 toolchain appear on the phone. Real Xcode builds, signing, and export must be validated on the Android guest. The app's simulation output is clearly marked and is not a valid IPA.
