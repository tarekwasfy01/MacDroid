# Roadmap and verified status

## Working now

- [x] English MacDroid - XcodeServer app with selectable interactive Mac VM and XcodeServer modes.
- [x] Poco guest running Xcode 27.3 (27C47) with iOS and macOS 27.3 SDKs.
- [x] A real user-owned iOS project built for generic iOS/Release, compiling Swift and an asset catalog with code signing disabled.
- [x] A real user-owned macOS project built for arm64 and x86_64, including Quick Look extensions.
- [x] ADB and paired HTTPS project transfer, build control, logs, cancellation and artifact download paths exercised on the Poco.
- [x] Returned app products and `.xcresult` bundles checked after both real builds.
- [x] GitHub-hosted Xcode 27.3 iOS and macOS smoke workflow.
- [x] Android APK/AAB release packaging path and GPL/upstream notices.
- [x] Simulator-free XcodeServer target selection and explicit simulator-data trimming controls.

The detailed device evidence is [here](docs/testing/evidence/poco-real-projects-2026-12-26.md). The earlier FSEvents abort report is retained as historical diagnosis and was superseded by these later successful builds.

## Current release

- [x] MacDroid 1.0.1 source and documentation, Android version code 17.
- [x] Xcode 27.3 evidence recorded for the iOS 27.3 SDK build path ahead of Apple's April 2027 SDK requirement.
- [x] Build and validate final signed APK and AAB from the 1.0.1 source.
- [ ] Publish the 1.0.1 GitHub release assets and verify the release page.
- [ ] Install the new APK on the Poco over USB/ADB and confirm the installed version.

## Next validation

- [x] Install version 17 on the Poco and live-test the authenticated root MCP and CLI. The standard ADB install was restricted; the user-confirmed Android Package Installer flow completed the update. `mcp-start` and uid-0 command execution passed.
- [ ] Observe root MCP uptime across idle periods and guest restart. The authenticated service starts on demand; one later status check found it stopped, then a new start succeeded.
- [ ] Test repeat runs, job cancellation, cleanup, and artifact download with representative real iOS and macOS projects.
- [ ] Verify signed `.xcarchive` creation and IPA export with an authorized Apple signing team and provisioning profiles.
- [x] Verify a macOS App Store Connect upload for a Poco-built app, signed on the Mac. Build 9 reached VALID.
- [ ] Verify iOS distribution upload, project deployment targets and App Review acceptance.
- [ ] Verify direct SMB-mounted project builds and persistent GitHub workflow dispatch on the Poco.
- [ ] Measure Xcode and guest storage before considering additional macOS stripping. Preserve frameworks, services and files required by Xcode.
- [ ] Verify app update installation preserves the guest and build data.

## Support boundary

The Poco result demonstrates that this specific Android-hosted guest ran Xcode 27.3 and built the tested real projects. It is not an Apple-supported hardware configuration, and it does not establish compatibility for every project or SDK feature. The initial iOS and macOS builds were unsigned. A later macOS Store package was signed on the Mac and uploaded successfully. Guest-side distribution signing and iOS distribution remain separate checks.
