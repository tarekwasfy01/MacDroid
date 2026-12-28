# Tool selection and evidence

Copyright (c) 2026 Tarek Wasfy. GPL-3.0-or-later.

1. Call check_connection and inspect each result independently. An accessible
   desktop MCP does not prove that the Xcode worker can access the bootstrap
   domain. Read diagnose_guest and the existing job log before retrying.
2. Use submit_build for a local Xcode project or workspace. Supply the actual
   shared scheme and source root. The upload reads the source tree and omits
   common secret files and caches. Review the source before transferring it.
3. Poll get_build_status with the returned local job ID. A missing finished
   field means the local process may still be running or may have stopped
   unexpectedly. Check the remote ID and CLI jobs/log before resubmitting.
4. Use download_build only after a successful build. Inspect the archive
   members and digest. An unsigned build does not verify distribution signing.
5. For capture_guest_screen choose ios, android or macos. iOS requires the
   guest panel, Android requires ADB, and macOS requires a visible numeric
   window ID and guest Screen Recording permission. Ask the owner to approve
   system permission prompts.
6. Search find_documentation with an error string or command. Prefer source
   and current logs over historical forum workarounds. The result includes
   source paths and line numbers. Check the matching revision before applying
   a fix.

See [build recipes](../../../knowledge/recipes/builds.md),
[screen recipes](../../../knowledge/recipes/screens.md), and
[compatibility](../../../knowledge/compatibility.json).

## Transport and credentials

Set MACDROID_SERIAL for a selected ADB device. For paired HTTPS set
MACDROID_SERVER, MACDROID_TOKEN and MACDROID_CERT_PIN in the trusted local
environment. The phone must be reachable over a private LAN or VPN. Never
include credentials in logs, prompts, URLs or committed workflow files.
Android host operations require ADB even when guest operations use HTTPS.

## Local execution

Run `python3 plugins/macdroid-control/runtime/launch.py cli --help` from the
repository root to inspect commands. The stdio server is started with
`python3 plugins/macdroid-control/runtime/launch.py mcp`. The plugin host must
support local stdio processes. For full guest tool discovery, use the existing
`tools/cli/macdroid-mcp` and initialize it with the intended target. Its shell
tools can change guest state. Obtain authorization for destructive commands.

## Examples

The Dumpling Dispatch recipe demonstrates a VPN upload. The Pretzel Pier
recipe demonstrates an SMB mount. Pocket Planetarium shows iOS panel capture.
Cinnamon Observatory shows macOS window capture. Substitute actual paths and
device identifiers. Never treat example paths as live devices.
