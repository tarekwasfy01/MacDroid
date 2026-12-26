# Native Mac build worker

The Poco scratch worker currently cannot start its FSEvents stream. Direct
SwiftUI, Objective-C and asset compilation worked in the last Poco test, but
full xcodebuild failed. A separate native Mac can run the real Xcode build
system while the Android guest remains available for diagnostics and control.

## SSH worker

Configure an SSH alias for a Mac you administer. The command uses normal SSH
host-key verification and noninteractive authentication. It transfers a
temporary copy of the source tree, runs xcodebuild, retrieves the results and
removes its temporary workspace after retrieval.

```sh
tools/cli/macdroid-native-build --host build-mac \
  --root /path/to/project-root --project App.xcodeproj --scheme App \
  --sdk iphoneos --developer-dir /Applications/Xcode.app/Contents/Developer \
  --output ./build-results
```

The default requires Xcode 27. Use `--local` in place of `--host build-mac`
to test the current Mac. An explicit `--xcode-major` can select another
version for a baseline test. The output directory must not already exist.

The output includes build.log, manifest.json and results.tar.gz. Results are
unsigned. An archive can be requested with `--action archive`. Signing and
IPA export require a separately configured signing workflow. Source transfer
omits common build caches, Git metadata, symlinks and common credential file
extensions. Review the source directory before transfer.

## GitHub-hosted test

The manually triggered **Native Xcode 27 smoke** workflow checks the runner's
installed Xcode and Metal toolchain, then builds the iOS and macOS fixtures.
The selected image may not contain Xcode 27. In that case the job fails
explicitly and lists available versions. No workflow runs automatically on
push. A suitable self-hosted Apple-silicon Mac can use the SSH worker.

## Verification

A local run on the Intel host with Xcode 26.5 reached the real Xcode build
system, but failed with exit 70 while loading an incompatible arm64e
CoreSimulator framework. The Xcode 27.2 installation on the same host also
failed with an unresolved Objective-C import in SymbolicationDT. The remote
SSH path and GitHub-hosted workflow have not been live-tested. This backend
does not repair local Poco xcodebuild.
