# MacDroid operator walkthroughs

Run commands from the repository root. Locations and service names in
these examples are fictional. Substitute your project paths, schemes,
device serial and paired origin. The workflows can run over USB or
wireless ADB unless a step states otherwise.

## 1. Check the phone on the Waffle Weather workbench

```sh
tools/cli/macdroid devices
SERIAL=REPLACE_WITH_ADB_SERIAL
tools/cli/macdroid -s "$SERIAL" android-status
tools/cli/macdroid -s "$SERIAL" status
tools/cli/macdroid -s "$SERIAL" server-status
tools/cli/macdroid -s "$SERIAL" guest-status
tools/cli/macdroid -s "$SERIAL" ios-status
```

Use the Android status for disk space and ABI, guest status for each runtime,
and server status for build mode and active tasks. A guest panel can connect
while its desktop is still booting. Use the Android UI to select XcodeServer
when necessary. Where Xcode is already installed, `probe` and `sdks` exercise
more of the build chain than checking for the executable alone.

## 2. Build the fixture on the Poco and bring back artifacts

```sh
set -e
MACDROID_CLI="$PWD/tools/cli/macdroid"
"$MACDROID_CLI" -s "$SERIAL" probe
"$MACDROID_CLI" -s "$SERIAL" sdks
JOB=$("$MACDROID_CLI" -s "$SERIAL" upload fixtures/xcode/SmokeApp.xcodeproj --root fixtures/xcode)
"$MACDROID_CLI" -s "$SERIAL" schemes "$JOB"
"$MACDROID_CLI" -s "$SERIAL" resolve "$JOB" --scheme MacDroidSmoke --sdk iphoneos
"$MACDROID_CLI" -s "$SERIAL" build "$JOB" --scheme MacDroidSmoke --sdk iphoneos --deployment 17.0
"$MACDROID_CLI" -s "$SERIAL" log "$JOB"
RESULT_DIR=$(mktemp -d)
(cd "$RESULT_DIR" &&
  "$MACDROID_CLI" -s "$SERIAL" download "$JOB" &&
  tar -tzf "$JOB.tar.gz")
printf 'Result directory %s\n' "$RESULT_DIR"
```

For another app, point `upload` to the project or workspace and set a source
root containing the files it needs. Keep project dependencies inside that
root or accessible to the guest. The checkout on the Mac is read only during
transfer. For macOS, use `--sdk macosx` and the project's macOS deployment
target. Save each run to a separate local directory because each job exposes
its latest successful output with the same archive name.

The live 1.0.28 Poco test used Xcode 27.3 (27C47) and the iOS 27.3 SDK.
The downloaded result contained an ARM64 app, `Assets.car`, a Metal library
and an Xcode result bundle. It was unsigned. Check the actual Xcode version,
`BUILD SUCCEEDED` marker, archive integrity and expected entries for each
new test. A fixture job using `--demo` is a simulation.

## 3. Run Dumpling Dispatch from a second Mac

Start network access on the phone and load the displayed pairing values into
the shell privately. Point the second Mac at the private LAN or VPN origin.

```sh
tools/cli/macdroid --server "$MACDROID_SERVER" status
tools/cli/macdroid --server "$MACDROID_SERVER" upload "$HOME/Projects/Dumpling Dispatch"
```

Use the returned job ID with the same `schemes`, `build`, `log` and `download`
commands from the previous workflow, replacing the ADB selector with
`--server "$MACDROID_SERVER"`. If the listener is down, use ADB or the app
to start it. A TLS fingerprint mismatch means the client needs verified
pairing details from the phone.

## 4. Build from the Pretzel Pier share or queue a saved workflow

Mount the share inside the macOS guest, for example at
`/Volumes/Pretzel Pier`. From the controlling Mac use the desktop MCP to
verify the mount and project path. Start with
[the mounted-SMB example](../../examples/workflows/smb-build.json), set its
share, project, scheme and result paths, then run
`tools/cli/macdroid-workflow validate PretzelPier.json` and
`tools/cli/macdroid-workflow -s "$SERIAL" run PretzelPier.json`.
Keep DerivedData on the guest's local storage. Verify the configured result
path on the share after the command returns.

