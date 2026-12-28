# Guest toolchains and release cleanup

Copyright (c) 2026 Tarek Wasfy. GPL-3.0-or-later.

## Route the command to the right machine

The Mac running the CLI, Android host, macOS guest, and iOS guest have different
filesystems and privileges. Install Darwin ARM64 tools in the macOS guest.
An Android ELF tool cannot replace a Darwin executable. The desktop MCP can
run commands as its configured user. The Xcode build worker is a separate
service with its own job queue and bootstrap requirements.

From the MacDroid repository root, select the authorized device explicitly:

```sh
tools/cli/macdroid -s DEVICE status
tools/cli/macdroid -s DEVICE mcp-status macos
tools/cli/macdroid -s DEVICE --target macos --timeout 90 runner-exec 'uname -m; id; xcodebuild -version; command -v go || true'
```

For paired HTTPS, replace `-s DEVICE` with
`--server "$MACDROID_SERVER"` and supply the token and certificate pin in the
local environment. Keep them out of source, chat and command logs. The
private LAN or VPN must reach the phone. For direct MCP use the
`macdroid-mcp --mcp-target macos` stdio bridge, initialize it, list tools,
then call its live `run_command` tool with the intended working directory and
timeout. Its command can modify the guest. The wrapper's `runner-exec` uses
this same bridge. The desktop must be logged in and the helper ready.

Check `jobs`, `log JOB` and worker status before starting another build.
If desktop MCP responds but the build worker reports a bootstrap error,
inspect the guest worker handoff guide. Start the staged worker through the
logged-in desktop session when required. Never infer root from ADB shell
identity or a working desktop MCP. A timeout does not establish that the
remote process stopped.

## Go: stage first, install globally when approved

The Apps 2 Code Transpiler investigation reported Go 1.26 staged in the
guest under `~/ct-toolchain/go`. Its initial global install was pending sudo
approval. A later guest release build succeeded using an explicit PATH to
the staged toolchain. This historical result does not establish today's
global installation state. Check `command -v go`, `go version` and
`go env GOROOT GOARCH CGO_ENABLED` in the guest.

