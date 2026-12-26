# Host and toolchain constraints

## Current Mac

The current workstation is an Intel x86_64 iMac running macOS 26.7.4 with Xcode 26.5. Apple's [Xcode 27.3 release notes](https://developer.apple.com/documentation/xcode-release-notes/xcode-27_3-release-notes) require macOS 26.6 or later, and the [Xcode 27 notes](https://developer.apple.com/documentation/xcode-release-notes/xcode-27-release-notes) say it runs only on Apple-silicon Macs. The operating system version meets the minimum, but this Mac's processor does not. Installing Xcode 27 here is not a viable validation path.

The Poco Mac guest has run Xcode 27.3 and completed real iOS and macOS project builds. See [the device evidence](../testing/evidence/poco-real-projects-2026-12-26.md). The Snapdragon guest remains a community runtime rather than an Apple-supported host; successful builds demonstrate observed behavior on this setup and do not establish Apple's support or compatibility guarantees.

## Local development inputs

The following public development inputs were downloaded to the ignored `build/local-deps/` workspace and verified before use:

- Eclipse Temurin JDK 17.0.21.1+2 for macOS x86_64, verified with its Adoptium SHA-256 metadata.
- Android SDK Build Tools 37.0.0 and Android Platform 37.0, checked against Google's repository checksums.
- Android Platform Tools 37.0.3 for macOS x86_64; its official ZIP passes the archive integrity check.
- Google bundletool 1.18.3, the upstream iDroid v0.11.0 source archive, and its v0.11.0 `base.apk`, checked against the hashes pinned by the project.

The project workflow simulation passes with this JDK. The Android Java sources and DEX compile also pass with these SDK inputs. These are preparation and source checks only; no APK or AAB was produced. The platform-tools binary currently reports no attached or discovered phone.

## Server profile and safe trimming

The existing server profile starts build workers without the interactive panel, disables simulator build destinations, and prunes the selected nonessential launchd jobs during guest preparation. Its explicit simulator trim can remove installed CoreSimulator runtime data after checking that the guest runs Xcode 27.

Broader macOS system removal stays disabled. Xcode needs system frameworks, services, and launchd components, and this guest has not completed a real Xcode 27 build. First measure a real server build and storage use on the S21; then evaluate additional deletions one candidate at a time with a recovery path.
