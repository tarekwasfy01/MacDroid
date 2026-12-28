# Architecture overview

MacDroid - XcodeServer is organized as a client, a controlled transport, an Android app/service, and a dedicated macOS guest. The aim is to make the Android device a remote build host that can be driven naturally from a Mac workstation.

The Android home screen lets the user choose the visible guest. **Mac VM** is the default interactive mode; **XcodeServer** enables remote jobs from an authorized ADB shell. The macOS and iOS guests are assigned separate Android service processes and per-guest worker cleanup, so changing the visible panel does not intentionally stop the other runtime. Xcode build, archive, signing and terminal actions stay pinned to the macOS root even while the iOS guest is selected. Concurrent runtime source wiring is in progress and still needs live Poco validation with iOS firmware installed.

See [ARM64 guest and remote display](arm64-remote-display.md) for the execution boundary, the current ADB/scrcpy display path, and the requirements for a separate guest-only stream.

See [ARM64 runner targets](../development/arm64-runners.md) for CLI/MCP dispatch across Android ADB, the macOS guest, and the iOS guest.

```mermaid
flowchart LR
  M[Mac workstation] --> C[macdroid CLI]
  M --> W[macdroid-workflow JSON runner]
  W --> C
  C --> A[ADB over USB or paired Wi-Fi]
  C --> H[Paired HTTPS over LAN or VPN]
  A --> P[Android build provider]
  H --> P
  P --> Q[Job queue and isolated workspace]
  Q --> G[Dedicated macOS guest]
  G --> X[Xcode 27 and Apple SDKs]
  X --> Q
  Q --> A
  A --> C
  C --> M
  M --> S[SMB share mounted in guest]
  S --> G
```

## Components

- `tools/cli/macdroid`: Mac-side command line for device discovery, status, project transfer, job control, log streaming, and artifact download.
- `tools/cli/macdroid-workflow`: JSON workflow dispatcher. Upload workflows use the job queue; mounted-SMB workflows invoke Xcode directly through MCP and keep DerivedData on guest storage.
- `app/src/main/java/dev/macdroid/s21/BuildProvider.java`: Android entry point used by the authorized ADB shell caller. The provider does not open a TCP listener.
- `BuildEngine.java`: job workspace, build request, queue, process supervision, logs, cancellation, and result handling.
- `DemoTools.java`: explicit fixture path for exercising the CLI and job lifecycle without invoking Apple tools.
- `HomeActivity.java`: Android-side user interface and device status.
- `tools/android/prepare.py`: adapts the pinned upstream app tree to MacDroid identity and adds the build service.

## Remote job lifecycle

The client sends a request via Android's provider call mechanism, uploads sources to a per-job workspace, then polls status or streams logs. The service validates requests, separates job data, and runs its queue. Build and archive operations are delegated to `xcodebuild` inside the configured guest. Completed products are returned as downloadable artifacts over the same ADB channel.

The current simulation exercises this contract and checks job isolation and failure behavior. A real guest run must validate process invocation, project compatibility, permissions, storage, and artifact integrity before the path is considered operational with Xcode 27.

SMB is an optional source path. The share is mounted inside macOS, so Xcode reads project files from that network volume without a separate MacDroid project upload. Workflow execution and SMB access are currently documented and implemented in the Mac-side runner, but guest-to-host reachability and a successful build from a mounted share still need a live Poco check.

## Security and operations

ADB pairing/USB authorization is the transport trust boundary. The app requires the DUMP permission on the provider, checks the caller UID, and accepts only the intended shell-side control flow. Treat uploaded Xcode projects as executable input because project build phases can run scripts. Use trusted computers and projects, and keep Apple signing material in the guest's protected credential store.
