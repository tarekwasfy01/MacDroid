# MacDroid Control for macOS

MacDroid Control is a native SwiftUI companion for the XcodeServer CLI. It can inspect ADB devices, start and stop XcodeServer and the guest, inspect the server/network profile, manage HTTPS pairing, upload projects, inspect schemes and SDKs, probe Xcode, build, archive, export an IPA, browse jobs, stream command output while requests run, retrieve logs/artifacts, clean one or all completed job workspaces, cancel builds, and inspect or trim simulator data.

The app invokes the checked-in Mac CLI without a shell. The ADB executable can be selected in the connection settings (or resolved from `PATH` when left blank). The pairing bearer token is stored in the macOS Keychain; the HTTPS certificate pin and endpoint are stored in the app's preferences. The app does not bundle signing keys or provisioning profiles.

## Build

On a Mac with Xcode command line tools and Swift 5.9 or later:

```sh
./tools/macos/build-control-app.sh
open "outputs/MacDroid Control.app"
```

The app bundles `tools/cli/macdroid`. ADB actions require Android Platform Tools on the Mac and an authorized phone. The first server start requires the Android local-network permission to have been granted once in MacDroid. Select ADB transport and use **Start XcodeServer** to bootstrap the HTTPS server; the app stores the returned pairing token in Keychain and switches to HTTPS. In HTTPS mode, the ADB recovery controls remain available for server startup, shutdown, and pairing/network status if the listener is unreachable.

## Guest display

Select **Open guest window** in MacDroid Control, then select **Start Mac** in
the mirrored phone window. The viewer carries video, mouse and keyboard events
over the authorized ADB connection. It mirrors the phone's foreground screen.
The equivalent CLI command is `tools/cli/macdroid -s DEVICE screen --open-app`.
The viewer uses [scrcpy](https://github.com/Genymobile/scrcpy) over USB or
wireless debugging. Install scrcpy on the Mac, or provide its official extracted
macOS directory at build time via `MACDROID_SCRCPY_DIR` to bundle it.

Use the MCP controls to start or stop guest file and shell access. A local
MCP client can connect with [the stdio bridge](../docs/development/local-mcp.md).
With MCP running, **Test ARM64** compiles, links and executes a small macOS
arm64 program on the phone. The CLI equivalent is `macdroid -s DEVICE arm64-test`.

The current minimal server profile avoids launching the interactive panel for build workers, prunes selected nonessential launchd jobs during guest preparation, excludes simulator build destinations, and offers `trim-simulators` to remove installed simulator runtime data after an Xcode 27 version check. Review the plan before applying it. The trim action keeps Xcode, SDKs, frameworks, and macOS system files. Broader system-file removal is not enabled because the guest has not passed real Xcode 27 build validation and Xcode relies on system services and frameworks.

## Limits

The macOS UI controls the same job engine as the CLI; it does not make an Xcode 27 toolchain appear on the phone. Real Xcode builds, signing, and export must be validated on the Android guest. The app's simulation output is clearly marked and is not a valid IPA.
