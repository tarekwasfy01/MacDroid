# Xcode hosting and first-run installation

## Findings

Apple's current Xcode 27 line requires macOS Tahoe 26.6 or later and runs only on Apple-silicon Macs ([Xcode 27 release notes](https://developer.apple.com/documentation/Xcode-Release-Notes/xcode-27-release-notes), [system requirements](https://developer.apple.com/xcode/system-requirements/)). The Poco is a Snapdragon 695 / Adreno 619 Android device. Its guest reports macOS 27.2.1, but that does not make the Snapdragon host Apple silicon. Xcode 27 compatibility in this guest is unverified and outside Apple's stated hardware support.

The separate Xcode Command Line Tools package is not a minimal substitute: Apple says `xcodebuild` and `xctrace` ship with Xcode, not the Command Line Tools package ([Apple command-line tools guide](https://developer.apple.com/documentation/xcode/installing-the-command-line-tools/)).

Xcode's download still has an authenticated Apple path. A headers-only request to the official Xcode 27.3 archive URL from the Mac host redirected to Apple's `/unauthorized/` page without an authenticated Developer session. In the Poco guest, the App Store showed “Cannot Connect.” The Android side can query public App Store metadata and reports Xcode 27.3, but it cannot reuse that metadata request to obtain the protected installer. The current Poco test state is macOS root present, `xcodebuild` absent, about 26.9 GB free, and the authenticated MacDroid network server running.

## Existing build options

| Route | What it provides | Fit for MacDroid |
| --- | --- | --- |
| [Xcode Cloud](https://developer.apple.com/xcode-cloud/) | Apple's hosted build and test service. Apple Developer Program membership includes 25 compute hours per month. | Supported cloud builds, but not a user-managed Xcode server running on the Poco. Integration would need App Store Connect and repository workflow setup. |
| [GitHub-hosted macOS runners](https://blog.github.com/changelog/2026-07-16-xcode-27-runner-image-now-in-public-preview/) | An `xcode-27` runner image on hosted arm64 macOS hardware. | The closest automatic Xcode 27 backend. MacDroid could dispatch GitHub Actions and collect artifacts while Android handles the control UI and device connection. GitHub account access and Actions usage limits apply. |
| [MacStadium Orka](https://www.macstadium.com/orka) or a self-hosted Apple-silicon Mac agent | Managed macOS virtualization or an agent on real Mac hardware. Buildkite documents self-hosted macOS agents separately from hosted Macs ([Buildkite macOS agents](https://buildkite.com/docs/agent/self-hosted/install/macos)). | Best fit when a private, persistent Xcode server is required. The compute host must be a supported Mac; Android can manage it remotely. |

## Recommended product boundary

Keep the Android app responsible for guest management, authenticated networking, project handoff, status, and artifact retrieval. Treat an on-device Xcode worker as an experimental backend until Xcode 27 installs, passes Apple's hardware checks, and builds a real project on the Poco. Add a supported remote worker backend for GitHub Actions or a privately hosted Apple-silicon Mac if the local Xcode check fails.

For a first-run Xcode workflow, MacDroid can detect the current App Store version, show storage and compatibility checks, start the server, verify the installed version, and trim simulator runtime data after an exact version match. The account holder must still complete Apple's sign-in and installation step. Do not fake the Apple-silicon identity or free-space values. Keep Xcode, SDKs, compilers, and required macOS frameworks intact when trimming the server profile.

## XIP installer reuse

The companion [Intel-Hao-Xcode27 installer](https://github.com/tarekwasfy01/Intel-Hao-Xcode27---Xcode-27-on-Intel-MacOS-26) already provides a useful upstream pattern: cache a pristine Apple XIP, obtain it through a checksum-pinned `xcodes` helper when needed, retain the archive for recovery, install it, and verify the resulting Xcode version and build. Its Xcode path falls back to Apple's interactive account authentication when a direct XIP URL is unauthorized. MacDroid should adapt that download and install flow to a guest-side first-run setup task, with visible progress, resumable completed-artifact reuse, real free-space preflight, and post-install `xcodebuild -version`/SDK checks.

MacDroid stages the checksum-pinned `xcodes` 2.2.1 helper in the guest and exposes an interactive guest PTY through ADB, paired HTTPS and the CLI. Apple Account and two-factor prompts can be answered in that terminal; MacDroid does not save those values. The linked project is an Intel compatibility installer and embeds its Hao runtime into Xcode. That runtime and its Intel-specific modifications are not part of MacDroid. Apple Xcode itself is downloaded from Apple and is not bundled. The Poco has run Xcode 27.3 and completed real iOS and macOS project builds. This does not verify the separate XIP download or unattended install flow. See [the Poco build evidence](../testing/evidence/poco-real-projects-2026-12-26.md).
