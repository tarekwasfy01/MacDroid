# Real Xcode project workflow

MacDroid has two ways to move a project from a Mac to the Android-hosted macOS
guest. ADB works over USB or Android wireless debugging. The paired HTTPS
server works over the local network or a private VPN. Both hand projects to
the same build queue.

## The short workflow

On the Mac that has the source project, run:

```sh
tools/cli/macdroid -s DEVICE upload
```

The Finder picker asks for the source folder. The CLI finds an Xcode workspace
or project inside it, asks which one to use if there are several, and skips
common build caches. ADB is the default transport. The original source folder
is only read.

Then list schemes and build a generic iOS device target:

```sh
tools/cli/macdroid -s DEVICE schemes JOB
tools/cli/macdroid -s DEVICE resolve JOB --scheme AppScheme
tools/cli/macdroid -s DEVICE build JOB --scheme AppScheme --sdk iphoneos
tools/cli/macdroid -s DEVICE log JOB
tools/cli/macdroid -s DEVICE download JOB
```

Use `--sdk macosx` for a macOS target. The build service currently disables
code signing and simulator destinations. Archives and exports are separate
commands. Signing identities and profiles must already be installed in the
guest for a signed archive.

## HTTPS instead of ADB

Start **Network access** in MacDroid and copy its LAN or private VPN URL, token,
and certificate pin into local shell variables. Keep the token and pin out of
chat, source control, and shared logs.

```sh
export MACDROID_SERVER='https://PHONE-IP:8765'
export MACDROID_TOKEN='value-from-the-phone'
export MACDROID_CERT_PIN='sha256-pin-from-the-phone'
tools/cli/macdroid --server "$MACDROID_SERVER" upload
```

Continue with the same `schemes`, `resolve`, `build`, `log`, and `download`
commands, adding `--server "$MACDROID_SERVER"` to each. Keep using the paired
certificate pin and token in the environment. The server should stay on a
private LAN or owner-managed VPN.

## MCP and terminal control

The Local MCP sidecar exposes shell tools over authorized ADB. The Mac-side
bridge is `tools/cli/macdroid-mcp`; `tools/cli/macdroid exec 'xcodebuild -version'`
uses the same MCP command tool. `tools/cli/macdroid terminal` opens an
interactive guest shell. These paths can run arbitrary Xcode CLI commands and
are useful for diagnostics. The `upload` and `build` commands are simpler for
normal project work because they track a project job and collect logs and
artifacts.

The HTTPS service has a dedicated MCP route when Local MCP is active. On the
Poco release app updated on 2026-12-26, `POST /mcp` and `xcodebuild -version`
were verified over HTTPS. Network build and project-upload API requests also
worked. This updates the earlier 404 observation, which came from the older
test APK. Direct SMB workflow execution and guest reachability to a host share
remain unverified. See the [workflow guide](workflows.md).

## Verified Poco run

A user-owned iOS project was staged with its Xcode project, Swift sources,
asset catalog, and README. It was transferred both through ADB and through
paired HTTPS. Both transfers completed. The project remains in the Poco build
queue.

The Poco reports Xcode 27.3 (27C47), and `xcodebuild -version` works through
the MCP shell. The real iOS build did not reach source compilation. Xcode
aborted in project discovery with `assertion failure: "error" -> 141`; the
same failure occurred through the ADB build API, the HTTPS build API, and a
direct MCP `xcodebuild -list` invocation. This points to the Xcode guest/runtime
setup rather than a project-source error. No successful real Xcode build is
claimed.

## Transport choice

| Path | Project transfer | Xcode commands | Job logs and artifacts | Current result |
| --- | --- | --- | --- | --- |
| ADB CLI | Yes | Build API and MCP shell | Yes | Transfer and command execution work; Xcode aborts before compiling |
| HTTPS CLI | Yes | Build API and interactive terminal | Yes | Transfer works; Xcode aborts before compiling |
| MCP over ADB | Not a folder picker | Arbitrary guest shell commands | Shell output only | Tool list and `xcodebuild -version` verified |
| MCP over HTTPS | Not a folder picker | Arbitrary guest shell commands | Shell output only | `/mcp` and Xcode version query verified on the updated release app |

Use the CLI upload and build job flow for routine work. Use MCP or the terminal
for diagnostics and commands that need direct Xcode arguments.