For the phone's saved scheduler, start with the separate
[Android SMB example](../../examples/workflows/android-smb.json). Use
`workflow-save FILE`, verify the ID with `workflow-list`, start
`workflow-run ID` and follow `workflow-log ID` and `workflow-history ID`.
For a public GitHub branch use the [Android GitHub example](../../examples/workflows/android-github.json).
The [Android guide](android-workflows.md) describes the scheduler and GitHub
polling. The two workflow schemas serve different runners.

## 5. Inspect a stalled build in the Goulash Observatory

1. Read `jobs`, `log JOB`, `guest-status` and `guest-diagnostics`.
   Inspect the existing request before submitting another one.
2. If the desktop MCP is needed, run `mcp-status macos`, then
   `mcp-start macos` and `mcp-log macos` as appropriate. Confirm the guest
   desktop is unlocked. Test `runner-exec --target macos 'uname -m'`.
3. If the desktop is responsive and an idle worker still reports its
   bootstrap unavailable, inspect the existing LaunchAgent from that
   desktop session. On the tested guest, the following restarted the worker.
   A restart can interrupt an active build.

   ```sh
   tools/cli/macdroid -s "$SERIAL" runner-exec --target macos      'launchctl kickstart -k "gui/$(id -u)/dev.macdroid.xcode-desktop-worker"'
   ```

4. If the job is still active, follow its log or request `cancel JOB`
   and confirm the queue cleared before retrying. `clean JOB` removes the
   job and its output. Save needed logs and products before cleanup.

## 6. Open an ARM64 app and check the iOS panel

Start the macOS guest and desktop MCP. Use `arm64-test` to check the
compiler and execution separately. Use `macdroid-remote windows` to check
window discovery. Run `macdroid-open-window -s "$SERIAL" /Applications/Example.app`
for a guest-installed app or generate a shortcut as shown in the
[companion reference](companion-tools.md). Approve capture in the guest
if requested. Check that the host viewer actually receives pixels.

To view **Noodle Navigator** in the iOS guest, use `ios-start`, `ios-open`,
`ios-status` and `ios-screenshot > noodle.jpg` over ADB. When the guest is
booted and the panel is connected, open
`tools/cli/macdroid-mirrorcord open-guest -s "$SERIAL"`.
For installation use `ios-install /path/to/NoodleNavigator.ipa` and
verify the installer response and the app's first launch inside the guest.
See the [iOS guide](ios-remote-control.md) for the panel and interaction
requirements. The iOS runtime status and the macOS build queue report
separate states.

## 7. Archive Waffle Weather and inspect the result

Use the same uploaded job and shared scheme. Install the authorized signing
identity and provisioning profile in the guest if the requested archive
requires them. For local export, include an appropriate `ExportOptions.plist`
at the upload root. The export path rejects upload destinations.

```sh
tools/cli/macdroid -s "$SERIAL" archive "$JOB" --scheme 'Waffle Weather' --sdk iphoneos
tools/cli/macdroid -s "$SERIAL" log "$JOB"
tools/cli/macdroid -s "$SERIAL" export "$JOB"
tools/cli/macdroid -s "$SERIAL" download "$JOB"
```

Check for `ARCHIVE SUCCEEDED` before export and inspect the archive and
exported files in the result. Run `download` from a new directory if the
job's tarball is already present. A build result and a signed distribution
export are separate checks. The final Poco smoke test validated compilation
and retrieval.

## 8. Attach to a setup terminal without losing the session

When an Xcode setup action returns `terminalSession=…`, keep its ID.
`tools/cli/macdroid -s "$SERIAL" terminal --attach "$SESSION"` attaches to it.
For a fresh shell use `terminal` or `terminal-start`. In scripts, use
`terminal-read "$SESSION" --offset 0` first and pass the reported cursor
to the next read. `terminal-write "$SESSION"` accepts a line on stdin.
Use `terminal-stop "$SESSION"` when you intend to terminate the guest
shell. Ctrl-D closes the interactive CLI attachment and leaves the
guest shell running. Handle any Apple sign-in prompt in the authorized
interactive session and keep its output private.
