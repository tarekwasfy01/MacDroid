# Network access for XcodeServer

## Current state

MacDroid includes an opt-in TLS server on port `8765` and a Mac CLI transport for build and guest control. The app's **Network access** control starts and stops the listener and shows LAN/VPN URLs, a random bearer token, and the SHA-256 certificate pin. ADB remains the recovery path to start or stop the listener when the network is unavailable. The API reuses the app's existing build provider and job engine. On the Poco, HTTPS status, project upload, terminal control, and MCP `xcodebuild -version` were exercised on 2026-12-26. The earlier `/mcp` HTTP 404 came from an older test APK; the updated release app exposes the MCP route. This verifies transport, not a successful Xcode project build.

## Intended remote transport

The foreground **network server** supports direct LAN access and private VPN addresses so the owner can operate the complete service while away from home. ADB remains available for setup and recovery. Both transports use the same `BuildEngine`, queue, job IDs, project filtering, and result format.

Android host shell control stays on ADB because the app's HTTPS service runs with the MacDroid app UID and cannot impersonate Android's `adbd` shell or grant Android root. The MacDroid MCP bridge can combine that ADB connection (USB or wireless debugging over a trusted LAN/private VPN) with the paired HTTPS guest API. See [ARM64 runner targets](../development/arm64-runners.md).

Required safeguards before enabling it:

- Start only after the user explicitly enables the server in the app; show its LAN/VPN address and port and provide a clear stop action.
- Use TLS with a device identity and a pairing flow that displays a short-lived secret or QR code. Require the Mac client to pin the paired identity; do not ship a shared default password or expose an unauthenticated build port.
- Support direct private-LAN access and access over an owner-managed VPN (such as WireGuard or Tailscale). Do not enable router port forwarding or UPnP automatically. A public relay is a separate future option and would require end-to-end encryption, explicit pairing, rate limits, revocation, and a documented relay trust model.
- Authorize every request, limit upload sizes and concurrent requests, validate paths and project archives, and keep build secrets out of logs.
- Keep XcodeServer mode gating for real builds; demo requests remain visibly marked as simulation.
- The Mac CLI accepts `--server`, `--token`, and `--pin` (or `MACDROID_TOKEN` and `MACDROID_CERT_PIN`). Remote operations include project upload, SDK/scheme discovery, resolution, build/archive/export, job listing, individual or all-job cancellation, per-job or all-job cleanup, status/profile, log streaming, and artifact download; `-s SERIAL` remains the ADB option.
- `tools/cli/macdroid-workflow` dispatches JSON workflows over ADB or HTTPS. Upload mode uses the shared build queue. `mounted-smb` mode tells the guest to build directly from a previously mounted share; the project is not copied into the job inbox. SMB itself remains inside the private guest/host LAN or VPN path and is not exposed by MacDroid's HTTPS server.
- `guest-status`, `guest-start`, `guest-restart`, and `guest-stop` operate the macOS guest through ADB or authenticated HTTPS. `network-status`, `network-start`, and `network-stop` manage the listener over ADB so a stopped listener can be recovered from the Mac.
- XcodeServer commands and the macOS guest controls always address the macOS guest, even when iOS is the selected visible panel. The paired MCP endpoint supports `/mac-mcp` and `/ios-mcp`; `/mcp` remains the selection-based compatibility route. Use `tools/cli/macdroid --server URL --mcp-target macos mcp-rpc` or `--mcp-target ios` to choose explicitly. `tools/cli/macdroid-mcp --server URL` defaults its guest MCP calls to macOS and still exposes the separate iOS control tools.
- The iOS panel stream uses `/ios-stream` and no longer depends on which guest is selected in the Android UI. Both guests need installed firmware, and the panel connection is only available while its guest runtime is actually running.

Separate Android processes and guest-scoped worker cleanup are implemented in source. Simultaneous operation, shared GPU behavior, and keeping an Xcode build running while iOS is active still require a live Poco test after iOS firmware is installed; this source state is not a concurrency certification.

## Validation gate

Exercise pairing, reconnects, rejected clients, project upload, status/profile, SDK/scheme discovery, resolve, build, archive, cancellation, log streaming, and artifact download over both LAN and VPN paths. Test that disabling the server closes the listener and that a network interruption does not corrupt a queued job. The current implementation rotates its bearer token each time the server starts; test token revocation and interface changes. Document the threat model before calling remote access production-ready.
