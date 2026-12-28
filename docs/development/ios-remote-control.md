# iOS guest remote control

MacDroid exposes the selected iOS guest through its authorized Android provider. The control scope is the iOS guest filesystem and processes; it does not grant Android root. The root shell command is intentionally powerful and must only be used over authorized ADB or the paired certificate-pinned HTTPS service.

## CLI over USB or wireless ADB

```sh
tools/cli/macdroid -s DEVICE ios-status
tools/cli/macdroid -s DEVICE ios-exec 'id'
tools/cli/macdroid -s DEVICE ios-exec 'launchctl list'
tools/cli/macdroid -s DEVICE ios-screenshot > ios-screen.jpg
tools/cli/macdroid -s DEVICE ios-tap --x 0.5 --y 0.5
tools/cli/macdroid -s DEVICE ios-key --page 7 --usage 40
tools/cli/macdroid -s DEVICE ios-install ./build/MyApp.ipa
```

Tap coordinates are normalized to the guest panel from 0 to 1. `ios-key` accepts HID page 7 (keyboard) or 12 (consumer), and can hold `--shift`, `--control`, `--alt`, or `--command` for one keyboard press. `ios-exec` runs a bounded one-shot `/bin/sh -c` through the iOS guest runtime, with a default 300 second client timeout and an 1800 second maximum.

## Network and MCP

Start **Network access** in MacDroid while iOS is selected. The service uses TLS with a pinned certificate and a bearer token. Keep the token and pin in the local environment, and route remote networks through an owner-managed VPN. The same IPA action transfers the file over ADB or the paired HTTPS service, then hands it to the bundled iDroid installer.

```sh
export MACDROID_TOKEN='value copied from MacDroid'
export MACDROID_CERT_PIN='SHA-256 pin copied from MacDroid'
tools/cli/macdroid --server "$MACDROID_SERVER" ios-status
tools/cli/macdroid --server "$MACDROID_SERVER" ios-exec 'id'
tools/cli/macdroid --server "$MACDROID_SERVER" ios-screenshot > ios-screen.jpg
tools/cli/macdroid --server "$MACDROID_SERVER" ios-install ./build/MyApp.ipa
tools/cli/macdroid-mcp --server "$MACDROID_SERVER"
```

The MCP bridge advertises `ios_status`, `ios_install_ipa`, `ios_run_as_root`, `ios_screenshot`, `ios_tap`, and `ios_key`. `ios_install_ipa` takes a local `.ipa` path and hands it to the iDroid installer. Select and start the iOS guest first; complete any install prompt shown by MacDroid. Network MCP calls use the same paired TLS service and token as the CLI. Over ADB, the same bridge is `tools/cli/macdroid-mcp --serial DEVICE`.

A direct client connected to the Android `/mcp` endpoint can upload first with an authenticated `PUT /ios-ipa/{32-character-lowercase-transfer-id}` request (content length 1 byte to 2 GiB), then call `ios_install_staged_ipa` with that `transfer_id`. The Mac-side `ios_install_ipa` tool wraps both steps for a local IPA path.

## Screen and files

`ios-screenshot` copies one frame directly from the iOS panel link and returns JPEG bytes; it does not capture Android's whole display. For an app-style Mac window, create the **iOS on Poco** Finder shortcut with `tools/cli/macdroid-app-shortcut -s DEVICE --ios "$HOME/Applications/iOS on Poco.app"`. The preview window sends clicks and focused keyboard presses back through `ios-tap` and `ios-key`. Frames are polled as individual screenshots over the existing command transport; this is not a continuous low-latency video stream. For the full Android screen, use `tools/cli/macdroid -s DEVICE screen --open-app` with scrcpy.

On iPhone guests, the panel follows Android's user rotation mode. With Android rotation locked in portrait, the panel remains portrait even when iOS reports its own rotation as unlocked. Enable Android auto-rotate to let the panel follow sensor rotation. This prevents the iOS guest's unlocked state from forcing the Poco panel into landscape.

Android's Files picker exposes a root named **iOS system root** in addition to the user and Files app roots. It provides read/write access inside the guest root filesystem. Changes to system files can prevent the iOS guest from booting. The app's **Install IPA** picker and the CLI/MCP `ios-install` action hand packages to the same bundled installer. Install processing is asynchronous; a successful handoff means the installer received the file, not that iOS accepted or launched the app.

MacDroid targets the Poco through ADB or paired HTTPS. Use `ios-status` to check both `running` and `panelConnected`. A running guest can answer the runtime probe before an Android panel attaches. Screenshots, the live preview, taps, and keyboard input require that panel connection.

Run `tools/cli/macdroid -s DEVICE ios-open` to bring the iOS panel to the foreground on the Poco. The ADB iOS viewer requests this when it opens. The paired HTTPS viewer reconnects if its stream disconnects.

For Apple-native display mirroring, the pinned upstream supports Screen Mirroring from the iOS Control Center to an AirPlay receiver. Enable AirPlay Receiver on the Mac and use the same local network. This path provides display mirroring, while MacDroid handles IPA transfer and input. MacDroid has yet to verify the AirPlay connection on the Poco. See the [iDroid release notes](https://github.com/tiann/iDroid/releases/tag/v0.12.0).

Apple Device Hub and `devicectl` use Apple's device pairing and discovery. `simctl` starts Apple's simulator runtimes. MacDroid has no integration with either path for its iOS guest. Use device builds and the MacDroid IPA installer for the guest workflow. See [Apple's command-line device guide](https://developer.apple.com/documentation/xcode/interacting-with-devices-using-the-command-line).

## Current limits

- Commands are one-shot guest-runtime processes. They can inspect and change the persistent guest filesystem but are not an interactive persistent iOS PTY.
- Screenshot and panel input require the guest screen to be open in MacDroid.
- IPA transfer is limited to 2 GiB and requires the iOS guest to be installed and selected. Actual installation, signing acceptance and app launch still need a live guest check.
- A successful compile does not prove iOS guest installation, panel transport, app installation, or remote network behavior. Record those separately after live Poco checks.
# App Store screenshots

The iOS panel's **Store shot** button sends the selected guest frame to the
Mac over ADB reverse. The Mac receiver listens only on loopback port 18769
and saves JPEGs in `~/Desktop/MacDroid App Store Screenshots`. It scales
portrait frames to 1290 × 2796 and landscape frames to 2796 × 1290.
The source is the guest panel resolution, so scaling cannot add detail.
Check the result visually before submitting it to App Store Connect.

Start the receiver on the Mac with
`python3 tools/remote-desktop/ios-screenshot-receiver.py /path/to/adb SERIAL`.
It maintains the ADB reverse mapping while connected. The iOS panel must be
open and selected for capture. The CLI can also save directly over ADB or
paired HTTPS without the receiver using
`tools/cli/macdroid -s SERIAL ios-store-screenshot`. The MCP tool is
`ios_store_screenshot`. On-device button and Android-hosted MCP require the
ADB reverse connection.

Apple's supported screenshot dimensions are documented at
https://developer.apple.com/help/app-store-connect/reference/app-information/screenshot-specifications

Use `tools/cli/macdroid -s SERIAL ios-render-status` to inspect iOS-specific
GPU probe and host logs. GPU availability depends on the device and driver.
MacDroid's reduced iOS display profile uses 320 logical points at 2× and caps
the requested refresh rate at 30 Hz. Changing the runtime profile requires
an iOS guest restart. No GPU capability checks are bypassed.
