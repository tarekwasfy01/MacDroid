# Root MCP in the guest

XcodeServer starts a full-access MCP process through MacDroid's guest loader.
The loader launches the worker as uid 0 inside its isolated macOS guest
context. The MCP can read and write the guest filesystem and run shell
commands as root. No sudo prompt or simulated typing in the guest desktop is
needed. The service listens on guest loopback and MacDroid relays authenticated
requests through the paired TLS API.

The MCP has full permissions over computer=/. Commands can modify or remove
guest data. Its bearer credential is generated on the phone and stored in
private app preferences. Keep the paired HTTPS credential and device private.
The loopback MCP endpoint requires its bearer token and rejects browser Origin
headers.

## Control

- macdroid server-start starts XcodeServer and the MCP worker.
- macdroid mcp-status checks the authenticated loopback endpoint.
- macdroid-mcp serves MCP over authorized ADB. Add
  --server https://PHONE:8765 with MACDROID_TOKEN and
  MACDROID_CERT_PIN to use the paired network relay.
- macdroid exec 'id' checks the command identity.
- macdroid mcp-stop stops the MCP process. server-stop shuts down the
  guest and the network server.

The guest loader runs the process as uid 0, but guest services that depend on
macOS's system launchd bootstrap domain may still be unavailable in this
runtime. This does not change MCP filesystem or command access. Verify service
specific behavior before relying on launchd-managed macOS features.
