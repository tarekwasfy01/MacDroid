# Network access for XcodeServer

## Current state

The Mac-side client currently calls the Android build provider through ADB. This works over USB and Android Wireless Debugging, but the client still requires ADB and Android's exported content provider. There is no standalone MacDroid network server endpoint in the app yet.

## Intended remote transport

Add an opt-in, foreground **network server** mode so a Mac can submit and control jobs directly over a network without ADB. It must support both the local LAN and a private VPN address so an owner can operate the complete service while away from home. Keep the existing ADB transport for setup and recovery. The endpoint must expose the same job operations and use the same `BuildEngine`, queue, job IDs, project filtering, and result format so all transports behave consistently.

Required safeguards before enabling it:

- Start only after the user explicitly enables the server in the app; show its LAN/VPN address and port and provide a clear stop action.
- Use TLS with a device identity and a pairing flow that displays a short-lived secret or QR code. Require the Mac client to pin the paired identity; do not ship a shared default password or expose an unauthenticated build port.
- Support direct private-LAN access and access over an owner-managed VPN (such as WireGuard or Tailscale). Do not enable router port forwarding or UPnP automatically. A public relay is a separate future option and would require end-to-end encryption, explicit pairing, rate limits, revocation, and a documented relay trust model.
- Authorize every request, limit upload sizes and concurrent requests, validate paths and project archives, and keep build secrets out of logs.
- Keep XcodeServer mode gating for real builds; demo requests remain visibly marked as simulation.
- Make the Mac CLI accept a paired server URL and credential through protected local configuration or environment variables, while preserving `-s SERIAL` for ADB. All existing remote operations—project upload, SDK/scheme discovery, resolution, build, archive, cancellation, status/profile, log streaming, and artifact download—must work over the network API.

## Validation gate

Exercise pairing, reconnects, rejected and revoked clients, project upload, status/profile, SDK/scheme discovery, resolve, build, archive, cancellation, log streaming, and artifact download over both LAN and VPN paths. Test that disabling the server closes the listener and that a network interruption does not corrupt a queued job. Document the threat model before calling remote access production-ready.
