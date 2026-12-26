# Local workspace MCP

MacDroid bundles a Darwin arm64 sidecar built from the MIT-licensed Local
Workspace MCP snapshot in `upstream/local-workspace-mcp`. The snapshot comes
from [Intel-Hao-Xcode27](https://github.com/tarekwasfy01/Intel-Hao-Xcode27---Xcode-27-on-Intel-MacOS-26)
commit `67615c68ee57f8820ffa6ee58a104cebcd325483`. Its recorded upstream
provenance and license are preserved alongside the source.

The MacDroid adaptation removes tunnel, installer and profile-control tools.
The server binds to device loopback on port 8766 and requires a fresh bearer
token on each start. Full access permits commands and file modifications with
the guest user's permissions. Stop it from the app or CLI when finished.
The Windows-only persistent shell tools are not advertised. Use `run_command`
for individual commands. macOS permissions and guest compatibility still apply.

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

On the Poco, the local bridge completed MCP initialization, listed the tools,
and ran a macOS shell command. The `macdroid -s DEVICE arm64-test` command
compiled and executed a macOS arm64 Mach-O using the guest's Apple Clang.
An Xcode project build requires a separate end-to-end test.

## Guest administration over ADB and HTTPS

The Poco's MCP worker runs as guest UID 0. Both `id` and `sudo -n id` returned
UID 0 in a device test. Other installations follow their guest's account and
sudo configuration. There is no shared sudo password in the clients.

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
