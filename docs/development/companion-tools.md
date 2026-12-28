# Companion commands

Paths are relative to the repository root. Use `-s SERIAL` for ADB and
`--server URL` where listed for paired HTTPS. Credentials for paired
connections are read from `MACDROID_TOKEN` and `MACDROID_CERT_PIN`.

## Build, dispatch and diagnose

| Executable and syntax | Result and prerequisites |
| --- | --- |
| `macdroid-workflow validate FILE.json` | Check the Mac-side workflow schema locally. Paths may need adjustment to the actual controlling Mac. |
| `macdroid-workflow [-s SERIAL or --server URL] run FILE.json` | Run an upload-queue or mounted-SMB workflow. See [schema and result paths](workflows.md). |
| `macdroid-native-build (--local or --host SSH_ALIAS) --root DIR --project RELATIVE_PATH --scheme NAME --output NEW_DIR` | Use a selected Mac directly or through SSH. Optional `--sdk` defaults to `iphoneos`, `--configuration` to `Release`, `--action` to `build`, and `--xcode-major` to 27. `--developer-dir` overrides Xcode selection on the build Mac. |
| `macdroid-fetch [-s SERIAL or --server URL] GUEST_PATH --output NEW_FILE.tar.gz` | Retrieve an existing guest directory within `/Users/darwin/MacDroid` or `/Volumes` through desktop MCP. For regular queued jobs prefer `macdroid download JOB`. |
| `macdroid-toolchain-smoke [-s SERIAL or --server URL]` | Run the compiler smoke probe through the guest path. Read each probe result before reporting toolchain coverage. |
| `macdroid-deploy-diagnostics [-s SERIAL or --server URL]` | Install the versioned FSEvents diagnostic source and wrapper in the guest workspace. |
| `macdroid-fsevents-check [-s SERIAL or --server URL]` | Compile a temporary FSEvents probe through desktop MCP, check guest service visibility and print the probe output. |
| `macdroid-service-check [-s SERIAL or --server URL]` | Probe the running macOS guest services through MCP. |
| `apple-https-proxy.py` | Start the local Apple HTTPS CONNECT relay on loopback port 18766 for installer diagnostics. It accepts Apple subdomains on port 443 and passes TLS through. |
| `macdroid-systemui-watch SERIAL [ADB_PATH]` | Watch the specified device for a focused System UI ANR dialog and request a System UI restart when detected. Stop with Ctrl-C. |

## Display, app launch and Mirrorcord

| Executable and syntax | Result and prerequisites |
| --- | --- |
| `macdroid-app-shortcut -s SERIAL (--guest-app PATH or --local-app PATH or --ios) [--icon FILE.icns] NEW.app` | Generate a Finder/Dock launcher. Choose an existing guest app, a local ARM64 macOS bundle to transfer, or the iOS guest viewer. |
| `macdroid-app-transfer SERIAL LOCAL.app` | Check the app's ARM64 slice, start a temporary ADB reverse transfer, verify the archive digest in the guest, and launch the app through the window helper. |
| `macdroid-open-window (-s SERIAL or --server URL) /Applications/Example.app` | Launch an existing macOS guest app, locate its visible window, then start the ADB stream or the HTTPS preview. |
| `macdroid-window-stream SERIAL WINDOW_ID` | Open the local AppKit viewer after receiving the first JPEG for that window via a temporary ADB reverse mapping. The guest requires Screen Recording permission. |
| `macdroid-mirrorcord status` | Check whether the Mac companion is installed. |
| `macdroid-mirrorcord install` | Build and install the pinned Mirrorcord source in the Mac user's Applications folder if needed. |
| `macdroid-mirrorcord open` | Install if needed, then open the Mac companion. |
| `macdroid-mirrorcord open-guest -s SERIAL [--adb PATH]` | Request the iOS panel over ADB and open the MacDroid guest viewer in Mirrorcord. |
| `macdroid-mirrorcord setup [-s SERIAL] [--adb PATH]` | Install and open Mirrorcord. With a serial, also start the paired host bridge. |
| `macdroid-mirrorcord bridge -s SERIAL [--adb PATH]` | Run the paired loopback bridge in the foreground. |
| `macdroid-mirrorcord bridge-start -s SERIAL [--adb PATH]` | Start the bridge in the background so Android can request `mirrorcord-host status`, `install` or `open`. |

Mirrorcord defaults to the `ADB` environment variable or the `adb`
executable on PATH. The guest viewer uses the iOS panel frames. Physical
iPhone connection modes follow their own trust and setup requirements.

### macdroid-remote actions

Use `tools/cli/macdroid-remote -s "$SERIAL" ACTION` with the macOS desktop
MCP ready. A paired HTTPS origin is also accepted.

| Action | Purpose |
| --- | --- |
| `status` | Report the guest OS, architecture, GUI user and session availability. |
| `list` | List candidate applications under guest `/Applications`. |
| `launch APP_PATH` | Open an absolute guest app path in the logged-in desktop. |
| `capture LOCAL_FILE` | Capture the full desktop to a local PNG. Use `-` for stdout. |
| `windows` | List visible top-level window metadata, including numeric IDs. |
| `window-frame ID LOCAL_FILE` | Save one window as JPEG. Use `-` for stdout. |
| `build-input` | Compile or refresh the guest capture and input helper. |
| `input request-capture-access` | Ask macOS to prompt for Screen Recording or open its settings. The user approves on the guest desktop. |
| `input capture-window ID GUEST_FILE` | Write one window JPEG to a guest path via ScreenCaptureKit. |
| `input find-window APP_PATH` | Find a visible window ID for the specified guest bundle. |
| `input windows` | Return the helper's visible window JSON. |
| `input window-click ID X Y [right]` | Click within a window with normalized top-left coordinates. |
| `input click X Y` | Send a click in guest desktop coordinates. |
| `input move X Y` | Move the guest pointer to desktop coordinates. |
| `input key CODE` | Send a macOS virtual key code. |
| `input text TEXT` | Send text to the focused guest UI. |

Run one input command on a known guest window before assuming keyboard or
pointer delivery works. Window enumeration and pixel capture are separate
tests. The tested Poco returned a capture permission error for individual
window pixels.
