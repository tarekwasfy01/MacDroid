# Screen and diagnostics recipes

## Pocket Planetarium on iOS

Call `capture_guest_screen` with target `ios`. A successful call returns an
MCP image. With paired HTTPS it requires a reachable phone and a connected
iOS panel. If capture fails, read `ios-status` and `ios-render-status`
through the CLI. A running guest and a connected panel are separate states.

```sh
tools/cli/macdroid -s DEVICE ios-status
tools/cli/macdroid -s DEVICE ios-render-status
tools/cli/macdroid -s DEVICE ios-store-screenshot
```

The last command needs the paired Mac desktop receiver. It saves locally using
the receiver's store formatting rules. Inspect dimensions and content before
submitting. MCP image capture alone does not save to the Desktop.

## Cinnamon Observatory on macOS

Use `tools/cli/macdroid-remote -s DEVICE windows` to discover a visible
window ID. Call `capture_guest_screen` with target `macos` and that ID.
The desktop helper needs Screen Recording permission in the guest. The
window must be visible. A helper returning metadata does not prove pixels
were captured. Approve the permission in macOS if requested.

For the whole Android display use target `android` or
`tools/cli/macdroid -s DEVICE screen --screen-profile sharp`. The latter
opens scrcpy locally and needs ADB and scrcpy. ADB screenshot does not imply
macOS window capture permission.
