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

- [x] Build signed local 1.0.28 APK/AAB (version code 47) and confirm the APK
  was installed on the Poco.
- [x] Run the ARM64 compile-and-execute smoke test and enumerate Hex Fiend
  windows through the live desktop MCP on the Poco.
- [ ] Complete single-window streaming after granting macOS Screen Recording
  permission to the guest capture helper. The live test returned
  `MACDROID_CAPTURE_PERMISSION_REQUIRED`.
- [ ] Publish 1.0.28 as a GitHub release. The local artifacts are not stored in Git.

- [x] MacDroid 1.0.3 source and documentation, Android version code 21.
- [x] Xcode 27.3 evidence recorded for the iOS 27.3 SDK build path ahead of Apple's April 2027 SDK requirement.
- [x] Build and validate the signed 1.0.3 APK and AAB after the genuine Xcode 27 device-build gate passed.
- [x] Install version code 21 on the Poco over USB/ADB. The package signing certificate matches the installed app, and Android retained the original first-install timestamp during the in-place update.
- [ ] Publish the 1.0.3 GitHub release assets and verify the release page.

## Next validation

- [x] Install version 17 on the Poco and live-test the authenticated root MCP and CLI. The standard ADB install was restricted; the user-confirmed Android Package Installer flow completed the update. `mcp-start` and uid-0 command execution passed.
- [ ] Observe root MCP uptime across idle periods and guest restart. The authenticated service starts on demand; one later status check found it stopped, then a new start succeeded.
- [ ] Test repeat runs, job cancellation, cleanup, and artifact download with representative real iOS and macOS projects.
- [ ] Verify signed `.xcarchive` creation and IPA export with an authorized Apple signing team and provisioning profiles.
- [x] Verify a macOS App Store Connect upload for a Poco-built app, signed on the Mac. Build 9 reached VALID.
- [ ] Verify iOS distribution upload, project deployment targets and App Review acceptance.
- [ ] Verify direct SMB-mounted project builds and persistent GitHub workflow dispatch on the Poco.
- [ ] Measure Xcode and guest storage before considering additional macOS stripping. Preserve frameworks, services and files required by Xcode.
- [x] Verify the 1.0.3 in-place app update preserves the Android app identity and existing data directory. Guest contents were not re-downloaded or modified during the update.

## Remote desktop and guest isolation

### User-visible target

Treat these as two separate features that should work together:

1. **Native-style per-app window on the Mac.** Clicking an ARM64 macOS app in Finder or the Dock transfers it to the Poco when needed, starts it in the macOS guest, and opens a Mac window for that app. The guest does the execution and rendering. The Mac window presents the returned app frame and forwards keyboard, mouse, scroll, resize and close actions. The user should not need to operate the full Android screen for each app. Keep an option for the full guest desktop.
2. **Concurrent macOS and iOS guests.** Keep both guest runtimes alive on the Poco, each with independent process ownership, panel, display, input, files, services and status. macOS Xcode work must continue while an iOS app is open. Stopping, restarting or switching the visible panel for one guest must leave the other running.

The Mac client should feel like a native app window and Finder/Dock launcher. ADB or paired network access provides transport and control. It does not change where the guest app executes. The iOS app window uses the iOS guest panel and the same Mac-side window client.

- [ ] Get single-window frame capture working from the guest. The current window-ID capture call returned an error on the Poco. Evaluate a guest-side display stream or a safe crop from full guest capture, then measure frame rate and input latency.
- [x] Add an authenticated persistent MJPEG transport for iOS panel frames so the Mac viewer reuses one CLI/network request. Device-stream validation remains blocked until iOS firmware is installed and running on the Poco.
- [ ] Forward window-relative mouse, scroll, keyboard, resize and close events to the right guest app. iOS preview clicks and focused keyboard presses now use panel HID; window-specific macOS input, scroll/resize/close, focus and app launch/exit tracking remain.
- [ ] Validate the local Finder launcher against multiple app bundles and show clear transfer, guest-unavailable and launch-error states.
- [ ] Finish and validate simultaneous guest runtimes independently of the Mac app window feature. Source now has dedicated macOS/iOS Android services, guest-scoped worker cleanup, macOS-pinned XcodeServer control, and explicit network MCP targets. Live concurrent validation is still pending iOS firmware provisioning on the Poco.

- [x] Run a real macOS ARM64 GUI app on the Poco and launch it from the Mac through the guest helper. Capture the guest UI and run a separate Android ARM64 ELF through ADB.
- [x] Build a local MacDroid Display Dock launcher for the fast scrcpy profile. USB launch reached the Poco; hardware capture retried at lower resolutions during the demo.
- [ ] Validate the single-window preview in the booted Poco session. The iOS preview now forwards clicks and focused keyboard presses; the macOS window-ID capture path remains unverified on the Poco.
- [ ] Measure continuous iOS stream frame rate, latency, disconnect recovery and input behavior on the Poco after iOS firmware is installed. The source stream is capped at 10 fps and currently exports panel frames, not a cropped app-only surface.
- [x] Add source entry points for Finder and Dock shortcuts for installed guest apps, local ARM64 macOS app transfer, and the iOS preview. Dispatch remains explicit for Android ELF, macOS Mach-O and iOS guest operations.
- [x] Verify local ARM64 bundle transfer and launch on the Poco. The transfer command behind the Finder shortcut launched Hex Fiend from the guest RemoteApps directory and returned its live process ID.
- [ ] Verify iOS panel frames and taps after provisioning.
- [ ] Finish iOS provisioning and validate runtime, input, screenshots and IPA handling on the Poco. The prior firmware download was paused for the macOS demo.
- [ ] Validate separate macOS and iOS runtime ownership. Source changes now use separate Android service processes, guest-root-scoped worker cleanup, and a distinct panel socket per guest. XcodeServer operations explicitly target macOS and network MCP supports explicit `macos`/`ios` targets. Verify concurrent boots, panel/input routing, GPU resource behavior, stop/restart isolation, and a real Xcode build with iOS active. This cannot be confirmed until iOS firmware is installed on the Poco.
- [ ] Extend the ChatGPT plugin with the verified CLI, ADB, MCP and paired-network workflows, source handoff, results, errors and worker session procedures, then update the package and repository documentation.

## Support boundary

The Poco result demonstrates that this specific Android-hosted guest ran Xcode 27.3 and built the tested real projects. It is not an Apple-supported hardware configuration, and it does not establish compatibility for every project or SDK feature. The initial iOS and macOS builds were unsigned. A later macOS Store package was signed on the Mac and uploaded successfully. Guest-side distribution signing and iOS distribution remain separate checks.
