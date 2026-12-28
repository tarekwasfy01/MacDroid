# MacDroid - XcodeServer

## Mirrorcord on the Mac

Mirrorcord is bundled as pinned MIT-licensed source in `upstream/mirrorcord`.
Build and open it locally with `tools/cli/macdroid-mirrorcord setup`. The app
uses the native Mirrorcord engine. macOS may ask for Camera and Microphone
permission. A physical iPhone or iPad must be connected and trusted for USB
capture. For the Android-hosted guest, open Mirrorcord's MacDroid mode:

```sh
tools/cli/macdroid-mirrorcord open-guest -s SERIAL --adb /path/to/adb
```

This opens the iOS panel on the phone and displays guest frames in a Mirrorcord
window. Clicks and physical keys use MacDroid's guest input API. This mode uses
ADB and the VM panel, so it requires neither iPhone pairing nor Developer Mode.
Keep the iOS panel visible on Android while using the mirror. This mode currently
uses repeated JPEG snapshots and supports clicks and physical keys.

After installing a MacDroid APK with host-bridge support, start the paired
bridge with `tools/cli/macdroid-mirrorcord bridge-start -s SERIAL --adb /path/to/adb`.
Then use `tools/cli/macdroid -s SERIAL mirrorcord-host status` (or `install`
or `open`). The same allowlisted operation is available through the
authenticated HTTPS RPC and the `ios_mirrorcord_host` MCP tool. The bridge
only listens on Mac loopback and uses an authenticated ADB reverse connection.
It must be running on the Mac. Developer Mode for a physical iPhone requires
confirmation and a restart on the phone.

The published [version 1.0.1](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/releases/tag/v1.0.1)
includes signed APK and AAB downloads. The current source also supports
building 1.0.28 (Android version code 47). That release was built locally
and installed on the Poco for testing.
MacDroid's Xcode 27.3 build path has completed real iOS and macOS project
builds on the Poco; the evidence and exact limits are documented below.

**An Android Mac VM with an optional remote Xcode build-server mode.** MacDroid lets you use the guest interactively on the phone as a Mac VM, or control build jobs from your Mac over USB/wireless ADB or authenticated HTTPS over LAN/private VPN.

The repository includes the interactive guest launch flow, ADB-facing CLI, project transfer, build-job queue, log and artifact retrieval, Android service integration, and an isolated end-to-end simulation. Both use cases share the Android-hosted guest. A local workspace MCP sidecar provides file and shell control over ADB without a tunnel. On the Poco, Xcode 27.3 built a real user-owned iOS project and a real macOS project, and the returned products and result bundles were checked. See the [real-project run](docs/development/real-project-workflow.md).

## Local MCP

Start **Local MCP server** in the app or run `tools/cli/macdroid -s DEVICE mcp-start`.
Use `tools/cli/macdroid-mcp --serial DEVICE` as a local stdio MCP server.
The authenticated loopback sidecar supports workspace operations and shell
commands with the guest user's permissions. See [local MCP setup](docs/development/local-mcp.md).
The paired HTTPS server also exposes MCP while Local MCP is active. The updated
Poco app returned Xcode version output over this route. Direct SMB project
builds still need an end-to-end check on the mounted share.

## ARM64 execution and Mac windows

The Mac-side launcher can transfer an ARM64 app bundle to the macOS guest
and launch it there. The window viewer is a separate, optional capture path.
For example, with the macOS desktop unlocked and its MCP started:

```sh
./tools/cli/macdroid -s SERIAL mcp-start macos
./tools/cli/macdroid -s SERIAL arm64-test
./tools/cli/macdroid-open-window -s SERIAL /Applications/Example.app
```

Finder and Dock launchers can be created with `macdroid-app-shortcut`;
local app bundles can be transferred with `macdroid-app-transfer`.
The guest's Screen Recording permission is required for individual window
pixels. On the Poco, ARM64 compilation and execution and window enumeration
passed. The single-window stream was blocked by that permission, so end-to-end
window streaming remains unverified. See [display architecture](docs/architecture/arm64-remote-display.md).