The included [prepare-go.sh](../../tools/guest-probes/prepare-go.sh) stages a
specified Go release for the guest's architecture, verifies the archive
against the official Go release metadata, and removes the temporary download.
It refuses to overwrite an existing staged version. Choose the version required
by the project's go.mod and toolchain directive. See
[Go installation](https://go.dev/doc/install) and
[Go toolchain selection](https://go.dev/doc/toolchain).

Transfer the script through an authorized build upload or the MCP command
bridge. The following example encodes only the public repository script to
avoid shell quoting problems. Run on the Mac from the repository root:

```sh
SCRIPT=$(base64 < tools/guest-probes/prepare-go.sh | tr -d '\n')
tools/cli/macdroid -s DEVICE --target macos --timeout 120 runner-exec \
  "mkdir -p \"\$HOME/MacDroid/toolchains\"; printf '%s' '$SCRIPT' | /usr/bin/base64 -D > \"\$HOME/MacDroid/toolchains/prepare-go.sh\""
unset SCRIPT
tools/cli/macdroid -s DEVICE --target macos --timeout 900 runner-exec \
  '/bin/bash "$HOME/MacDroid/toolchains/prepare-go.sh" 1.26.0'
```

The example version is historical. Check free space and network access before
downloading. The staging command runs without sudo. For a build that needs
the staged version, pass an explicit PATH and a project-specific cache:

```sh
tools/cli/macdroid -s DEVICE --target macos --timeout 900 runner-exec \
  'export PATH="$HOME/MacDroid/toolchains/go1.26.0/bin:$PATH"; export GOCACHE="$HOME/MacDroid/build-cache/Example"; go version; go env GOROOT GOARCH CGO_ENABLED; xcrun --find clang'
```

For a system-wide installation, wait for active builds to finish. Open the
interactive guest terminal with `tools/cli/macdroid -s DEVICE terminal`.
In the guest terminal run

```sh
/bin/bash "$HOME/MacDroid/toolchains/prepare-go.sh" 1.26.0 --global
/usr/local/bin/go version
/usr/local/bin/go env GOROOT
```

The script uses sudo to copy into `/usr/local/go-1.26.0` and create
`/usr/local/bin/go` and `gofmt` links. It refuses to overwrite existing
destinations or links. Inspect existing installations first and plan an
explicit migration if needed. Enter sudo credentials only at the guest's
interactive prompt. A remote noninteractive MCP command cannot safely supply
an interactive sudo password. If installation stops partway, inspect the
destination and links before retrying. The staged copy remains until reviewed
for cleanup. A global install does not automatically change PATH for an
already running LaunchAgent. Use absolute paths or set PATH in the worker's
build environment and verify it there.

For CGO/Gio builds, check Xcode and SDK availability with `xcrun --find clang`
and `xcrun --show-sdk-path`. Set `CGO_ENABLED=1` and an appropriate CC
when required. Use the project's own build script and record the Go/Xcode
versions. Go source compilation does not prove a signed Store package.

## Other global toolchains

Use the same sequence for Rust, Node.js, Python, Java or .NET. Read the
project's pinned version, check guest architecture and free space, and obtain
the vendor's signed installer or verified official distribution. Stage it
under the guest user's toolchain directory first. Use the vendor-supported
system installer or a reviewed versioned directory under `/usr/local` with
interactive sudo when a global install is requested. Avoid replacing Apple
system runtimes. Package managers may have their own ownership and PATH rules.
Verify both an interactive shell and the actual worker environment. Keep a
record of installed versions and rollback paths. Do not copy tokens or private
registry credentials into scripts.

## Always close out the final release build

After the last release build, remind the operator to clean disposable caches
and temporary jobs. Do this only after checking no build is active and after
copying and verifying the required release artifacts, logs, dSYMs, archives
and signing/export evidence. Never delete source, signing identities,
profiles, installed toolchains or the only copy of a release.

1. Inspect `tools/cli/macdroid -s DEVICE jobs` and the selected job log.
2. Download the required result into a fresh local directory and inspect it.
3. For an explicitly selected completed queue job, `tools/cli/macdroid -s DEVICE clean JOB`
   deletes its remote job data and staged workspace. This is irreversible.
   Avoid `clean-all` unless every stored job has been reviewed and the
   operator explicitly wants all of them removed.
4. For manually configured builds, inspect the exact per-job DerivedData and
   GOCACHE directories. Remove only the confirmed disposable directories after
   the build has exited. `go clean -cache -testcache` clears the cache selected
   by the current environment. Set GOCACHE to the dedicated project cache
   first. Do not clear the shared module cache with `-modcache` by default.
5. Check free space with `df -h /` and report what was retained and removed.
   Keep the final release and its checksums. If retention is unclear, report
   the cleanup candidates and ask before deleting them.

The Code Transpiler investigation also distinguished a guest build from the
Mac-side signing and upload step. Verify the actual packaged Xcode/SDK metadata
and Apple upload response separately. Follow the local Apple signing
instructions and never include signing secrets in a plugin or repository.

## Additional toolchain checks

| Tool | Guest checks | Installation route |
| --- | --- | --- |
| Rust | `rustc -Vv; cargo -V; rustup show` | Follow [rustup](https://www.rust-lang.org/tools/install). Configure the intended user and toolchain directories. For shared access, review permissions and the vendor's installation procedure before making them system-wide. |
| Node.js | `node --version; npm --version; command -v node` | Obtain the architecture-matched [Node.js distribution](https://nodejs.org/en/download). Verify signed checksums or the installer signature. A versioned directory with explicit PATH avoids replacing system files. |
| Java | `/usr/libexec/java_home -V; java -version` | Choose an approved [Temurin installer](https://adoptium.net/installation/) or another vendor JDK. Verify the installer and select JAVA_HOME in the worker environment. |
| .NET | `dotnet --info; dotnet --list-sdks` | Follow the [macOS installation guide](https://learn.microsoft.com/en-us/dotnet/core/install/macos). Match the architecture and global.json SDK selection. |
| Xcode | `xcode-select -p; xcodebuild -version; xcrun --show-sdk-path` | Select the intended installed Xcode developer directory. Check matching SDK and Metal components separately. |

For a vendor-provided macOS package, inspect its signature with
`pkgutil --check-signature /path/to/installer.pkg`. After verifying the
publisher and obtaining approval, an administrator can use
`sudo installer -pkg /path/to/installer.pkg -target /` in the guest terminal.
This may run package scripts with administrator privileges. Verify the
installed version and executable path through the same MCP route used for
builds. Record changes and preserve existing versions needed by other jobs.
