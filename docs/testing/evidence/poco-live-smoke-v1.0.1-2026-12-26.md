# Poco live Xcode smoke test — MacDroid 1.0.1

Date: 2026-12-26  
Device: Poco, ADB serial `d1d69d82b6e5`  
Installed app: MacDroid version 1.0.1, version code 17  
Guest: Xcode 27.3 (27C47), iOS/macOS SDK 27.3, XcodeServer mode, MCP ready

## Live checks

| Check | Configuration | Result |
| --- | --- | --- |
| iOS build | `fixtures/xcode/SmokeApp.xcodeproj`, `MacDroidSmoke`, Release, generic iOS, deployment target 17.0 | `BUILD SUCCEEDED`; iOS 27.3 SDK |
| macOS build | Same project and scheme, Release, generic macOS, deployment target 14.0, arm64 + x86_64 | `BUILD SUCCEEDED`; macOS 27.3 SDK |
| iOS archive | Same project and scheme, generic iOS, deployment target 17.0 | `ARCHIVE SUCCEEDED`; `.xcarchive` created with bundle identifier `dev.macdroid.smoke` |

The fixture exercises Swift, Objective-C, an asset catalog, and a Metal shader.
Xcode's logs include compile steps for each and both macOS architectures. The
archive and build were unsigned (`CODE_SIGNING_ALLOWED=NO` in the fixture), so
this does not verify signing, provisioning, IPA export, or an App Store upload.

Xcode emitted a warning that the Metal toolchain was already registered from
`/Library/Developer/Toolchains/Metal-MacDroid.xctoolchain`; this did not prevent
either build or the archive. The fixture also emits UI-orientation and launch
configuration warnings because it is a compact compiler smoke target.

## App Store SDK requirement check

Apple's official [submission requirements](https://developer.apple.com/app-store/submissions/)
page, checked on 2026-12-26, says that starting April 2027, iOS and iPadOS apps
uploaded to App Store Connect must use the iOS & iPadOS 27 SDK or later and
target iOS 15 or later. This run used iOS SDK 27.3 and target iOS 17.0, so its
build settings satisfy those two stated minimums. This only establishes SDK and
deployment-target compatibility for this test target; it does not establish
that another app's metadata, privacy declarations, assets, signing, or behavior
meets Apple's requirements, and it is not evidence of App Review acceptance.

## Storage observation

The guest reported 1.0 GiB free before testing and 672 MiB after the iOS build,
macOS build, and archive. No guest job data was cleaned during this test.

## Existing real-project runs

The separate user-owned iOS and macOS project builds on version 1.0.1 are
recorded in [poco-real-projects-v17-2026-12-26.md](poco-real-projects-v17-2026-12-26.md).
Together, that report and this run cover real user projects plus a repeatable
mixed-language cross-platform smoke project.