## Choose how to use MacDroid

| Mode | How you use it | What it is for |
| --- | --- | --- |
| **Mac VM** | Open MacDroid on Android and start the Mac guest | Use the guest interactively with its on-device interface |
| **XcodeServer** | Connect from your Mac with `tools/cli/macdroid` over ADB or the app's paired HTTPS server | Upload projects, request builds or archives, watch logs, cancel jobs, and retrieve results |

Automatic XcodeServer setup also installs the matching Metal compiler when needed. See [automatic Metal setup](docs/development/automatic-metal-setup.md) for supported builds, storage requirements and recovery.

The full-access guest MCP starts as uid 0 through the MacDroid loader. On the Poco, version 1.0.1 reported `mcp=ready` and its authenticated `id` command returned uid 0. Start it with `mcp-start` when needed; long-running persistence still needs more observation. See [guest MCP access](docs/development/privileged-mcp.md) for control and runtime limits.

The repository includes a private [MacDroid Control ChatGPT Skill plugin](plugins/macdroid-control/) with focused skills for ADB, MCP, CLI, paired HTTPS, build handoffs, ARM64 targets, and the guest worker. The Skill provides instructions; ChatGPT still needs an available local CLI/MCP connection or a securely paired, reachable network server. Download the [MacDroid Control plugin ZIP 1.1.0](plugins/macdroid-control/macdroid-control-1.1.0.zip). See the [Skill setup and limits](docs/development/chatgpt-skill.md).

## iOS guest remote control

When iOS is selected, MacDroid exposes guest status, local IPA transfer to the bundled iDroid installer, one-shot root commands, panel screenshots, touch and HID key input through the same authorized ADB/HTTPS CLI. Its MCP bridge adds matching iOS guest tools, and Android Files can expose the iOS guest root for file management. IPA install is an asynchronous handoff; acceptance and launch still require a live guest check. Use the paired HTTPS endpoint only with its bearer token and certificate pin on a trusted LAN or private VPN. See [iOS remote control](docs/development/ios-remote-control.md) for commands, scope and current limits.

Choose the mode in the app before using it. Mac VM is the default and keeps the interactive guest experience available. Selecting XcodeServer enables real remote build requests from the authorized ADB shell; the CLI status command reports the active mode. Demo jobs remain available for workflow simulation. Both modes use the same guest, so XcodeServer adds remote build control without replacing the regular Mac VM experience. Its build worker already runs without the interactive panel and excludes simulator SDK destinations; the profile report describes the current trimming and storage footprint.

## How it fits together

```text
Mac workstation
  └── macdroid CLI ── ADB over USB or wireless debugging ──┐
                                                          ▼
Android app + authorized build provider + job queue
                                                          │
                                                          ▼
Dedicated macOS guest ── Xcode 27 / SDKs ── build outputs
                                                          │
Mac workstation ◀──────── logs, archives, artifacts ─────┘
```

The authenticated HTTPS transport shares the same project upload, SDK/scheme inspection, resolve, build/archive, logs, cancellation, and artifact download operations as ADB. Start it from **Network access** in the app, then use the displayed URL, bearer token, and certificate pin with `--server`, `--token`, and `--pin` (or `MACDROID_TOKEN` and `MACDROID_CERT_PIN`). For use from another network, connect the phone and Mac to an owner-managed VPN. Do not expose the port directly to the internet. See the [network access guide](docs/architecture/network-access.md).

The home screen shows live firmware download/install progress and offers a confirmed attempt below the estimated storage peak. Firmware download chunks resume after storage errors. A failed firmware install phase restarts after space is freed. The updater checks the latest public GitHub release and opens its page for user-confirmed installation. In-place updates signed with the same app key preserve Android app data, including the installed guest.

## Current capabilities

