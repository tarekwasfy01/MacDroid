# Poco Xcode 27.3 Metal build

On 26 December 2026, the logged-in Poco macOS guest ran Xcode 27.3, build 27C47. A real `xcodebuild` invocation built the repository's MacDroidSmoke scheme for generic macOS, arm64, Release, with code signing disabled. It exited 0 and printed `** BUILD SUCCEEDED **`.

The log included `CompileMetalFile`, `MetalLink`, asset catalog compilation, Swift compilation and Objective-C compilation. The resulting app contained a 3,940-byte `default.metallib`.

The test selected `com.apple.dt.toolchain.Metal.32023.925.10`. The compiler subset came from the matching Apple Metal component, whose downloaded archive was checked against Apple's advertised SHA-256. The extracted DMG SHA-256 was `013a6802befb40365dc2469928bf2c35d9dab90321f3393035368d01d466d2db`.

The original direct Terminal build was followed by a live authenticated guest-worker test. The file-backed worker streamed a fresh iOS build with Metal and returned exit 0. A macOS archive also returned exit 0 and produced an `.xcarchive` with its Info.plist. Both tests used the matching explicit Metal toolchain and disabled code signing.

The original pipe-based worker produced an iOS app but failed to return a result within 15 minutes. The replacement streams from a temporary log file and removes it after the request. Signed archives and IPA export remain unverified. No release APK or AAB was packaged for these tests.
