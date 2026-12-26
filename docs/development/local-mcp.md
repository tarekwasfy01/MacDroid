# Local workspace MCP

MacDroid bundles a Darwin arm64 sidecar built from the MIT-licensed Local
Workspace MCP snapshot in `upstream/local-workspace-mcp`. The snapshot comes
from [Intel-Hao-Xcode27](https://github.com/tarekwasfy01/Intel-Hao-Xcode27---Xcode-27-on-Intel-MacOS-26)
commit `67615c68ee57f8820ffa6ee58a104cebcd325483`. Its recorded upstream
provenance and license are preserved alongside the source.

The MacDroid adaptation removes tunnel, installer and profile-control tools.
The current guest MCP binds to loopback on port 8767 and requires an
authenticated bearer token. In the 1.0.1 source, the MacDroid loader starts
the MCP process as guest uid 0. This grants broad guest filesystem and shell
access, subject to the isolated runtime's available macOS services. Stop it
from the app or CLI when finished. The Windows-only persistent shell tools
are not advertised. Use `run_command` for individual commands.

## Local connection

Start the guest and select **Local MCP server → Start full access**, or run

```sh
tools/cli/macdroid -s DEVICE mcp-start
tools/cli/macdroid -s DEVICE mcp-status
tools/cli/macdroid-mcp --serial DEVICE
tools/cli/macdroid -s DEVICE mcp-stop
```

The third command is a stdio MCP server suitable for a local MCP client.
Configure its absolute executable path and `--serial DEVICE` in the client.
It creates and removes an ADB loopback port forward automatically. USB and
wireless ADB both work when the device is connected. No tunnel is required.
The bridge retrieves the token privately from the protected Android provider.
For HTTP clients, `mcp-info` returns the endpoint and bearer token. Keep that
output private. The endpoint is on the phone and needs ADB forwarding for a
computer to reach it.

On the Poco, the earlier Local MCP bridge completed MCP initialization, listed
the tools, and ran a macOS shell command. The `macdroid -s DEVICE arm64-test`
command compiled and executed a macOS arm64 Mach-O using the guest's Apple
Clang. Real iOS and macOS Xcode project builds also succeeded on the Poco;
see [build evidence](../testing/evidence/poco-real-projects-2026-12-26.md).
Version 1.0.1 was installed on the Poco. `mcp-start` returned ready and an
authenticated `id` command returned `uid=0(root)`. After the Xcode build
checks, MCP status was stopped; a subsequent `mcp-start` brought it back to
ready. On-demand operation is verified, while long-running persistence needs
more observation. See [root MCP access](privileged-mcp.md) for its scope and
launchd limitations.

## Guest administration over ADB and HTTPS

The current 1.0.1 APK was installed on the Poco. The authenticated MCP `id`
command returned guest UID 0. The MCP can be started on demand after it is
stopped; long-running persistence is still under observation. Other
installations follow their guest's account and sudo configuration. No shared
sudo password is embedded in the clients.

```sh
tools/cli/macdroid -s DEVICE exec 'id'
tools/cli/macdroid -s DEVICE exec 'sudo -n /usr/bin/id'
tools/cli/macdroid -s DEVICE terminal
```

For private network access, start **Network access** and **Local MCP server**
in the Android app. Set `MACDROID_TOKEN` and `MACDROID_CERT_PIN` using the
pairing details from the Android app. The same credentials authorize the build
API, terminal, and enabled MCP tools.

```sh
tools/cli/macdroid --server https://PHONE:8765 exec 'id'
tools/cli/macdroid --server https://PHONE:8765 terminal
tools/cli/macdroid-mcp --server https://PHONE:8765
```

The HTTPS server provides `POST /mcp` to authenticated clients while Local MCP
is running. The CLI and stdio client pin the device certificate before sending
the bearer token. A direct HTTPS MCP client must also verify the paired device
identity. Stop Local MCP on the phone to close the MCP route.

## Building

Install Go 1.23 or later and run `tools/android/build-local-mcp.sh`. The
Android test build invokes it automatically. Set `GO_BIN` to an alternate Go
executable when needed. The generated sidecar is included as an Android asset.
Guest execution and individual tools require testing on the target device.
