# XcodeServer test profile

MacDroid prepares the server path as a lightweight execution profile on the same macOS guest used by Mac VM mode. It is not a second, destructive macOS installation.

## What is already minimized

- The pinned iDroid firmware preparation code prunes a set of hardware-specific, cloud, telemetry, and background startup jobs from the macOS launchd configuration. It records the applied revision at `System/Library/xpc/.launchd.pruned`.
- The Android build worker starts the guest loader with `--panel-port 0`, so remote jobs do not start the interactive panel bridge.
- The Mac CLI accepts only `iphoneos` and `macosx` SDKs. Builds use generic iOS or macOS destinations, so simulator builds are excluded.
- The queue runs one remote build at a time; each Xcode invocation uses two compiler jobs to limit memory use on the S21.

This keeps the interactive Mac VM mode available while offering a low-overhead remote build path. System frameworks, launchd, XPC, Foundation, Security, and the Xcode installation remain intact because the real Xcode 27 workload has not yet been validated on the device.

## Inspect the profile from the Mac

After installing a build containing the current provider, connect over ADB and run:

```sh
./tools/cli/macdroid guest-status
./tools/cli/macdroid guest-diagnostics
./tools/cli/macdroid guest-start
./tools/cli/macdroid guest-restart
./tools/cli/macdroid guest-stop
./tools/cli/macdroid server-profile
./tools/cli/macdroid probe
./tools/cli/macdroid sdks
```

`server-profile` reports the macOS root, Xcode binary, applied firmware-pruning stamp, panel setting, simulator-runtime data directories, and available storage. It is a read-only inventory. `probe` verifies the actual Xcode major version, and `sdks` checks the SDK list.

`profileReady` describes the filesystem prerequisites only.
`previousRealBuild` reports whether a successful real build result is still
recorded in the job queue. A recorded result does not verify the current
toolchain after changes. Simulation is reported separately.

`guest-diagnostics` reports whether the panel socket answers, the selected CPU rendering state, and bounded tails of the GPU probe, GPU host, and guest kernel logs. `guest-network-check` performs a credential-free HTTPS request from inside macOS to Apple's App Store lookup and reports only its HTTP status, remote address, TLS result, and exit status. `server-start` selects XcodeServer mode, checks Apple's latest public Xcode version, and starts the HTTPS listener. If Xcode is missing or stale, it resolves Apple's login and download hosts through Android's network and refreshes only those host entries in the guest `/etc/hosts`, then stages a checksum-pinned ARM64 Xcodes 2.2.1 helper. The MacDroid helper stops before the password prompt if Apple's federated-account probe returns no HTTP response; it does not mistake a transport failure for a non-federated account. The bundled HTTP-service patch preserves the underlying URLSession transport error when no HTTP response arrives. Valid federated responses retain the upstream browser flow. Before sign-in, it fetches the current public `widgetKey` from Apple's HTTPS `/logout` redirect and writes it to XcodesLoginKit's documented cache with mode 0600. The key is not a user credential; MacDroid does not save Apple Account passwords or two-factor codes. The installer opens an interactive terminal for Apple Account and two-factor prompts. `xcode-install` starts the same installer directly; `xcode-tools` verifies the staged helper. Run `server-start` after installation to verify the selected Xcode and SDKs and finish server preparation. The helper is licensed under MIT; the upstream source revision and MacDroid patch are documented in [upstream/xcodes](../../upstream/xcodes/README.md), and the MIT notice is in [third-party licenses](../../THIRD_PARTY_LICENSES/xcodes-MIT.txt). Apple Xcode is downloaded from Apple and is never bundled.