| Area | Current state |
| --- | --- |
| Interactive Mac VM | Android app installs and launches the on-device Mac guest directly from the home screen |
| Remote XcodeServer workflow | ADB and authenticated TLS network provider with project upload, status, SDK/scheme inspection, build/archive requests, logs, cancellation, and downloads |
| Workflow dispatch | Mac-side JSON runner supports queued uploads or direct Xcode builds from an SMB share mounted in guest macOS |
| Android app identity and English interface | MacDroid branding, custom logo, direct install flow, and MacDroid release-check UI |
| Job handling | Isolated job workspace, queued workers, output collection, and failure handling |
| Workflow simulation | Full local fixture path exercises the client-to-job lifecycle without Apple tools |
| Android target | Galaxy S21 firmware and guest files installed; user confirms the Mac guest now runs on-device |
| Real Xcode 27 execution | Xcode 27.3 (27C47) on the Poco built a user-owned generic iOS Release project (Swift and asset catalog) and a macOS Release project for arm64 and x86_64, including Quick Look extensions. Both were unsigned and returned with result bundles. |
| iOS 27 SDK build path | The real iOS project build used the iOS 27.3 SDK and succeeded without simulator destinations. This validates the build-side path for projects targeting the upcoming SDK requirement. |
| macOS ad hoc signing | Confirmed on the Poco: an ARM64 test app was compiled, signed with `codesign --sign -`, verified with `codesign --verify --strict`, and executed. See [signing evidence](docs/testing/evidence/poco-adhoc-signing-2026-12-27.md). |
| App Store distribution | Verified for macOS STL File Extension 1.0 (build 9). Poco built the universal app; the Mac signed and packaged it, and App Store Connect reported VALID after upload. iOS signed archive/IPA export and App Review remain unverified. See [upload evidence](docs/testing/evidence/poco-macos-store-upload-2026-12-27.md). |

MacDroid brings together a regular interactive Mac VM and an optional remote XcodeServer path. Later work can refine guest startup, unattended operation, resource use, signing, exports, and artifact delivery.

## Quick start

Connect the Android device with USB debugging or paired wireless debugging. Install Android Platform Tools and put `adb` on your computer's `PATH`, or set `ADB` to its executable path. The CLI also discovers the local copy under `build/local-deps/` when present.
Select **XcodeServer** in MacDroid before real server commands.

```sh
./tools/cli/macdroid devices
./tools/cli/macdroid status
./tools/cli/macdroid server-status
./tools/cli/macdroid server-start
./tools/cli/macdroid server-stop
./tools/cli/macdroid guest-status
./tools/cli/macdroid guest-start
./tools/cli/macdroid guest-restart
./tools/cli/macdroid guest-stop
./tools/cli/macdroid server-profile
./tools/cli/macdroid network-status
./tools/cli/macdroid network-start
./tools/cli/macdroid network-info
./tools/cli/macdroid network-stop
./tools/cli/macdroid trim-plan
./tools/cli/macdroid trim-simulators
./tools/cli/macdroid probe
./tools/cli/macdroid sdks

JOB=$(./tools/cli/macdroid upload)
# Finder opens so you can select the project source folder.
./tools/cli/macdroid schemes "$JOB"
./tools/cli/macdroid resolve "$JOB" --scheme App
./tools/cli/macdroid build "$JOB" --scheme App --sdk iphoneos --deployment 17.0
./tools/cli/macdroid archive "$JOB" --scheme App --sdk iphoneos --deployment 17.0
./tools/cli/macdroid export "$JOB"
./tools/cli/macdroid jobs
./tools/cli/macdroid log "$JOB"
./tools/cli/macdroid download "$JOB"
./tools/cli/macdroid clean "$JOB"
```

Select a folder containing one `.xcworkspace` or `.xcodeproj`. If it contains
several Xcode projects, the CLI asks which one to upload. Build caches such as
`DerivedData`, `.build`, and `build-*` folders are skipped. To use the paired
network connection instead of ADB, add `--server "$MACDROID_SERVER"` and keep
the pairing token and certificate pin in local environment variables.

Open **Xcode workflows & SMB** in the Android app to save and run workflows.
The [Android workflow guide](docs/development/android-workflows.md) covers
SMB, public GitHub branch polling, history and remote controls. See the
[workflow guide](docs/development/workflows.md) for Mac-side JSON workflows and
SMB setup, and the [command reference](docs/development/command-reference.md)
for every CLI, MCP, and ADB path. The current device verification status is in
the [real-project workflow](docs/development/real-project-workflow.md).

