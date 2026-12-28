# MCP in the macOS desktop session

XcodeServer setup stages the MCP binary, launcher and desktop tools from the
Android app assets. MacDroid opens Terminal through the guest panel to start
MCP in the logged-in macOS session. The launcher checks its GUI bootstrap
domain before the authenticated loopback listener starts. Setup also installs
an Aqua LaunchAgent that starts MCP at the next macOS login. `mcp-stop` shuts
it down for the current session.

The desktop MCP runs as the logged-in user and uses that user's file and
process permissions. The desktop must be unlocked. macOS can require Screen
Recording or Accessibility consent for individual desktop operations.

The existing ADB bridge and paired HTTPS relay expose the MCP protocol to
authorized clients. Use `macdroid mcp-start`, `macdroid mcp-status`,
`macdroid mcp-log` or `macdroid mcp-stop` to manage it. Use
`macdroid-remote status` to query the installed desktop helper.


## iOS guest

Choose **Set up or open iOS** from MacDroid to use the pinned iDroid firmware
setup with its separate iPhone filesystem. Switching guests ends the active
session. With iOS installed, select **Install IPA** to open iDroid's installer
for compatible unencrypted development builds. On an authorized ADB
connection, `macdroid screen` displays the active Android app, including the
iOS guest when it is on screen. `macdroid status` reports the selected guest.
Switch back to Mac in the Android app to use XcodeServer and the macOS MCP.
