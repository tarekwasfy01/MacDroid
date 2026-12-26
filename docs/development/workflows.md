# MacDroid remote workflows and SMB projects

MacDroid accepts a versioned JSON workflow from the Mac-side runner. The
runner dispatches Xcode work to the macOS guest over ADB or the paired HTTPS
control service. Choose one of two source modes:

| Source mode | Project location while building | Result handling | Dispatch path |
| --- | --- | --- | --- |
| `mounted-smb` | A share already mounted inside the guest macOS | `.xcresult` and optional `.xcarchive` are written into the share | MCP shell command over ADB or paired HTTPS |
| `upload` | Project is staged in the MacDroid job workspace | Job log and tarball are collected back on the Mac | Build queue over ADB or paired HTTPS |

The SMB mode reads project files from their share as Xcode requests them. It
does not create a second project upload in the MacDroid job inbox. Network
reads still travel over SMB. `DerivedData` is kept on the guest's local disk;
this avoids placing Xcode's high-churn cache on a network filesystem. Result
bundles and archives go to the configured share path so they are available on
the Mac that owns the share.

## Set up an SMB share

On the Mac that owns the project:

1. In System Settings, open **General → Sharing → File Sharing**.
2. Share a dedicated project folder and grant a dedicated account the access
   it needs. Xcode only needs to read the project source. Create a
   `MacDroidResults` subfolder with write access for result bundles and
   archives. The current workflow requires the results folder to be inside
   the same mounted share.
3. Keep the share on the private LAN or an owner-managed VPN. Do not forward
   SMB port 445 from a router or expose it to the public internet.
4. Find the host Mac's private IP address. Use that address in the SMB URL if
   local name discovery does not work.

In the interactive macOS guest, use Finder → **Go → Connect to Server** and
enter `smb://HOST-IP/SHARE-NAME`. Sign in with the share account and note the
mounted path under `/Volumes`. The guest must be able to reach the host Mac on
the network. That path is specific to the mounted share name.

You can mount the share in Finder first, or provide an optional `shareURL`
such as `smb://builder@192.168.1.20/ProjectShare` in the workflow source.
The runner then asks the guest to mount it using `mount_smbfs -N` when it is
not already mounted. This requires guest credentials already available to
macOS or a share that allows passwordless access. If authentication fails,
connect in Finder and retry. The runner checks that the target is an SMB
mount before building and refuses to mount over a nonempty directory.
Never put a password in the URL. The phone's reachability to a host share,
SMB read/write behavior, and Xcode behavior on that volume still need a
live device check.

## Workflow file format

The runner intentionally uses JSON so it needs no YAML package. A workflow
contains one Xcode action and a source definition. Paths in `mounted-smb`
refer to the guest macOS filesystem, not the Mac-side filesystem.
Editable examples are in [examples/workflows](../../examples/workflows).
Replace the example paths and scheme before running them.

### Build directly from a mounted share

```json
{
  "version": 1,
  "name": "ios-release-build",
  "source": {
    "mode": "mounted-smb",
    "shareMount": "/Volumes/ProjectShare",
    "shareURL": "smb://builder@192.168.1.20/ProjectShare",
    "guestProject": "/Volumes/ProjectShare/MyApp/MyApp.xcworkspace"
  },
  "scheme": "MyApp",
  "sdk": "iphoneos",
  "configuration": "Release",
  "action": "build",
  "deployment": "17.0",
  "resultRoot": "/Volumes/ProjectShare/MacDroidResults"
}
```

Validate it and dispatch it over wireless/USB ADB:

```sh
tools/cli/macdroid-workflow validate ./macdroid-workflow.json
tools/cli/macdroid -s DEVICE_SERIAL guest-start
tools/cli/macdroid -s DEVICE_SERIAL mcp-start
tools/cli/macdroid-workflow -s DEVICE_SERIAL run ./macdroid-workflow.json
```

Keep the guest running and keep its share mounted until Xcode finishes. For
network dispatch, start the guest and Local MCP in MacDroid first, then start
Network access and use `--server` as shown below. The queued `upload` workflow
uses the build API and does not need Local MCP.

`resultRoot` must be on the mounted share. Each run creates a uniquely named
directory containing `Build.xcresult`; archive workflows also create
`App.xcarchive`. The runner creates a separate guest-local DerivedData path
under `/Users/darwin/MacDroid/WorkflowDerivedData/`. By default it passes
`CODE_SIGNING_ALLOWED=NO`. Set `"allowSigning": true` only when the intended
signing identity and provisioning profiles are already installed in the
guest. The workflow never embeds passwords, certificates, or signing keys.

Use the authenticated network server in place of ADB:

