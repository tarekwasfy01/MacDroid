# ChatGPT MacDroid Control Skills

MacDroid includes a private ChatGPT plugin with a coordinator skill and
specialist skills for communications, build workflows, ARM64 runners, and the
macOS guest worker handoff. Download [MacDroid Control 1.1.0](../../plugins/macdroid-control/macdroid-control-1.1.0.zip)
or browse the [plugin source](../../plugins/macdroid-control/).

The communication skill explains USB and wireless ADB, the local stdio MCP
bridge, CLI dispatch, the paired HTTPS API, VPN reachability, and remote display
boundaries. The workflow skill covers upload queue and mounted SMB transfer,
saved Android workflows and GitHub polling, artifacts, signing, and alternate
workers. The runner skill distinguishes Android ELF, macOS guest Xcode, and the
separate iOS guest; it does not claim global process redirection. The worker
skill explains staging, booted desktop-session handoff, dynamic endpoint/token
files, status checks, and troubleshooting.

The Skill does not host a server or create device access. To run commands,
ChatGPT needs a local shell with the MacDroid CLI and ADB, an installed MCP
connection using `tools/cli/macdroid-mcp`, or a paired HTTPS endpoint reachable
from that ChatGPT client. A private LAN address cannot be reached from cloud
ChatGPT unless the client has a route to it, such as an owner-managed VPN.
Pairing tokens and certificate pins stay in the secure client environment and
are never part of the plugin package.

The plugin guides project upload, mounted-share builds, scheme discovery,
dependency resolution, build/archive requests, logs, cancellation, and artifact
retrieval. It asks ChatGPT to query live MCP schemas and distinguish unsigned
build/archive results from signed exports and App Store acceptance. For exact
commands and examples, see the [CLI/MCP reference](command-reference.md),
[build workflows](workflows.md), [Android workflows](android-workflows.md),
[network access](../architecture/network-access.md), [guest worker](guest-build-worker.md),
[ARM64 runner targets](arm64-runners.md), and [remote display](../architecture/arm64-remote-display.md).

The plugin is still private. The public GitHub source folder and ZIP make its
source reviewable but do not grant installation access to other ChatGPT
accounts. The package contains no device serial, pairing code, server URL,
bearer token, TLS pin, Apple credential, certificate, or private key.
