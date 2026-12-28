# MacDroid Control skill plugin

Copyright (c) 2026 Tarek Wasfy. Licensed under GPL-3.0-or-later.

MacDroid Control is a private ChatGPT skill plugin for operating an already
available MacDroid installation. It includes a coordinator skill plus focused
guides for communication paths, build handoffs, ARM64 targets, and the macOS
guest worker. It teaches route selection from live state and evidence-based
reporting; the skill itself does not connect to a phone or host a service.

## Skills

- `macdroid-control`: choose the available route, target, workflow, and evidence
  checks; links the specialist skills below.
- `macdroid-communications`: USB or wireless ADB, local MCP, CLI, paired HTTPS,
  VPN reachability, and remote display/control boundaries.
- `macdroid-build-workflows`: upload queue, mounted SMB, saved Android flows,
  GitHub polling, artifacts, signing, and alternate workers.
- `macdroid-arm64-runner`: what can run on Android, macOS, or iOS; target
  selection and limits of ARM64 execution.
- `macdroid-worker-bridge`: how the guest worker is staged and handed off to
  the booted desktop session, including startup, status, and troubleshooting.

## Canonical documentation

- [Command reference](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md)
- [Build workflows and SMB](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/workflows.md)
- [Android saved workflows](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/android-workflows.md)
- [Network access](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/architecture/network-access.md)
- [Guest build worker](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/guest-build-worker.md)
- [Native build worker](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/native-build-worker.md)
- [ARM64 runners](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/arm64-runners.md)
- [Remote display architecture](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/architecture/arm64-remote-display.md)
- [Local MCP](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/local-mcp.md)

## Safety and verification

The plugin never contains ADB serials, wireless pairing codes, server URLs,
bearer tokens, TLS pins, Apple credentials, certificates, or signing keys.
Only use connection details supplied by the live local environment. ADB shell
is Android's shell user; root is available only if the device already exposes
`su`. An HTTPS MacDroid endpoint does not become an Android `adbd` endpoint.
Do not expose ADB, SMB, or the MacDroid server to the public internet.

Treat source documentation, an installed APK, and live device behavior as
separate evidence. A skill or source change does not prove that a packaged app
contains it. Confirm the current device, worker state, Xcode version, logs, and
artifact files. Call a build successful only when the live job or log reports
success; describe simulated runs, archives, signed exports, uploads, and review
as separate outcomes.

## Package

The source folder is [`plugins/macdroid-control`](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/tree/main/plugins/macdroid-control).
The versioned ZIP in this folder is the import bundle for workflows that accept
Agent Plugins packages. The plugin remains private; publishing its source in
GitHub does not make the private plugin installable by other ChatGPT accounts.

## Skill source updates

The repository Skill sources include the expanded command, MCP and workflow
references. The existing downloadable ZIP contains the previous packaged
version. Use the [current source skills](skills/) to review the updates.