Use `cancel-all` to stop all active jobs. `clean JOB` deletes one job's uploaded project, derived data, archives, and exported artifacts. `clean-all` removes all stored job data when no build is active, reclaiming guest storage without touching macOS or Xcode files.

Place an `ExportOptions.plist` beside the uploaded project in its source folder for IPA export. The archive must already exist for that job. Distribution signing requires the matching Apple signing identity and provisioning profile to be installed in the guest; MacDroid does not package or transmit private signing keys. Export is local only and rejects an Apple upload destination.

For optional storage trimming, inspect `trim-plan` first. `trim-simulators` checks the guest's Xcode 27 version before deleting only installed CoreSimulator runtime data and volumes. It leaves Xcode, SDKs, macOS system files, and frameworks intact; simulator build destinations are already disabled.

### Install Xcode without signing in on the phone

Download the official Xcode XIP on your Mac from Apple Developer Downloads. Apple may require a free Apple Account for that download. The archive is transferred directly to the guest and its SHA-256 is checked before macOS expands it. Allow space for both the archive and the expanded application.

```sh
tools/cli/macdroid -s DEVICE_SERIAL xcode-import /path/to/Xcode.xip
tools/cli/macdroid -s DEVICE_SERIAL terminal --attach SESSION_ID
```

The same `xcode-import` command works with the paired HTTPS `--server` connection. Keep its token and certificate pin private. The installer refuses to overwrite an existing `/Applications/Xcode.app`. After installation, run `server-start` to verify the selected Xcode. Apple signing and provisioning may still require an account. Imported archives remain in the guest import directory for recovery and can be removed after successful verification.

Use `-s SERIAL` to choose a device when more than one ADB target is connected. With ADB attached, `server-start` selects XcodeServer mode, checks Apple's current App Store Xcode version, starts the network endpoint, and returns pairing credentials—no mode-selection tap is needed. If Xcode is missing or out of date, the response says so; after the account holder installs the latest Xcode in the guest, running `server-start` again verifies the version and automatically removes unused simulator runtime data. Apple Account sign-in remains a one-time App Store step. Xcode build workers start headlessly on demand; `guest-start` launches the interactive Mac VM separately. `server-stop` cancels active builds, shuts down any guest session, then stops the endpoint. Save the token and certificate pin locally and keep them private:

```sh
MACDROID_TOKEN="<pairing-token>" MACDROID_CERT_PIN="<sha256-pin>" \
  ./tools/cli/macdroid --server "https://<phone-ip>:8765" status
```

The same options work for `upload`, `schemes`, `resolve`, `build`, `archive`, `export`, `jobs`, `cancel`, `cancel-all`, `clean`, `log`, and `download`. Add `--demo` to an action to exercise it against fixture data; demo output is explicitly marked as simulation. Network access is intended for a private LAN or VPN, not a public port-forward.

### Guest screen over ADB

Choose a profile in MacDroid under **Display streaming**, then run `./tools/cli/macdroid -s DEVICE screen --open-app`. The app profile is read over ADB by the CLI. Fast uses H.264 at 1280 px, 60 fps and 8 Mbit/s; High quality uses H.264 at 1920 px, 60 fps and 12 Mbit/s; HEVC uses H.265 at 1600 px, 60 fps and 6 Mbit/s. Audio is off and video buffering is disabled. HEVC availability and latency depend on the Mac's decoder. Per-session overrides are available with `--max-size`, `--max-fps`, `--video-bit-rate`, and `--video-codec`. The computer keyboard is sent as a physical keyboard. The Android on-screen keyboard stays hidden during the session, and the CLI restores the previous Android setting when the viewer closes.

### ARM64 runner targets

