# MacDroid Control plugin

Copyright (c) 2026 Tarek Wasfy. GPL-3.0-or-later.

The [MacDroid Control 1.2.1 source](../../plugins/macdroid-control/) includes
five skills, a local stdio MCP server, a portable launcher, workflow schemas,
a searchable index and troubleshooting recipes. See the
[plugin README](../../plugins/macdroid-control/README.md) for installation,
connection configuration, packaging and platform limitations.

## Run locally

```sh
python3 plugins/macdroid-control/runtime/launch.py cli devices
python3 plugins/macdroid-control/runtime/launch.py mcp
python3 plugins/macdroid-control/runtime/launch.py guest-mcp --mcp-target macos
python3 -m unittest discover -s plugins/macdroid-control/tests -v
```

The structured MCP tools cover connection checks, build submission, status,
artifact downloads, guest screenshots, diagnostics and documentation search.
The lower-level guest MCP offers additional live tools. A host needs local
stdio support and authorized device access. A plugin installation alone
cannot connect a cloud session to a private LAN.

## Package

Download the [1.2.1 source ZIP](../../plugins/macdroid-control/macdroid-control-1.2.1-source.zip).
The repository also contains source. The preparation script creates a standalone
ZIP with the Mac-side CLI and helper source, Mirrorcord source, fixtures,
documentation and licenses. Optional official scrcpy archives are verified
against pinned hashes and unpacked into a per-user cache at launch. Review
upstream Android SDK terms before redistributing bundled ADB.

``sh
sh plugins/macdroid-control/tooling/fetch-tools.sh /tmp/macdroid-scrcpy
python3 plugins/macdroid-control/tooling/prepare.py --tools /tmp/macdroid-scrcpy --output /tmp/macdroid-control-1.2.1.zip
```

The checked-in 1.1.0 ZIP is a legacy skills-only package. The 1.2.1 source
is authoritative for the new tools. Do not treat the old ZIP as the new
package. The Android app, VM images, Xcode and signing credentials are
installed separately.

## Verification

The local tests exercise MCP discovery, search, archive path validation and
a simulated build/download chain. Real device connectivity, Xcode builds,
signing and guest screen permissions require separate live verification.
See [build workflows](workflows.md), [local MCP](local-mcp.md),
[network access](../architecture/network-access.md) and
[remote display](../architecture/arm64-remote-display.md).

See [guest toolchains and release cleanup](guest-toolchains-and-cleanup.md) for Go, worker handoff and cache retention.
