# CLI, MCP, and ADB command reference

This reference describes the commands exposed by the checked-in MacDroid
client. `DEVICE_SERIAL` can be an ADB serial such as a USB device ID or a
wireless-debugging endpoint. If more than one device is connected, always use
`-s DEVICE_SERIAL`.

## Connection setup

```sh
adb devices -l
adb pair PHONE-IP:PAIRING-PORT
adb connect PHONE-IP:DEBUG-PORT
tools/cli/macdroid devices
tools/cli/macdroid -s DEVICE_SERIAL open
tools/cli/macdroid -s DEVICE_SERIAL screen --open-app
```

`adb pair` and `adb connect` are standard Android Platform Tools commands.
Wireless pairing codes are one-time secrets; do not save them in project
files. `screen` needs `scrcpy` and uses a physical keyboard without opening a
second Android on-screen keyboard. Its default profile is selected in the
MacDroid app under **Display streaming**.

For network control, start **Network access** in the app or run
`macdroid -s DEVICE_SERIAL network-start`, then copy the displayed HTTPS URL,
token, and SHA-256 certificate pin into shell variables. Start **Local MCP
server** before MCP-backed workflow commands. Never place the pairing token
in a workflow file or Git repository.

## MacDroid CLI actions

Use `tools/cli/macdroid -s DEVICE_SERIAL ACTION ...` for ADB. Replace `-s`
with `--server "$MACDROID_SERVER"` for paired HTTPS operations. For HTTPS,
`MACDROID_TOKEN` and `MACDROID_CERT_PIN` must also be set. Arguments shown in
the table after `ACTION` are required unless marked optional.

Use ADB for Android host controls, screen mirroring, opening the iOS panel,
and network and MCP service lifecycle operations. Use paired HTTPS for job
and workflow operations and supported guest controls. `mcp-rpc` is the
paired HTTPS JSON-RPC client. Use [the transport reference](transport-api.md)
for endpoint routing and [the walkthroughs](operator-workflows.md) for
complete sessions.

