# MacDroid Control skill plugin

Copyright (c) 2026 Tarek Wasfy. Licensed under GPL-3.0-or-later.

This private ChatGPT plugin packages a Skill for operating an existing MacDroid
XcodeServer. It teaches ChatGPT to choose an available MacDroid MCP connection,
the `tools/cli/macdroid` CLI over ADB, or the paired HTTPS API. It does not
include a hosted server, ADB device credentials, pairing tokens, or certificate
pins. ADB control requires the CLI and Android platform tools on a machine that
can reach the device. Remote HTTPS control requires the app's paired server and
the token and certificate pin to be configured securely in the client.

The Skill gives workflow instructions; it cannot provide device connectivity by
itself. If no MacDroid MCP or local shell/CLI is available to ChatGPT, the user
must connect one before asking it to run commands. The HTTPS server must be
reachable from the ChatGPT client (typically over an owner-managed VPN); a
private LAN address alone is not reachable from cloud ChatGPT.

## Contents

- `skills/macdroid-control/SKILL.md` — route selection, build/archive workflow,
  result checks, and credential handling.
- `plugin.json` — private plugin manifest.

The source is also available in the repository at
[`plugins/macdroid-control`](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/tree/main/plugins/macdroid-control).

## Download

Download [MacDroid Control 1.0.0](macdroid-control-1.0.0.zip) from this folder. The ZIP contains the plugin manifest, Skill, and license. Use it with a plugin installation or import workflow that accepts Agent Plugins packages. The ZIP does not configure device connectivity.
