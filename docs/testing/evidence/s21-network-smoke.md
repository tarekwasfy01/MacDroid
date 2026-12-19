# Galaxy S21 wireless server smoke test

**Captured:** 19 December 2026  
**Device:** Galaxy S21 SM-G991B  
**Android:** 15  
**App:** MacDroid 1.0.0-test, version code 4

## Result

The authenticated HTTPS endpoint started from the app's **Network access** screen and was reachable from the Mac over the same Wi-Fi LAN on port 8765. The reported certificate's SHA-256 pin matched the certificate presented by the phone.

- Authenticated `POST /rpc` through the MacDroid CLI: **HTTP 200**.
- Unauthenticated `POST /rpc`: **HTTP 401**.
- CLI status response: **mode `mac_vm`; macOS not present; `xcodebuild` not present**.
- The endpoint was stopped after the smoke test. Its session token is not recorded here.

This verifies the app's LAN transport, certificate pinning, bearer authentication, and status RPC. It does not verify access from a different network, VPN setup, project transfer, a build, archive creation, or Xcode 27. The session used a local test request; no Xcode toolchain exists in the Android guest yet.

## Follow-up

Re-enable wireless debugging on the S21 if its ADB connection drops. Before testing build jobs, select **XcodeServer** in the app and add Xcode 27 to a real macOS guest. Keep the token private and do not commit it.
