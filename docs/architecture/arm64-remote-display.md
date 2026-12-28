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