The terminal API is a full interactive shell inside the macOS guest, protected by ADB caller authorization or the server's paired bearer token and pinned TLS connection. Use `macdroid terminal` for an interactive CLI, `macdroid terminal --attach SESSION` to connect to an existing session, or `terminal-start`, `terminal-read`, `terminal-write`, and `terminal-stop` for discrete control. The Mac SwiftUI controller also has install, start, send, read, and stop controls. Treat the pairing token as shell access to the guest and keep the server on a trusted LAN or owner-managed VPN. Xcode 27 requires macOS Tahoe 26.6 or later and Apple silicon; MacDroid reports compatibility and build failures without spoofing guest identity. The HTTPS API is intended for a private LAN or owner-managed VPN.

Manage the HTTPS listener from the Mac over USB or wireless ADB:

```sh
./tools/cli/macdroid network-status
./tools/cli/macdroid network-start
./tools/cli/macdroid network-stop
./tools/cli/macdroid network-info
./tools/cli/macdroid server-status
./tools/cli/macdroid server-start
./tools/cli/macdroid server-stop
```

Starting from a stopped state requires ADB because the HTTPS listener cannot receive its own start request. `network-start` and `server-start` print the pairing URL, bearer token, and certificate pin; `network-info` prints them again while the service is running. On Android 16 and newer, grant MacDroid Local network access once in the app before using the Mac command. Save the token locally and keep it private. `server-stop` cancels active builds, stops any interactive guest session, then closes the listener after the response returns. When the listener is available, server lifecycle commands also work over authenticated HTTPS.

The app also provides **Start XcodeServer** and **Stop XcodeServer**.
Starting from the app requests Local MCP after the network server starts.
Starting through the CLI retains the separate app/ADB authorization for MCP.
**Check Xcode & FSEvents** installs the bundled versioned diagnostic helper
in the guest workspace and runs it in the isolated worker. The equivalent CLI
action is `macdroid fsevents-check` over ADB or paired HTTPS. A nonzero
result means the check failed. It does not repair the guest or certify a build.

## Test order for both modes

1. Select **Mac VM**, prepare the guest, and verify its ordinary interactive launch.
2. Run `server-start` from the Mac (which selects **XcodeServer** automatically), then verify `server-status`, `server-profile`, `probe`, and `sdks` through ADB or HTTPS.
3. Upload the small smoke project, resolve its scheme, and build for generic `iphoneos` and `macosx` destinations.
4. Verify Swift, Objective-C, asset-catalog, and Metal build phases, archive creation, IPA export with project `ExportOptions.plist`, log streaming, cancellation, and artifact download.
5. Record memory, disk use, build duration, and loader output. Compare the same guest in interactive and panel-off modes.

For distribution signing, install the project's matching signing identity and provisioning profile in the macOS guest before archive/export. MacDroid intentionally excludes private keys, `.p12` files, and provisioning profiles from ordinary project upload. Export only creates local artifacts; Apple upload destinations are rejected by the server.

## Further trimming

`trim-plan` reports the logical size of installed CoreSimulator runtime data and volumes. `trim-simulators` is the explicit apply action; it first verifies that the guest's `xcodebuild -version` reports Xcode 27, then deletes only those two runtime-data directories. This removal is not reversible and disables simulator use, which the server profile already excludes. It does not remove Xcode, SDKs, developer frameworks, macOS system apps, or XPC services. Preserve those components for Xcode and guest boot.

## Smoke-project validation status

The checked-in project structure, shared-scheme XML, and asset-catalog JSON pass local format checks. A host build attempt with Xcode 26.5 stopped before project loading because the Intel Mac's `IDESimulatorFoundation` plug-in required an ARM64e `CoreSimulator` binary. This is a host toolchain mismatch, not a result from the S21 guest. It also shows why the simulator app and runtimes must be distinguished from Xcode's own plug-in/framework dependencies. The fixture still needs to be built by original Xcode 27 inside the prepared guest.

The full Android Java source tree, including the selected modes and profile report, has compiled from the pinned upstream v0.11.0 tree against Android API 37. The local workflow simulation also exercises the smoke project's upload, scheme lookup, dependency resolution, generic iOS/macOS build requests, archive request, and result download. These are source and protocol checks; neither starts Xcode in the phone's guest.
