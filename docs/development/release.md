# Release readiness

## MacDroid 1.0.1

The 1.0.1 Android release uses version code 17 and produces an APK and AAB
from the same source revision. Both packages are signed with the established
MacDroid Android release key. The release includes the Xcode 27.3 worker/MCP
updates and documents the current real-device build evidence.

## Verified Xcode 27 build path

On 26 December 2026, Xcode 27.3 (27C47) on the Poco completed two real project
builds through MacDroid's remote workflow:

- A user-owned iOS project built for generic iOS, Release, with code signing
  disabled. Swift and the asset catalog compiled against the iOS 27.3 SDK.
- A user-owned macOS project built for generic macOS, Release, for arm64 and
  x86_64, including its Quick Look extensions. The project already contained
  the required source; the Preview target was corrected to include it.

The returned apps and `.xcresult` bundles were retrieved and checked. This is
real Xcode 27.3 build evidence and demonstrates the SDK 27 build path on the
Poco. It is not evidence that an iOS app has been signed or accepted by Apple.
See [the full device report](../testing/evidence/poco-real-projects-2026-12-26.md).

Apple's [submission requirements](https://developer.apple.com/app-store/submissions/)
state that starting in April 2027, iOS and iPadOS apps must be built with the
iOS and iPadOS 27 SDK or later and target iOS 15 or later. MacDroid has
successfully built a real project with SDK 27.3. Set each app's deployment
target to iOS 15 or later to meet the stated target floor.

## Distribution checks still needed

The [macOS Store upload test](../testing/evidence/poco-macos-store-upload-2026-12-27.md)
passed for STL File Extension 1.0 (build 9). The Poco built the app; the Mac
signed it using the matching profiles and Store identities, packaged it and
uploaded it. Apple validation and upload succeeded, and the API reported
VALID. A separate [Poco ad hoc signing test](../testing/evidence/poco-adhoc-signing-2026-12-27.md)
also passed inside the guest. iOS signed archive creation, IPA export,
distribution signing inside the guest and App Review acceptance remain
unverified. MacDroid's
APK/AAB are Android application packages; they are not iOS distribution
artifacts.

The version 17 APK was installed on the Poco. `mcp-start` reported ready, and
authenticated shell requests returned guest `uid=0` and `xcodebuild -version`
reported Xcode 27.3. After the build checks, a later status request observed
the MCP stopped; starting it again returned ready. On-demand launch and root
access are verified, while long-running persistence remains a follow-up.

## Packaging

`tools/android/build.sh` checks the supplied Xcode evidence marker, validates
the pinned Android inputs, builds the app, signs the APK, builds and signs the
AAB, and validates both. Release 1.0.1 uses version code 17. Keep the signing
key private and stable so Android can update existing installations in place.
Never include Apple software, user project source, Apple credentials, or
device-specific secrets in a release.