The source CLI and MCP bridge now dispatch commands to Android over ADB, the macOS guest, or the iOS guest. Android host commands include status, package listing, app launch/install/removal, screenshots, a one-shot shell, and execution of local ARM64 Android/Linux ELF files. Android shell runs as the ADB `shell` user; `--as-root` uses an existing `su` only when the device provides it. Wireless ADB can use a trusted LAN or private VPN. Android userspace is not a separate Linux guest. See [ARM64 runner targets](docs/development/arm64-runners.md). These CLI/MCP changes are source-only until the next test package is built.

## Development and verification

Run the workflow simulation with JDK 17, Python 3.9 or later, and `tar`:

```sh
bash tests/test.sh
```

For a connected phone, `tools/android/device-preflight.sh` reports the current app/provider and storage state without installing anything. `tools/android/build-preflight.sh` verifies the external Android/JDK inputs without packaging. Release 1.0.1 records real Xcode 27.3 project builds on the Poco; its APK and AAB are Android-signed with the existing MacDroid release key.

The test uses a local ADB/Binder fixture and Java job engine. It covers project upload, SDK and scheme discovery, build/archive/export requests, streamed logs, downloads, failed jobs, cancellation, queue progression, and separation from the real workspace. It does not launch Apple tools or produce a real Xcode build or valid IPA. The recorded fixture transcript is in [simulation evidence](docs/testing/evidence/simulation.log).

The ready-to-upload smoke project at [fixtures/xcode](fixtures/xcode/README.md) covers Swift, Objective-C, asset catalogs, Metal, generic iOS builds, and macOS builds without simulator destinations. See [development setup](docs/development/build.md), [host and toolchain constraints](docs/development/host-constraints.md), the [XcodeServer test profile](docs/development/server-profile.md), [architecture](docs/architecture/overview.md), [research findings](docs/research/README.md), and the [project roadmap](ROADMAP.md).

## Upstream and licensing

MacDroid-authored source in this repository is licensed under GPL-3.0-or-later;
the full text is in [LICENSE](LICENSE). The app includes code and components
derived from iDroid, which is GPL-3.0-or-later. Redistributing the app requires
preserving applicable notices and making the corresponding source and license
terms available. Other bundled components retain their own licenses in
[the license index](licenses/README.md). Apple Xcode, macOS, and Apple SDKs are
separate proprietary software and are not included in MacDroid's source or
release packages.

MacDroid builds on the open-source Android guest project [tiann/iDroid v0.12.0](https://github.com/tiann/iDroid/tree/v0.12.0), licensed under GPL-3.0-or-later. The v0.11.0 Turnip changes enable Adreno 619, and v0.12.0 adds newer GPU libraries, persistent translated pipeline caches, and render-path improvements. MacDroid iOS performance on the Poco still needs a measured before/after run. The upstream archive is intentionally not stored in this repository; [upstream instructions and attribution](upstream/iDroid/README.md) identify the pinned source and explain how a developer can obtain it locally. The upstream GPL, dependency license bundle, AEA MIT license, GPU notices, and trademark notice are included in [the license index](licenses/README.md). MacDroid has its own app name, package identifier, CLI, service, and logo.

The Xcode guest and Apple SDKs are separate software governed by Apple's terms. Read the [release notes](docs/development/release.md) before creating distributable packages.

The [historical alpha notes](docs/releases/1.0.0-alpha.1.md) document the earlier S21 test APK and its limitations.

## Project structure

```text
app/src/main/java/dev/macdroid/s21/  Android app and build service
docs/                                Research, architecture, workflows, commands, evidence
licenses/                            MacDroid and upstream license texts
tests/                               Workflow fixtures and tests
tools/android/                       Android preparation and packaging scripts
tools/cli/                           Mac-side ADB, HTTPS, MCP and workflow clients
upstream/iDroid/                     Upstream references, retrieval, and notices
```

MacDroid-authored source files include a `Copyright (c) 2026 Tarek Wasfy` notice. Upstream files retain their original attribution and license notices.

## Privacy

[Privacy Policy](https://tarekwasfy01.github.io/MacDroid---Xcode-27-Runner-on-Android/privacy-policy.html) · [Policy source](PRIVACY_POLICY.md)
