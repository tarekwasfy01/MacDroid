# Privileged guest worker

XcodeServer starts the build worker and requests installation of the privileged
MCP service when Xcode is present. The first installation opens Terminal in the
unlocked macOS guest and asks for a macOS administrator password using sudo.
MacDroid does not store or supply the password. Subsequent guest boots start
the root MCP through the system LaunchDaemon `dev.macdroid.mcp`, with
KeepAlive enabled. The build worker continues to run in the desktop session.

The daemon exposes the full MCP profile with `computer=/`. Its command tool
runs as root and can modify the guest. macOS protections such as SIP, TCC and
filesystem restrictions still apply. The service listens on guest loopback
and requires a randomly generated bearer credential. Android stores the
credential in private app preferences and relays authenticated requests over
the existing paired HTTPS endpoint. The app disables Android backups.

## Control

- `macdroid server-start` requests setup. Approve the sudo prompt in the
  guest Terminal if `privilegedMcp=approval_required` appears.
- `macdroid mcp-status` reports readiness. `macdroid mcp-start` retries
  setup after a failed or dismissed prompt.
- `macdroid-mcp` exposes the MCP interface over authorized ADB. Add
  `--server https://PHONE:8765` with the pairing token and certificate pin
  in `MACDROID_TOKEN` and `MACDROID_CERT_PIN` for the network relay.
- `macdroid exec 'id'` runs a guest command through the same privileged
  interface. Use the same `--server` option for network execution.
- `macdroid mcp-stop` opens a sudo prompt to remove the LaunchDaemon and
  its installed files. `server-stop` shuts down the guest and leaves the
  installation available for the next boot.

Never publish the pairing token or MCP credential. A client with the paired
network token can invoke root commands. Use a trusted LAN or private VPN,
and remove the service when privileged access is no longer needed. Root
service installation and operation depend on the guest runtime supporting
sudo and system launchd. Verify `macdroid exec 'id'` reports uid 0 on the
target device before relying on privileged operations.
