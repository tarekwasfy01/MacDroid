---
name: macdroid-communications
description: "Use when connecting to MacDroid or choosing between USB or wireless ADB, local MCP, CLI, paired HTTPS, VPN, and remote display/control paths."
---

<!-- Copyright (c) 2026 Tarek Wasfy -->
<!-- SPDX-License-Identifier: GPL-3.0-or-later -->

# MacDroid communication paths

Select a route from live availability. A phone being paired in the past does
not prove that its service is running now. Discover installed tools and MCP
schemas before calling them; do not make up tool names, flags, endpoints, or
serials. For CLI syntax, follow the [command reference](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md).

## Route selection

1. **Local MCP bridge** is the most direct route when ChatGPT has a local shell
   and platform-tools. Start with `tools/cli/macdroid-mcp --serial SERIAL`.
   For Android-host-only operations, use `--android-only --serial SERIAL`.
   Read the live MCP tool list first and call only advertised tools. The app's
   Local MCP service and the host-side stdio bridge are distinct pieces.
2. **ADB** is the transport underneath USB and paired wireless debugging.
   Check `tools/cli/macdroid devices`; select a serial using `-s SERIAL` when
   several phones are attached. ADB wireless pairing codes expire and are not
   the same as the connected debug endpoint.
3. **CLI** (`tools/cli/macdroid`) exposes device, guest, job, logs, transfer,
   shell, and runner actions. Prefer explicit target/device selection and
   status reads before mutations. Host shell commands execute on the Mac that
   runs the CLI; guest commands are explicitly dispatched to the guest.
4. **Paired HTTPS** is useful when the Mac client is not attached by ADB.
   Start Network access in the app, then use the current `MACDROID_SERVER`,
   `MACDROID_TOKEN`, and `MACDROID_CERT_PIN` from a secure local environment.
   The CLI's `--server` route uses the app's authenticated HTTPS API. A LAN
   address is not reachable from cloud ChatGPT unless a reachable, owner-run
   VPN or other private route is configured.
5. **Remote display** is a separate user-interface stream/control feature.
   It does not replace build APIs or grant a process the macOS desktop's
   rendering context. Follow the [remote display architecture](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/architecture/arm64-remote-display.md).

## Boundaries that prevent wrong routing

- HTTPS access to MacDroid does not emulate Android `adbd`; Android host
  commands still need ADB or an explicitly exposed MacDroid API operation.
- ADB shell normally runs as Android's `shell` user, not root. `--as-root`
  only works if this device already has a usable `su`. Never claim root solely
  because the macOS guest has root-like controls.
- The app's local MCP server is not a public hosted MCP endpoint. Do not invent
  a remote URL or use an unverified port. Network MCP is available only through
  the documented authenticated app API and its live tool surface.
- Keep ADB, SMB, and the HTTPS service off the public internet. Use private LAN
  or a VPN controlled by the owner. Never expose pairing codes, bearer tokens,
  TLS certificate pins, or saved credentials in chat, logs, workflow JSON, or
  Git.
- Do not enable developer settings, disable Android restrictions, change guest
  security, unlock bootloaders, or run destructive cleanup unless that action
  is explicitly in scope.

## Common diagnostics

- No device: inspect USB cable/authorization or the current wireless ADB
  connection; do not reuse an old IP/port blindly.
- MCP initialize or tool listing fails: check device selection, app process,
  Local MCP state, and bridge startup independently. Use the actual error.
- HTTPS name resolution/connection fails: check host reachability and server
  state before changing account login or downloading Xcode components.
- Connection works but guest commands fail: inspect guest boot/login/session
  state. The Android host and macOS guest have different process namespaces.

Keep the exact command and sanitized error needed for debugging; redact
secrets. Report which transport was actually used and whether it reached the
Android host, macOS guest, or iOS guest.

## Detailed operation references

Keep `mcp-start macos` and `--mcp-target macos` explicit when the iOS
panel might be selected. The paired listener cannot bootstrap its own
connection or run ADB-only Android host commands. A remote bridge may
advertise Android tools that still need an authorized ADB device. Check
`isError` on MCP results and the MacDroid exit trailer on raw job responses.

- [ADB and HTTPS request mapping](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/transport-api.md)
- [MCP tool catalog and arguments](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/mcp-tool-catalog.md)
- [Full command syntax](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md)
