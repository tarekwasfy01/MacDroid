---
name: macdroid-control
description: "Operate an existing MacDroid XcodeServer from ChatGPT: select ADB, MCP, CLI, or paired HTTPS access; run and monitor Xcode jobs; retrieve build results. Use only when MacDroid connectivity is configured."
---

<!-- Copyright (c) 2026 Tarek Wasfy -->
<!-- SPDX-License-Identifier: GPL-3.0-or-later -->

# MacDroid Control

Use this Skill when the user asks to inspect or operate their MacDroid Xcode
Server, transfer an Xcode project, build or archive it, inspect logs, or return
artifacts. Start with the narrowest operation that completes the request.

## Pick a working connection

First discover which MacDroid integration is actually available in this
ChatGPT session. Do not invent a MacDroid MCP tool, server address, device
serial, or credential.

1. If a connected MacDroid MCP server is available, initialize it and request
   `tools/list`. Use the live schemas; do not assume stale tool names or
   arguments.
2. Otherwise, if a local shell and the MacDroid repository/CLI are available,
   use `tools/cli/macdroid`. Use `macdroid devices` to discover ADB devices and
   pass `-s SERIAL` when more than one device is connected. ADB can inspect and
   start services on a device reachable from that host.
3. If ADB is unavailable but the user has configured the paired HTTPS service,
   use `--server "$MACDROID_SERVER"` with `MACDROID_TOKEN` and
   `MACDROID_CERT_PIN` supplied by the secure client environment. Never print
   those values. HTTPS can reach the phone from a remote network only when the
   client can route to it, such as through the owner's VPN.
4. If none is available, report exactly what connection is missing and give
   the user the corresponding setup step. Do not claim to control the device.

Prefer the build API over MCP shell for normal Xcode jobs. Use MCP for live
guest commands, mounted-share workflows, diagnostics, or operations the build
API does not expose. ADB is needed to start a stopped network listener; a
running paired HTTPS server can handle subsequent supported requests.

## Inspect and prepare

- Check the app/device and server state before starting another VM or server.
  Useful commands include `status`, `server-status`, `network-status`,
  `mcp-status`, `jobs`, `sdks`, and `schemes JOB`.
- For an ADB connection, the CLI form is
  `tools/cli/macdroid -s SERIAL COMMAND`. For a paired HTTPS connection, add
  `--server "$MACDROID_SERVER"`; keep the token and certificate pin in the
  environment, not in command text, repository files, or chat messages.
- To start the paired server while ADB is available, use
  `network-start`. To start the XcodeServer profile, use `server-start`.
  Check their status before proceeding. Do not print or commit output that
  contains pairing credentials.
- For MCP over ADB, start Local MCP with `mcp-start`, check `mcp-status`, then
  use the stdio bridge `tools/cli/macdroid-mcp --serial SERIAL` when the host
  supports local MCP processes. For paired HTTPS, the bridge accepts
  `--server "$MACDROID_SERVER"` and uses the same protected environment
  variables. Ask MCP for its current tools and schemas before calling them.
- A mounted SMB project can avoid uploading source files. Confirm the share is
  mounted inside the guest, then use an MCP guest command from that path. For
  ordinary local projects, use the upload/job flow below.

## Build a project

1. Identify the requested project root and platform. Preserve the user's
   project files; do not rewrite project settings unless asked.
2. Upload the project folder with `upload PROJECT_ROOT`, then inspect its
   schemes with `schemes JOB`.
3. Resolve dependencies before compiling, using the selected scheme, SDK, and
   deployment target. For example:

   ```sh
   tools/cli/macdroid -s SERIAL resolve JOB --scheme SCHEME --sdk iphoneos --deployment 17.0
   tools/cli/macdroid -s SERIAL build JOB --scheme SCHEME --sdk iphoneos --deployment 17.0
   ```

   Use `macosx` for a macOS target. Use the deployment target requested by the
   project; do not silently raise or lower it. Use `archive JOB` only when the
   user asks for an archive or distribution preparation.
4. Monitor with `jobs` and `log JOB`. If a job fails, return the relevant
   compiler/worker error and fix only a cause supported by the logs. Do not
   launch duplicates while a job is still active.
5. Retrieve requested products with `download JOB`. Confirm the expected
   artifact exists and report the observed result. A successful command is
   not proof that a downloaded artifact is complete; validate its container
   and expected files when practical.

## Report what the result proves

- Say a real build succeeded only when the live Xcode log contains
  `** BUILD SUCCEEDED **` or the equivalent successful MCP job result. Label
  demo-mode output as simulation.
- Distinguish an unsigned generic build/archive from a signed distribution
  archive, an exported IPA, an App Store Connect upload, and App Review. Never
  call an app Store-ready or accepted unless those specific steps have been
  verified.
- For App Store SDK questions, check Apple's current submission requirements
  and compare them with the actual SDK and deployment target from the build.
  State the check date and any unverified signing, metadata, or review steps.
- Mention guest disk limits before large operations. Do not run broad cleanup,
  cancel all jobs, delete projects, or alter guest security settings unless the
  user requested that action.

## Keep access safe

- Treat ADB access and MCP shell tools as powerful access to the guest. Use
  commands that directly serve the user's request; avoid arbitrary deletion,
  credential extraction, or unrelated system changes.
- Never expose Apple passwords, two-factor codes, signing private keys, paired
  bearer tokens, or certificate pins. Do not add them to files, logs, examples,
  or Git.
- Keep network access on the paired TLS service over a trusted LAN or an
  owner-managed VPN. Do not recommend exposing the listener directly to the
  public internet.
- Do not stop a running build or guest session just to switch transports.
  Preserve job IDs and use the same job for status, logs, and downloads.