```sh
export MACDROID_SERVER='https://PHONE-IP:8765'
export MACDROID_TOKEN='token-shown-by-MacDroid'
export MACDROID_CERT_PIN='certificate-pin-shown-by-MacDroid'
tools/cli/macdroid-workflow --server "$MACDROID_SERVER" run ./macdroid-workflow.json
```

The app's **Network access** and **Local MCP server** must both be running for
network workflow dispatch. The Mac client checks the paired TLS certificate
pin before sending the bearer token. Keep the token and pin private.

### Stage a source folder in the job queue

Use this when the guest cannot mount the share or when you want normal
MacDroid job logs and result collection. The runner archives the project on
the Mac, filters common caches and credential files, and sends it through ADB
or HTTPS. It does not modify the source folder.

```json
{
  "version": 1,
  "name": "ios-queue-build",
  "source": {
    "mode": "upload",
    "root": "/Users/me/Projects/MyApp",
    "project": "/Users/me/Projects/MyApp/MyApp.xcworkspace"
  },
  "scheme": "MyApp",
  "sdk": "iphoneos",
  "configuration": "Release",
  "action": "build",
  "deployment": "17.0",
  "artifactDirectory": "./macdroid-artifacts"
}
```

```sh
tools/cli/macdroid-workflow validate ./macdroid-upload.json
tools/cli/macdroid-workflow -s DEVICE_SERIAL run ./macdroid-upload.json
```

It submits the project, runs the build or archive, saves the job log even on
failure, and downloads the successful job tarball into `artifactDirectory`.
Scheme discovery and package resolution remain available as separate CLI
commands. Xcode resolves dependencies during the build. For HTTPS, add `--server "$MACDROID_SERVER"`; the token
and pin come from the environment variables above. `archive` is supported;
the uploaded project's `ExportOptions.plist` can be used separately with the
documented `macdroid export JOB` command. To export automatically, set
`"action": "archive", "export": true`. Upload mode requires an
`ExportOptions.plist` at the source root. The build log is saved before
export, and the downloaded result includes the exported files if export
succeeds. Signing identities and profiles must be available in the guest.

For mounted SMB workflows, automatic export also requires `"allowSigning":
true` and an `"exportOptions"` guest path inside the share. The options
plist must explicitly set `destination` to `export`. The archive and
exported files are written to the run's result directory.

## Workflow runner behavior

The Mac-side `macdroid-workflow` command is the workflow dispatcher. The
Android app remains the build host and its existing job queue is used by
`upload` mode. `mounted-smb` dispatches `xcodebuild` through the Local MCP
`run_command` tool. Workflows are submitted when the CLI is run; the current
app does not poll a Git repository, react to GitHub events, or run scheduled
jobs by itself. A future always-on GitHub Actions-compatible worker would need
separate trigger, credential, concurrency, and job-history support.

The SMB path currently runs one build/archive command per workflow with a
30-minute command limit. It saves the command output in `artifactDirectory`.
When that field is set, a successful run also retrieves the result directory
as a SHA-256-verified tarball. Otherwise the result remains on the share.
Scheme
discovery and arbitrary pre/post steps are available through the CLI/MCP
command path but are not part of this JSON schema. The upload path uses the
MacDroid queue, where jobs are serialized by the guest build engine.
The 30-minute limit requires the updated MCP sidecar built from this source.
Older installed APKs enforce a 5-minute limit. The current source also extends
the Android HTTPS relay timeout. A source build and device installation are
needed to deploy those changes to a phone.

## Limits and status

SMB mounting and direct shared-source builds have not yet been verified on the
Poco. Xcode's project discovery and full build currently abort in the guest
with an FSEvents-related failure, including on the staged fixture. The
workflow runner organizes dispatch and files; it does not repair that guest
runtime issue or claim a successful build. See the [current Poco evidence](../testing/evidence/poco-real-xcode-build-2026-12-26.md).

In the latest read-only Poco check, `xcodebuild -version` returned Xcode
27.3 (27C47), MCP was ready, and the guest mount list contained its APFS
volumes but no SMB share. No share password or source path was inspected.

## Retrieve an existing guest result

The retrieval command works for results on a mounted share or in the guest
workspace, including diagnostics from failed builds.

```sh
tools/cli/macdroid-fetch -s DEVICE_SERIAL /Users/darwin/MacDroid/JOB/results/RUN --output ./result.tar.gz
tools/cli/macdroid-fetch --server "$MACDROID_SERVER" /Volumes/Share/Results/RUN --output ./shared-result.tar.gz
```

The output must not already exist. The client creates a temporary guest
archive, reads it in chunks through MCP, verifies its SHA-256, and removes
the temporary archive. Large results can be slow over this route. On failure
the partial local output is removed. If cleanup cannot reach the guest, the
client prints the temporary path for later cleanup.

For ADB, MCP, HTTPS, terminal, and job command details, see the
[command reference](command-reference.md).
