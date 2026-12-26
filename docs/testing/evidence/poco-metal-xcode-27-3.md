# Poco Xcode 27.3 Metal build

On 26 December 2026, the logged-in Poco macOS guest ran Xcode 27.3, build 27C47. A real `xcodebuild` invocation built the repository's MacDroidSmoke scheme for generic macOS, arm64, Release, with code signing disabled. It exited 0 and printed `** BUILD SUCCEEDED **`.

The log included `CompileMetalFile`, `MetalLink`, asset catalog compilation, Swift compilation and Objective-C compilation. The resulting app contained a 3,940-byte `default.metallib`.

The test selected `com.apple.dt.toolchain.Metal.32023.925.10`. The compiler subset came from the matching Apple Metal component, whose downloaded archive was checked against Apple's advertised SHA-256. The extracted DMG SHA-256 was `013a6802befb40365dc2469928bf2c35d9dab90321f3393035368d01d466d2db`.

The original direct Terminal build was followed by a live authenticated guest-worker test. The file-backed worker streamed a fresh iOS build with Metal and returned exit 0. A macOS archive also returned exit 0 and produced an `.xcarchive` with its Info.plist. Both tests used the matching explicit Metal toolchain and disabled code signing.

The original pipe-based worker produced an iOS app but failed to return a result within 15 minutes. The replacement streams from a temporary log file and removes it after the request. Signed archives and IPA export remain unverified. No release APK or AAB was packaged for these tests.

## Automatic desktop worker

Android version 10 started the worker through the booted macOS desktop after
the scratch process failed to access launchd. Server startup verified Xcode
27.3. An iOS build and macOS archive through the app and ADB CLI both exited
0 with the corresponding Xcode success markers and Metal compilation.
Code signing was disabled. The desktop must be logged in and unlocked for
the automatic Terminal launch when the login agent has not started the worker.

The archive download was intermittently truncated. Android version 12 moves
gzip compression into the app. The CLI checks gzip integrity before returning
a download. A downloaded archive passed `gzip -t` and contained its Info.plist
and Metal library. The guest activity needed to be foregrounded on one retry.