| Action | Arguments | Purpose |
| --- | --- | --- |
| `devices` | none | List ADB devices; ADB only |
| `open` | none | Open MacDroid on Android; ADB only |
| `screen` | `[--open-app] [--viewer PATH] [--screen-profile app\|fast\|sharp\|hevc] [--max-size N] [--max-fps N] [--video-bit-rate RATE] [--video-codec h264\|h265]` | Open a low-buffer scrcpy guest-control window; ADB only |
| `screen-profile` | `[fast\|sharp\|hevc]` | Read or save the display profile and report the selected guest. |
| `status` | none | App mode, macOS/Xcode availability, storage and job state |
| `server-status` | none | XcodeServer mode, listener, guest and active build state |
| `server-profile` | none | Guest resources and XcodeServer profile |
| `server-start` | none | Select XcodeServer, prepare Xcode and its worker, and start network access. Output may contain pairing secrets. |
| `server-stop` | none | Request cancellation of builds, stop desktop MCP and shut down macOS. The independent iOS guest and paired listener can stay running. |
| `network-status` | none | Report listener state |
| `network-info` | none | Print current URL, bearer token and TLS pin; treat output as secret |
| `network-start` | none | Start pairing over ADB and print pairing information. Grant Android Local network access if requested. |
| `network-stop` | none | Shut down paired HTTPS access over ADB. |
| `guest-status` | none | Check interactive guest state |
| `guest-diagnostics` | none | Read bounded guest boot/GPU/network diagnostics |
| `guest-network-check` | none | Check guest HTTPS/DNS access without credentials |
| `guest-start` | none | Request macOS boot. Poll `guest-status` for the runtime and check the desktop separately. |
| `guest-restart` | none | Request a macOS guest reboot. Save guest work first. |
| `guest-stop` | none | Request shutdown of the macOS guest. |
| `guest-gpu-enable` | none | Enable the supported guest GPU path |
| `guest-worker-prepare` | none | Stage the desktop worker, Metal installer and launch files. Confirm readiness separately. |
| `fsevents-check` | none | Run the bundled guest FSEvents diagnostic against the Xcode environment. |
| `probe` | none | Check Xcode command-line tools |
| `sdks` | none | List installed SDKs |
| `upload` | `[PROJECT] [--root SOURCE_ROOT]` | Upload a project; without `PROJECT`, opens a Finder folder picker on macOS |
| `schemes` | `JOB` | List Xcode schemes for a staged job |
| `resolve` | `JOB --scheme NAME` | Resolve Swift package dependencies |
| `build` | `JOB --scheme NAME [--sdk iphoneos\|macosx] [--configuration NAME] [--deployment VERSION]` | Build a generic device or macOS target |
| `archive` | same build options | Create an Xcode archive |
| `export` | `JOB` | Export a completed archive using the uploaded `ExportOptions.plist` |
| `jobs` | none | List job IDs and states |
| `log` | `JOB` | Print the job log |
| `download` | `JOB` | Save the latest job output as `JOB.tar.gz` in the current directory |
| `cancel` | `JOB` | Cancel a job |
| `cancel-all` | none | Cancel all active/queued jobs |
| `clean` | `JOB` | Remove that job and its generated data |
| `clean-all` | none | Remove all stored jobs when safe |
| `exec` | `SHELL_COMMAND [--timeout SECONDS]` | Run an arbitrary guest shell command through MCP; timeout defaults to 300 and can be set up to 1800 |
| `terminal` | `[--attach SESSION]` | Start or attach to an interactive guest shell |
| `terminal-start` | none | Start a PTY and print its session ID |
| `terminal-read` | `SESSION [--offset N]` | Read PTY output from an offset |
| `terminal-write` | `SESSION [--text TEXT]` | Send PTY input; stdin is used when `--text` is omitted |
| `terminal-stop` | `SESSION` | Stop a PTY session |
| `mcp-start` | `[macos]` | Start desktop MCP in the guest GUI session. Pass `macos` explicitly when iOS is selected. |
| `mcp-stop` | `[macos]` | Stop the desktop MCP service. When iOS is selected and the argument is omitted, the command reports the built-in iOS adapter. |
| `mcp-status` | `[macos]` | Query desktop MCP readiness or report the selected iOS control adapter. |
| `mcp-info` | `[macos]` | Print endpoint details. Desktop MCP output includes a bearer token. |
| `mcp-log` | none | Read the Local MCP sidecar log tail |
| `mcp-rpc` | JSON-RPC request on stdin, `[--mcp-target macos\|ios]` | Send one MCP request over paired HTTPS. The default follows the selected panel. |
| `runner-targets` | none | List Android, macOS, and iOS runner boundaries |
| `runner-exec` | `--target android\|macos\|ios COMMAND [--as-root]` | Execute a command on the selected ARM64 target |
| `android-status` | none | Read Android host model, ABI, kernel, ADB identity, and free space |
| `android-exec` | `COMMAND [--as-root]` | Run a one-shot Android shell command through ADB |
| `android-apps` | `[--all]` | List third-party packages or all installed packages |
| `android-launch` | `PACKAGE` | Launch an installed Android app |
| `android-install` | `APK_PATH` | Install or update a local APK through ADB |
| `android-uninstall` | `PACKAGE` | Remove an Android package and its data through ADB |
| `android-run` | `ELF_PATH [--arg VALUE ...]` | Push and run a local ARM64 Android/Linux ELF, then remove the temporary copy |
| `android-screenshot` | none | Write the current Android screen as PNG bytes to stdout |
| `ios-open` | none | Request the iOS panel on Android over ADB. Verify `panelConnected` afterward. |
| `ios-start` | none | Request boot of the installed iOS guest. |
| `ios-restart` | none | Request an iOS guest reboot. |
| `ios-stop` | none | Request shutdown of the iOS guest. |
| `ios-status` | none | Read selected iOS guest and panel status |
| `ios-install` | `PATH_TO_IPA` | Transfer a local IPA (maximum 2 GiB) to the bundled iDroid installer; reports handoff only |
| `ios-exec` | `SHELL_COMMAND` | Attempt a one-shot root command using the iOS guest loader and `/bin/sh`. Firmware without that shell returns a load error. |
| `ios-screenshot` | none | Write one iOS guest panel frame as JPEG bytes to stdout |
| `ios-store-screenshot` | none | Capture a JPEG and use the local Mac helper to save a store-size image on the Desktop. Review the saved file before submission. |
| `ios-render-status` | none | Read bounded GPU probe, renderer and boot logs where present. Check log dates and guest context before inferring the active renderer. |
| `ios-stream` | none | Stream multipart JPEG frames to stdout while the iOS panel is connected. Redirect or pipe the bytes to a compatible viewer. |
| `mirrorcord-host` | `status\|install\|open` | Request the named action from the paired Mac Mirrorcord bridge. Start the bridge on that Mac first. |
| `ios-tap` | `--x 0..1 --y 0..1` | Send a panel touch to normalized guest coordinates |
| `ios-key` | `--page 7\|12 --usage CODE [--shift] [--control] [--alt] [--command]` | Send one keyboard or consumer HID press to the guest panel |
| `xcode-tools` | none | Check/stage the Xcodes helper |
| `xcode-install` | none | Start the Xcode installer and interactive login flow |
| `xcode-import` | `PATH_TO_XIP` | Transfer an official local XIP to the guest and install it |
| `xcode-fetch` | URL on stdin | Fetch an XIP URL through the guest installer flow |
| `xcode-expand-local` | none | Expand a staged XIP locally in the guest |
| `xcode-repair-local` | none | Repair the installed Xcode layout for this guest. Use when installation diagnostics call for it. |
| `xcode-finalize-local` | `STAGE_ID` | Finalize a staged XIP expansion and report a setup session. The CLI requires a 32-character lowercase hexadecimal ID. |
| `xcode-finalize-local` | none | Finalize the local installation |
| `xcode-complete-setup` | none | Continue Xcode first-run setup |
| `trim-plan` | none | Preview simulator-data cleanup |
| `trim-simulators` | none | Remove unused simulator runtimes/volumes after version checks |
| `arm64-test` | none | Compile and run a macOS arm64 probe through MCP |

