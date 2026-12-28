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

`devices`, `open`, `screen`, `network-start`, `network-stop`, and the `mcp-*`
service lifecycle/info commands use ADB. `mcp-rpc` uses paired HTTPS and
requires Local MCP to have already been started in the app. Other guest/job
actions use the selected transport where supported by the server API.

| Action | Arguments | Purpose |
| --- | --- | --- |
| `devices` | none | List ADB devices; ADB only |
| `open` | none | Open MacDroid on Android; ADB only |
| `screen` | `[--open-app] [--viewer PATH] [--screen-profile app\|fast\|sharp\|hevc] [--max-size N] [--max-fps N] [--video-bit-rate RATE] [--video-codec h264\|h265]` | Open a low-buffer scrcpy guest-control window; ADB only |
| `status` | none | App mode, macOS/Xcode availability, storage and job state |
| `server-status` | none | XcodeServer mode, listener, guest and active build state |
| `server-profile` | none | Guest resources and XcodeServer profile |
| `server-start` / `server-stop` | none | Prepare/start or stop the server and guest |
| `network-status` | none | Report listener state |
| `network-info` | none | Print current URL, bearer token and TLS pin; treat output as secret |
| `network-start` / `network-stop` | none | Start or stop the listener; requires ADB |
| `guest-status` | none | Check interactive guest state |
| `guest-diagnostics` | none | Read bounded guest boot/GPU/network diagnostics |
| `guest-network-check` | none | Check guest HTTPS/DNS access without credentials |
| `guest-start` / `guest-restart` / `guest-stop` | none | Control the interactive macOS guest |
| `guest-gpu-enable` | none | Enable the supported guest GPU path |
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
| `mcp-start` / `mcp-stop` / `mcp-status` | `[macos]` | Control Local MCP through ADB. Use `macos` to address the desktop MCP explicitly. |
| `mcp-info` | none | Print the local MCP endpoint and bearer token; keep private |
| `mcp-log` | none | Read the Local MCP sidecar log tail |
| `mcp-rpc` | JSON-RPC request on stdin | Send one MCP request over paired HTTPS |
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
| `ios-status` | none | Read selected iOS guest and panel status |
| `ios-install` | `PATH_TO_IPA` | Transfer a local IPA (maximum 2 GiB) to the bundled iDroid installer; reports handoff only |
| `ios-exec` | `SHELL_COMMAND` | Run a one-shot command as root in the selected iOS guest |
| `ios-screenshot` | none | Write one iOS guest panel frame as JPEG bytes to stdout |
| `ios-tap` | `--x 0..1 --y 0..1` | Send a panel touch to normalized guest coordinates |
| `ios-key` | `--page 7\|12 --usage CODE [--shift] [--control] [--alt] [--command]` | Send one keyboard or consumer HID press to the guest panel |
| `xcode-tools` | none | Check/stage the Xcodes helper |
| `xcode-install` | none | Start the Xcode installer and interactive login flow |
| `xcode-import` | `PATH_TO_XIP` | Transfer an official local XIP to the guest and install it |
| `xcode-fetch` | URL on stdin | Fetch an XIP URL through the guest installer flow |
| `xcode-expand-local` | none | Expand a staged XIP locally in the guest |
| `xcode-repair-local` | none | Continue local XIP repair |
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

Android saved workflows support `workflow-save FILE`, `workflow-list`,
`workflow-status`, `workflow-run ID`, `workflow-log ID`,
`workflow-history ID`, `workflow-cancel ID` and `workflow-delete ID`.
The MCP bridge adds `macdroid_workflow_*` tools for these actions.
See the [Android workflow guide](android-workflows.md) for the schema and UI.

`tools/cli/macdroid-workflow validate FILE.json` checks a workflow locally.
`tools/cli/macdroid-workflow [-s SERIAL | --server URL] run FILE.json`
dispatches it. See [workflow schemas and SMB setup](workflows.md). The runner
supports direct mounted-SMB builds/archives and upload-queue workflows.

## MCP access

Start the app's Local MCP service with `macdroid mcp-start`. The local bridge
is a stdio MCP server and forwards through authorized ADB:

```sh
tools/cli/macdroid-mcp --serial DEVICE_SERIAL
```

For direct requests, `macdroid mcp-info` returns the loopback endpoint and a
rotating bearer token. If Local MCP is active, the paired HTTPS server exposes
the same MCP protocol at `/mcp`; `macdroid-mcp --server "$MACDROID_SERVER"`
can serve as a stdio client when paired token and certificate-pin environment
variables are set.

Use standard MCP JSON-RPC methods `initialize`, `notifications/initialized`,
`tools/list`, and `tools/call`. The device sidecar includes these tools:

```text
list_allowed_roots stat_path list_directory search_files read_file read_files
write_file write_files replace_text replace_many create_directory copy_path
move_path delete_path find_symbol read_symbol find_references smart_search
project_search_and_read get_context project_snapshot workspace_index
workspace_session_open workspace_changes_since build_project run_tests
git_status_diff run_command shell_session_start shell_session_exec
shell_session_stop batch_tools parallel_checks apply_patch_set
apply_and_validate affected_tests build_fix_context candidate_parallel_validate
agent_bus_bootstrap agent_job_create agent_job_results agent_job_status
agent_task_submit agent_task_claim agent_task_heartbeat agent_worker_start
agent_workers_status agent_workers_launch agent_workers_collect
api_agents_run_job api_agents_parallel coding_job_create coding_parallel_start
```

The MacDroid stdio bridge also advertises `runner_targets`, `runner_execute`,
`android_status`, `android_list_apps`, `android_launch_app`,
`android_install_apk`, `android_uninstall_package`, `android_run_binary`, and
`android_screenshot`.
Android host tools use the selected ADB serial, including a wireless ADB
endpoint. `runner_execute` dispatches to Android shell, the macOS guest shell,
or the iOS guest root shell. Its Android `as_root` option only works when the
device already provides `su`; ordinary ADB shell runs as Android's `shell`
user. A separate Linux guest is not provisioned.

The upstream tool schemas are authoritative for each argument and permission
mode; request `tools/list` from the running device rather than copying an old
schema. Full MCP grants broad guest filesystem and command access with the
guest user's permissions. Stop MCP when it is not needed.

## ADB and HTTP request mapping

The CLI uses the app's protected Android content provider for ADB. Project
archive bytes are written to `content://dev.macdroid.s21.build/upload/JOB`,
then an encoded JSON request is sent through
`content://dev.macdroid.s21.build/rpc/REQUEST`. The provider authorizes the
ADB shell caller and requires XcodeServer mode for real build jobs.

The paired HTTPS service maps project uploads to `PUT /upload/JOB`, XIP import
to `PUT /xcode-xip/JOB`, job/control requests to `POST /rpc`, and MCP to
`POST /mcp`. Every endpoint requires the bearer token. The CLI pins the TLS
certificate before sending it. The network service listens on port 8765 and
is intended for a private LAN or owner-managed VPN only.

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
