# ADB, paired HTTPS and MCP transport

Run the examples from the repository root. Discover the device with
`adb devices -l`. A USB device must authorize the workstation. For wireless
debugging, use `adb pair PHONE_IP:PAIRING_PORT` and enter the one-time code
interactively, then `adb connect PHONE_IP:DEBUG_PORT`. The two ports usually
differ. Use the resulting device name with `-s`. `adb disconnect PHONE_IP:DEBUG_PORT`
closes the client connection. `adb -s "$SERIAL" get-state` checks the current link.

## Authorized ADB

ADB is the transport for package maintenance, scrcpy, Android ELF execution,
Android screenshots, opening MacDroid or its iOS panel, and managing the
network listener and desktop MCP. ADB lists the Android device. The guest
status commands query a separate layer.

| Content-provider operation | Purpose |
| --- | --- |
| Read `content://dev.macdroid.s21.build/rpc/REQUEST` | Run an action and stream its output. REQUEST is UTF-8 JSON encoded as unpadded URL-safe Base64. Use `adb exec-out content read` for binary output. |
| Write `…/upload/ID` or `…/demo-upload/ID` | Stage a real or fixture project ZIP. Follow with the matching commit request. |
| Write `…/xcode-xip/ID` or `…/ios-ipa/ID` | Stage an XIP or IPA before the corresponding install request. |
| Write `…/terminal-input/SESSION` | Feed bytes into an existing guest PTY. |
| Call method `mirrorcord-pair` on the provider authority | Register the Mirrorcord bridge token when using the Mac bridge setup script. |

The provider authorizes the Android ADB shell and applies action-specific
checks. For routine operations use the CLI, which handles upload integrity,
binary framing and errors. To store an Android PNG without scaling, use
`adb -s "$SERIAL" exec-out screencap -p > android.png`. To place a signed APK
in Downloads for manual installation, use
`adb -s "$SERIAL" push MacDroid.apk /sdcard/Download/MacDroid.apk`. Open the
file from Downloads on the device and follow Android's prompts.

## Paired HTTPS

Start **Network access** in MacDroid or use `network-start` over ADB.
Use the origin, bearer token and certificate fingerprint shown by the app.
The origin normally uses port 8765. A Mac across networks needs a route
through an owner-managed VPN. Keep pairing values out of shell history,
workflow JSON, screenshots and support logs. The client verifies the
certificate fingerprint before transmitting the bearer token. A changed pin
requires checking the pairing information again on the device.

| Method and route | Request and result |
| --- | --- |
| `POST /rpc` | UTF-8 JSON between 1 and 65536 bytes. Streams bytes and ends with a newline-delimited `MACDROID_EXIT=N` trailer. Check the trailer as well as HTTP status. |
| `PUT /upload/ID` | ZIP bytes with Content-Length. HTTP 201 stages the file. Send a commit RPC containing the same ID, relative `project` path and hex `sha256`. |
| `PUT /demo-upload/ID` | Isolated simulation upload. Set `demo: true` on matching RPCs. |
| `PUT /xcode-xip/ID` | Stage local XIP bytes. The import CLI computes the digest and issues the install request. |
| `PUT /ios-ipa/ID` | Stage a local IPA for the iOS installer. HTTP 201 confirms staging. |
| `GET /ios-stream` | Multipart JPEG stream from the iOS panel. Keep the panel attached and close the connection when done. |
| `POST /mcp` | JSON-RPC for the selected guest. |
| `POST /mac-mcp` | JSON-RPC explicitly routed to the macOS desktop MCP. Start it beforehand. |
| `POST /ios-mcp` | JSON-RPC explicitly routed to the built-in iOS control adapter. Requires installed iOS firmware. |

Send the bearer header on every route. Upload IDs are 32 lowercase hex
characters. MCP request bodies are capped at 8 MiB and browser Origin
headers are rejected. The paired RPC blocks `mcp-*` lifecycle and info
requests and `ios-open`. Keep ADB or the Android UI available for setup.
Stopping the paired listener cuts off subsequent HTTPS requests.

Example RPC bodies for a status check and a generic Release build of
**Dumpling Dispatch** are shown below. The ID in the second body stands
for the real job ID returned after staging and commit.

```json
{"action":"status"}
```

```json
{"action":"build","id":"0123456789abcdef0123456789abcdef","scheme":"Dumpling Dispatch","sdk":"iphoneos","configuration":"Release"}
```

The Python CLI handles pinning and the trailer. For a raw MCP call use it
as the transport without writing a custom HTTPS client.

```sh
printf '%s\n' '{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}' |
  tools/cli/macdroid --server "$MACDROID_SERVER" --mcp-target macos mcp-rpc
```

Use `initialize`, then `notifications/initialized`, and inspect
`tools/list` before calling tools in a normal MCP client session. See the
[MCP catalog](mcp-tool-catalog.md) for executable options, schemas and examples.
