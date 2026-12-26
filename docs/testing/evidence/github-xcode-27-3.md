# Native Xcode 27.3 verification

[GitHub Actions run 51890237773](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/actions/runs/51890237773)
completed on the official `xcode-27` ARM64 runner with Xcode 27.3, build
27C47. Both iOS and macOS builds of MacDroidSmoke returned 0 and logged
`** BUILD SUCCEEDED **`. Downloaded result archives contained the app,
Assets.car, default.metallib and Build.xcresult. Signing was disabled.

This verifies a real native Xcode build on GitHub, including SwiftUI,
Objective-C, asset catalogs and Metal. It does not establish a successful
Poco-local Xcode build, signed IPA, or Apple Developer signing.

The [runner inventory](https://github.com/actions/runner-images/blob/main/images/macos/xcode-27-arm64-Readme.md)
lists Xcode 27.3. The [runner announcement](https://github.com/actions/runner-images/issues/15397)
documents the `xcode-27` label.

The [iDroid 0.12.0 release](https://github.com/tiann/iDroid/releases/tag/v0.12.0)
predates the previously tested beta kernel by 352 commits. Neither release
notes nor our tests establish a fix for the isolated worker's FSEvents
failure. The beta caused a guest restart loop and was rolled back.
