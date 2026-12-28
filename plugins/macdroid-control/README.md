# MacDroid Control

Copyright (c) 2026 Tarek Wasfy. GPL-3.0-or-later.

MacDroid Control 1.2.1 is a local plugin source package for operating an
already installed MacDroid. It provides skills, a portable stdio MCP facade,
CLI access, workflow schemas, recipes, and a searchable technical index.
The source directory works inside this repository. A standalone package is
assembled by the preparation script.

Download the [standalone source ZIP](macdroid-control-1.2.1-source.zip)
from GitHub. It includes the CLI, MCP server, skills and documentation.
Install ADB/scrcpy separately or prepare the optional full bundle as described
below. The full bundle is distributed locally to the owner.

## Requirements

- Python 3.10 or later on the computer running the plugin.
- Authorized ADB on PATH, or bundled scrcpy platform tools in a prepared package.
  USB and paired wireless ADB use the same commands.
- For network access, a reachable paired HTTPS origin on a private LAN or VPN.
  Set MACDROID_SERVER, MACDROID_TOKEN and MACDROID_CERT_PIN in the local
  process environment. Never put secrets into plugin files or chat.
- The Android app, guest OS images, Xcode, signing identities and credentials
  are installed separately. The plugin cannot grant a cloud client access to a
  private network or execute local processes on a host that lacks stdio support.

## Local commands

From the repository root:

```sh
python3 plugins/macdroid-control/runtime/launch.py cli devices
python3 plugins/macdroid-control/runtime/launch.py cli -s DEVICE status
python3 plugins/macdroid-control/runtime/launch.py mcp
```

The last command speaks newline-delimited MCP JSON-RPC on stdin/stdout.
The plugin's mcp.json config launches it on supported local hosts. On Windows,
use the installed Python launcher or change the command to the absolute path
of Python if python3 is unavailable. A web-only ChatGPT session cannot launch
a local stdio process merely by importing a skill ZIP.

## Structured tools

| Tool | Behavior |
| --- | --- |
| check_connection | Independently reads host, guest, server and MCP status. |
| submit_build | Uploads a selected project and starts a background local build or archive job. Requires a scheme; returns a local job ID and remote ID. |
| get_build_status | Reads the local job record and log tail. A finished exit code of zero means the CLI completed successfully. |
| download_build | Downloads the remote job into a chosen directory, checks gzip, lists members and computes SHA-256. |
| capture_guest_screen | Returns iOS or Android pixels, or a visible macOS window by numeric ID. macOS requires guest Screen Recording permission. |
| diagnose_guest | Reads guest diagnostics and MCP status without restarting the guest. |
| find_documentation | Searches indexed source, docs, recipes and the forum registry. |

Use the existing CLI for additional actions. Run `launch.py cli --help` for
the full list. Use `python3 plugins/macdroid-control/runtime/launch.py guest-mcp --mcp-target macos`
for the lower-level server. The repository's `tools/cli/macdroid-mcp` exposes the lower-level
guest MCP tools; it can also be started directly with `--serial`,
`--server`, `--mcp-target macos` or `--mcp-target ios`. The latter choices
select different guest contexts. The lower-level MCP may execute arbitrary
commands, so only use it with the owner's authorization.

## Connection and job configuration

Set MACDROID_SERIAL to select a specific ADB device. For HTTPS set
MACDROID_SERVER to the paired HTTPS origin and supply the token and certificate
pin through a trusted environment. ADB-only Android operations still require
ADB. MACDROID_JOB_DIR can override the local job record directory. Records
default to ~/.macdroid/jobs and may contain paths and build logs. Do not share
them without reviewing their contents.

submit_build first uploads source, then starts the build process. Poll its
local ID using get_build_status. An interrupted local process can leave a
remote job running. Check `cli jobs` and `cli log REMOTE_ID` before retrying.
A build or archive is not proof of distribution signing or App Store approval.
Downloads use exclusive file creation; choose a fresh directory for retries.

## Tools and redistribution

The source repository excludes downloaded binaries. The GitHub ZIP is the
standalone source package and requires installed ADB/scrcpy or the optional
upstream tool bundles. The locally prepared full ZIP can include those bundles. To prepare a standalone
bundle with the pinned official scrcpy 5.2 archives, use:

```sh
sh plugins/macdroid-control/tooling/fetch-tools.sh /tmp/macdroid-scrcpy
python3 plugins/macdroid-control/tooling/prepare.py --tools /tmp/macdroid-scrcpy --output /tmp/macdroid-control-1.2.1.zip
```

Without `--tools`, the ZIP contains source and uses installed ADB/scrcpy.
The preparation script also includes the pinned Mirrorcord client source and
its MIT license. Building it requires macOS and Xcode.
The preparation script checks pinned SHA-256 values. On first launch the
selected platform archive is checked and safely unpacked into a per-user
cache. Override MACDROID_TOOL_CACHE to change its location. Official bundles
cover macOS ARM64/x86_64, Linux x86_64 and Windows x86/x64/ARM64. Other
platforms require an installed tool. Upstream scrcpy archives include ADB;
review the applicable Google SDK terms and third-party notices before
redistributing them. See knowledge/licenses and the upstream release and
source links in tool-bundles/SOURCE.md. No EFI driver is provided.

## Knowledge and verification

Read [build recipes](knowledge/recipes/builds.md),
[screen recipes](knowledge/recipes/screens.md), the
[workflow schemas](knowledge/schemas/), and
[compatibility notes](knowledge/compatibility.json).
Forum entries without verified URLs are marked as such. Refresh the index
after source changes with `python3 plugins/macdroid-control/tooling/prepare.py
--index-only --output /tmp/unused` from the repository root. Index links
point to main and may move as the repository changes.

Run `python3 -m unittest discover -s plugins/macdroid-control/tests -v`.
These tests verify local protocol and simulated CLI behavior. A real device
and a real Xcode build are required for end-to-end verification.

## Guest toolchains and final release cleanup

See [guest toolchains and cleanup](../../docs/development/guest-toolchains-and-cleanup.md)
for MCP worker handoff, global Go installation, PATH/CGO checks and a
post-release cleanup checklist. Successful Release job responses include a
cleanup reminder. Cleanup is never automatic.
