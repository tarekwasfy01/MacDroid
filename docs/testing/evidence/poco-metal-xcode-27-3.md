# Poco Xcode 27.3 Metal build

On 26 December 2026, the logged-in Poco macOS guest ran Xcode 27.3, build 27C47. A real `xcodebuild` invocation built the repository's MacDroidSmoke scheme for generic macOS, arm64, Release, with code signing disabled. It exited 0 and printed `** BUILD SUCCEEDED **`.

The log included `CompileMetalFile`, `MetalLink`, asset catalog compilation, Swift compilation and Objective-C compilation. The resulting app contained a 3,940-byte `default.metallib`.

The test selected `com.apple.dt.toolchain.Metal.32023.925.10`. The compiler subset came from the matching Apple Metal component, whose downloaded archive was checked against Apple's advertised SHA-256. The extracted DMG SHA-256 was `013a6802befb40365dc2469928bf2c35d9dab90321f3393035368d01d466d2db`.

This was a direct logged-in Terminal build. The Android worker path with this Metal toolchain, iOS Metal builds, signed archives and IPA export still require live verification. Earlier non-Metal remote builds are recorded separately. No release APK or AAB was packaged for this test.