`--demo` directs supported project/job actions to isolated fixture data and
prints a simulation marker. It never counts as a real Xcode build. The
`--sdk` choices are `iphoneos` and `macosx`; Simulator destinations are not
used by the build queue. `--configuration` defaults to `Release`.

## Workflow runner

| Action | Arguments | Purpose |
| --- | --- | --- |
| `workflow-save` | `FILE` | Read an Android workflow JSON file locally and save its definition to the phone. |
| `workflow-list` | none | List saved Android workflow definitions. |
| `workflow-status` | none | Inspect the phone's workflow scheduler and current state. |
| `workflow-run` | `ID` | Dispatch one saved workflow using its configured source and action. |
| `workflow-log` | `ID` | Read the workflow's recent log. |
| `workflow-history` | `ID` | Inspect recorded runs for this workflow. |
| `workflow-cancel` | `ID` | Request cancellation of the active run. |
| `workflow-delete` | `ID` | Remove the saved workflow. Export anything needed first. |

Use the [Android workflow guide](android-workflows.md) for this schema and UI.

`tools/cli/macdroid-workflow validate FILE.json` checks a workflow locally.
`tools/cli/macdroid-workflow [-s SERIAL | --server URL] run FILE.json`
dispatches it. See [workflow schemas and SMB setup](workflows.md). The runner
supports direct mounted-SMB builds/archives and upload-queue workflows.

## Options and companion tools

| Option | Applies to | Meaning |
| --- | --- | --- |
| `-h`, `--help` | CLI | Show the parser's options and command names. |
| `-s`, `--serial` | ADB | Select a USB serial or paired wireless ADB endpoint. |
| `--server`, `--token`, `--pin` | HTTPS | Set the paired origin, bearer and certificate fingerprint. Prefer environment variables for pairing values. |
| `--root` | `upload` | Directory to stage. The project or workspace must be inside it. |
| `--scheme`, `--sdk`, `--configuration`, `--deployment` | Xcode jobs | Choose a shared scheme, platform, configuration and optional deployment override. |
| `--offset`, `--text`, `--attach` | Terminal | Read cursor (default 0), explicit terminal input, or existing session. |
| `--timeout` | Execution and applicable Android commands | Defaults to 300 seconds in the CLI. Guest execution accepts 1–1800 seconds. A timeout does not certify that persistent guest changes were reverted. |
| `--as-root` | Android shell, Android binary and Android runner | Request an existing Android `su` implementation. |
| `--all`, `--arg` | Android apps/binary | Include system apps or pass repeated arguments to an ELF program. |
| `--target`, `--mcp-target` | Runner, MCP RPC | Select an execution environment or the explicit HTTPS MCP endpoint. |
| `--x`, `--y` | `ios-tap` | Normalized coordinates measured from the top left. |
| `--page`, `--usage`, `--shift`, `--control`, `--alt`, `--command` | `ios-key` | HID page (default 7), usage number and optional modifiers. |
| `--open-app`, `--viewer`, `--screen-profile` | `screen` | Bring MacDroid forward, use a selected scrcpy executable, or override the app profile. |
| `--max-size`, `--max-fps`, `--video-bit-rate`, `--video-codec` | `screen` | Override the resolution cap (240–7680), frame rate (1–240), bitrate such as `6M`, or codec. |

ADB is resolved from the `ADB` environment variable, the local tooling
directory, the bundled client when present, or `PATH`. `MACDROID_SCRCPY`
overrides scrcpy discovery. The built-in screen profiles are `fast`
(1024 at 30 fps, 4M H.264), `sharp` (1920 at 30 fps, 12M H.264), and
`hevc` (1600 at 60 fps, 6M H.265). `app` reads the saved profile and falls
back to `sharp` when the query fails.

See the [companion tool reference](companion-tools.md) for the other
executables and the [MCP tool catalog](mcp-tool-catalog.md) for tool-by-tool
behavior.

## Share security and build limits

Do not put SMB passwords, Apple credentials, signing keys, mobile provisioning
profiles, or MacDroid pairing tokens in workflow JSON. Give the SMB account
only the folder access the workflow needs. For signed archives, install and
manage Apple signing material inside the guest separately. Xcode 27 and its
SDKs remain Apple software and are not redistributed by MacDroid.

CLI and workflow syntax describe available controls. On 26 December 2026,
the Poco completed real generic iOS and macOS project builds with Xcode 27.3.
See the [successful Poco build report](../testing/evidence/poco-real-projects-2026-12-26.md).
The older FSEvents abort report remains as historical diagnosis.
