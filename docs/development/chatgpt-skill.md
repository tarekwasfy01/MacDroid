# ChatGPT MacDroid Control Skill

MacDroid includes a private ChatGPT plugin with the `macdroid-control` Skill.
It guides ChatGPT through the existing CLI and MCP workflows over ADB and the
paired HTTPS service. Download the [MacDroid Control 1.0.0 ZIP](../../plugins/macdroid-control/macdroid-control-1.0.0.zip). The source package is in
[`plugins/macdroid-control`](../../plugins/macdroid-control/).

The Skill does not host a server or create device access. To run commands,
ChatGPT needs a local shell with the MacDroid CLI and ADB, an installed MCP
connection using `tools/cli/macdroid-mcp`, or a paired HTTPS endpoint reachable
from that ChatGPT client. A private LAN address cannot be reached from cloud
ChatGPT unless the client has a route to it, such as an owner-managed VPN.
Pairing tokens and certificate pins stay in the secure client environment and
are never part of the plugin package.

The Skill guides project upload, scheme discovery, dependency resolution,
build/archive requests, logs, cancellation, and artifact retrieval. It tells
ChatGPT to query live MCP schemas and to distinguish unsigned build/archive
results from signed exports and App Store acceptance. For exact commands, see
the [CLI/MCP reference](command-reference.md) and
[real project workflow](real-project-workflow.md).
