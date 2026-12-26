# Android Xcode workflows

Open **Xcode workflows & SMB** on the MacDroid home screen. Save a definition,
select it under **Saved workflows**, then use **Run saved workflow**. The
foreground service runs Xcode in the guest and records the latest output.
The screen also offers cancellation, run history, JSON import and sharing.
The guest must have Xcode 27 installed and the project must have a shared
scheme. Builds use generic iOS or macOS destinations.

## SMB

Enter the guest project path, the SMB mount path under `/Volumes`, and the
scheme. The optional SMB URL is used to mount the share with
`mount_smbfs -N` if it is not already mounted. macOS must already have the
credentials or the share must allow passwordless access. Connect through
Finder first when authentication is required. Never enter a password in the
URL. The runner checks that the mount is an SMB filesystem before building.
The result folder must be writable and may be local or on the share.
DerivedData stays on the guest disk. SMB network access must be provided by
the guest's network and a private LAN or VPN.

For a project already on the guest disk, leave both SMB fields empty.
Signing is off by default. Enable it only when the guest has the required
signing identity and provisioning profiles. An archive can be exported using
the optional guest path to `ExportOptions.plist`. Select **archive**, enable
signing, and supply the path to export into the result folder's `Exported`
directory. Apple signing and provisioning must be configured in the guest.

## GitHub

For a public repository, enter `owner/repository`, a branch, and a project
path inside `/Users/darwin/MacDroid/Repositories/WORKFLOW_ID/`. Leave SMB
fields empty. MacDroid clones or fetches the repository into that managed
directory and checks out the selected revision. The checkout is forced, so
keep edits in the original repository and use the managed directory for
builds only. The guest needs Git and network access to GitHub.

Enable **Build when the public branch changes** and save. Android's
JobScheduler checks approximately every 15 minutes when the system allows
it. The first successful check builds the current commit. A failed build
can be retried on a later check. The last successful revision is remembered.
Battery restrictions, network availability and Android job limits can delay
or stop a scheduled run. This is branch polling. GitHub Actions registration,
webhooks, private repository authentication, cron expressions and GitHub
Actions YAML execution are not implemented.

## Definition and commands

Android workflow JSON uses the following schema. It is separate from the
Mac-side dispatcher format in [workflows](workflows.md).
Editable templates are available in [examples/workflows](../../examples/workflows).

```json
{
  "version": 1,
  "id": "ios-release",
  "project": "/Volumes/ProjectShare/MyApp/MyApp.xcworkspace",
  "mount": "/Volumes/ProjectShare",
  "shareURL": "smb://builder@192.168.1.20/ProjectShare",
  "scheme": "MyApp",
  "sdk": "iphoneos",
  "configuration": "Release",
  "action": "build",
  "deployment": "17.0",
  "resultRoot": "/Users/darwin/MacDroid/WorkflowResults",
  "derivedData": "/Users/darwin/MacDroid/WorkflowDerivedData",
  "allowSigning": false,
  "exportOptions": "",
  "githubRepo": "",
  "branch": "main",
  "watchGitHub": false
}
```

For ADB, run `tools/cli/macdroid -s DEVICE workflow-save workflow.json`,
then `workflow-run ios-release`. Other actions are `workflow-list`,
`workflow-status`, `workflow-log ID`, `workflow-history ID`,
`workflow-cancel ID` and `workflow-delete ID`. The same commands accept
`--server URL` with the paired token and certificate pin in the environment.
The Mac-side `macdroid-mcp` bridge advertises corresponding
`macdroid_workflow_*` tools. Raw requests to the guest's `/mcp` endpoint
expose the workspace tools, while the bridge adds Android workflow controls.

Run history keeps the last 100 summaries per workflow and the latest log.
Deleting a definition retains its history and log. Results and DerivedData
remain in the guest until removed. Use trusted projects because Xcode build
phases can execute commands. Keep pairing tokens and signing material private.

## Device status

Android Java and resources compile from the current source. A device install
and real Xcode builds from SMB still require live validation. The Poco's
earlier Xcode project discovery failed with an FSEvents error; subsequent real
iOS and macOS builds succeeded. The current root MCP service changes still
need a live install and validation on the Poco.
