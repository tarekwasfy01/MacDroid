# ARM64 guest and remote display

## Current execution and display path

The Android device is the ARM64 host for the iDroid macOS guest. Programs opened
inside that guest execute there. The guest GPU's display buffers are presented
by MacDroid's native `DisplayLink` surface on Android. When that GPU path is
active, `PanelLink` tells the guest not to send duplicate RGBA frames to the
Java bitmap renderer.

For a Mac-side window, the supported path is authorized ADB plus scrcpy. The
phone encodes its displayed Android surface and scrcpy presents it in a native
window on the Mac; keyboard input uses the physical keyboard path. This mirrors
the MacDroid guest UI on the phone. It does not transparently redirect arbitrary
process launches from the host Mac into the Android guest.

The MacDroid home screen has source support for Fast, High quality, and HEVC
display profiles. The CLI reads the chosen profile over ADB and passes size,
frame-rate, bitrate, codec, and zero-buffer settings to scrcpy. The Poco's
advertised encoders include Qualcomm hardware H.264 and H.265. The HEVC profile
still needs a Mac-side decoder latency comparison. These profile changes have
compiled as Android source; they have not yet been packaged or installed on the
phone.

## What a direct guest-only stream needs

### Finder launchers and the native-style window target

Create a Mac launcher for a local ARM64 app, an app already installed in
the guest, or the iOS panel. Start the intended guest and its control
service before opening a launcher. The launchers can be kept in the Dock.
The intended user flow is an app-specific Mac window that looks and behaves
like a local Mac window. Execution and rendering happen in the guest on the
Poco. The Mac client returns the rendered app surface and sends input to the
guest. A full-desktop window remains available as a separate view.

```sh
tools/cli/macdroid-app-shortcut -s SERIAL --local-app /path/to/ARM64.app "$HOME/Applications/ARM64 on Poco.app"
tools/cli/macdroid-app-shortcut -s SERIAL --guest-app /Applications/Example.app "$HOME/Applications/Example on Poco.app"
tools/cli/macdroid-app-shortcut -s SERIAL --ios "$HOME/Applications/iOS on Poco.app"
```

The current local-app launcher checks for the ARM64 slice, transfers the signed
bundle over an authorized ADB connection, and verifies the archive digest
in the macOS guest before opening the app there. The generated Finder shortcut
looks up the foreground window by the guest app's bundle path and opens it in
the AppKit viewer on the Mac. The iOS
viewer forwards clicks as taps and focused keyboard presses, including Shift,
Control, Option and Command, through the iOS guest HID panel. With paired HTTPS
credentials it keeps one authenticated request open to `/ios-stream` and
receives bounded 10 fps MJPEG frames from the iOS panel. This stream is not yet
fully verified on the Poco. The ADB-only
`ios-screenshot` command remains available as a single-frame fallback.

Open the persistent iOS viewer through the paired network service:

```sh
swift tools/remote-desktop/WindowViewer.swift "$PWD/tools/cli/macdroid" \
  --server "$MACDROID_SERVER" --token "$MACDROID_TOKEN" \
  --pin "$MACDROID_CERT_PIN" ios
```

Keep the bearer token in the environment rather than saving it in a Finder
shortcut. The server must be running, the iOS guest selected, and its panel
open. Closing the viewer terminates its streaming CLI connection.

For ADB connections, `macdroid-open-window` now starts a guest-side window
capture loop and forwards JPEG frames through a temporary, private ADB reverse
connection to the AppKit viewer. This requires Screen Recording permission in
the guest. The stream captures only the selected window and stops when the
viewer closes. Clicks and text use the existing desktop helper. Resize and
close forwarding are not implemented. Paired HTTPS connections still use the
single-frame preview path.

On the Poco with 1.0.28, ARM64 compilation and execution passed. A live MCP
probe identified Hex Fiend windows using WindowServer metadata. Capture
returned `MACDROID_CAPTURE_PERMISSION_REQUIRED`. The user must approve Screen
Recording for the guest capture helper in macOS Settings. The stream runs
capture in the GUI session and reports guest errors if no frame arrives.
The AppKit viewer and fallback pass Swift type checking. Delivery of an
individual frame from the Poco remains unverified.

```sh
tools/cli/macdroid-remote -s SERIAL build-input
tools/cli/macdroid-remote -s SERIAL windows
swift tools/remote-desktop/WindowViewer.swift "$PWD/tools/cli/macdroid-remote" -s SERIAL WINDOW_ID
```

Use the window ID from `kCGWindowNumber` and confirm the owning application
before opening the preview. The installed guest tools must include the
`windows` action. The booted guest desktop needs permission to capture the
requested window. Replace `-s SERIAL` with `--server "$MACDROID_SERVER"` for
paired HTTPS and supply the existing token and certificate pin in the local
environment.

The current native GPU path does not expose a guest-only pixel stream through
`PanelLink`: with `DisplayLink` loaded, the kernel presents GPU buffers directly
to the Android surface and suppresses duplicate bitmap frames. A VNC server
that only consumes `PanelLink.onFrame` would therefore have no frames on this
path. It would need a separate capture/export point from the native guest
surface, or a hardware encoder attached to a mirrored surface, plus an
authenticated transport and input mapping. That work is distinct from ordinary
scrcpy profile tuning.

The existing `tools/remote-desktop/guest.sh` and `tools/cli/macdroid-remote`
control the macOS desktop session through the guest MCP. They provide
status, app launch, screenshots and input helpers; they are not a live VNC
stream. The exact current features and this boundary should stay visible until
a direct stream is implemented and measured.

## Coprocessor boundary

The on-device guest can run ARM64 software and the XcodeServer worker can invoke
guest `xcodebuild`. The host Mac does not yet have a transparent ARM64 binary
redirection layer. A practical first step is explicit guest launch and the
scrcpy window; automatic per-process redirection would need a host launcher or
runtime integration and is not provided by ADB alone.

## Running macOS and iOS side by side

The current app has separate Android runtime services and guest roots for
macOS and iOS. A live Poco status check reported both guest runtimes as
running at once. The UI still selects one panel at a time, and that status
does not prove that both displays stay attached or responsive together.
Independent stop/start and mixed-load behavior still need live validation.

The iPhone panel now follows Android's rotation mode. With Android rotation
locked in portrait, an unlocked iOS guest no longer overrides the panel with
`FULL_SENSOR` and rotates the Poco display to landscape. Enable Android
auto-rotate when sensor-driven rotation is wanted. This behavior is applied
through the pinned-source preparation step in `tools/android/prepare.py`.
