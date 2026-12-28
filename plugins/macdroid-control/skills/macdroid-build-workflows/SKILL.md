---
name: macdroid-build-workflows
description: "Use when transferring source, starting Xcode builds or archives, selecting upload versus SMB or repository workflows, retrieving artifacts, signing, or checking build evidence."
---

<!-- Copyright (c) 2026 Tarek Wasfy -->
<!-- SPDX-License-Identifier: GPL-3.0-or-later -->

# MacDroid build workflows

First identify the actual destination (macOS guest, native Mac worker, or
GitHub-hosted Xcode) and the project type. Use the current repo docs and
examples, not remembered flags: [workflow guide](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/workflows.md),
[Android workflows](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/android-workflows.md),
[CLI reference](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md).

## Choose a source handoff

| Route | Pick it when | Source and return path |
| --- | --- | --- |
| Upload queue | A normal project folder is on the Mac and reproducible job history/results matter | CLI packages filtered source, submits via ADB or paired HTTPS; job logs and artifacts return to the Mac |
| Mounted SMB | Guest can mount a private share and direct guest reads are useful | Guest reads source over SMB; keep DerivedData on guest-local storage; write results to the share |
| Saved Android workflow | The user wants an on-device saved definition or repo polling | Read its documented trigger behavior and permissions first; `watchGitHub` is branch polling, not GitHub Actions/webhook execution |
| Native SSH worker | An existing Mac is the desired build host | Use the native worker docs; state clearly that the build ran on that Mac |
| GitHub-hosted Xcode | The job should run on GitHub's macOS image | This is an alternate hosted runner, not a build computed by the phone |

Do not silently substitute one route for another. If share access is not live,
fall back to the upload queue only when source transfer is available and the
user's requested destination remains the Android-hosted macOS guest.

## Upload queue lifecycle

1. Inspect project root, workspace/project file, schemes, SDK, configuration,
   action, output location, and storage. Avoid copying `DerivedData`, build
   output, `.git` objects, local secrets, and unrelated large files.
2. Validate the workflow JSON with the current CLI before dispatch. Discover
   scheme/build settings when unknown instead of guessing.
3. Check guest and worker status. Reuse an existing job ID; avoid duplicate
   submissions when a request timed out but the worker may still be busy.
4. Dispatch, poll job status, and inspect logs. Save failure logs too.
5. Download the result, inspect its directory and archive integrity, and
   report exact artifact paths. A successful transfer does not prove a good
   build; a completed build does not prove signing/export/upload.

## SMB workflow

Use a private share mounted in guest macOS, with a dedicated account and
separate writable results directory. Never put passwords in `shareURL` or the
workflow JSON. Keep Xcode's high-churn `DerivedData` local to the guest. The
share must remain mounted and reachable until Xcode finishes. Validate that
the mount is SMB and that the workflow's result path is on it. Do not expose
SMB port 445 publicly. Refer to the workflow guide for current JSON and
examples.

## Build claims, signing, and stores

- Confirm the live job result or log contains the actual success marker, such
  as `** BUILD SUCCEEDED **`. Label `--demo` or fixture results as simulation.
- Distinguish compile/build, `.xcarchive`, signed export, IPA, App Store Connect
  upload, and App Review. Never infer one from another.
- Signing requires intended identities and provisioning profiles inside the
  build host. Never copy a private signing key into a workflow or chat. For
  Apple signing work, consult the repository/operator's approved local signing
  procedure; use credentials only through local signing/API tools.
- Check the requested SDK and Xcode version in live output. Do not claim App
  Store compatibility based only on a successful compile or a future SDK
  deadline. Store acceptance is determined by the store and current policy.
- Report target, Xcode version, action, result, relevant failure, artifact
  location, and what remains unverified.

Build scripts execute project-controlled code in the guest. Build only trusted
source. Preserve source folders and active guest jobs. Before large XIP,
archive, or dependency work, inspect free space and avoid deleting user data.

## Detailed operation references

For a queued **Dumpling Dispatch** build, keep the same returned job ID
from upload through scheme enumeration, build, log and download. Choose
`iphoneos` for a generic iOS build or `macosx` for macOS. Save the archive in
a fresh local directory and inspect the app and result bundle before
reporting success. For **Pretzel Pier** SMB use guest mount paths and keep
DerivedData local. Android saved workflows and Mac-side workflow JSON
have separate schemas.

- [Build, download and SMB walkthroughs](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/operator-workflows.md)
- [Mac-side workflow schema](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/workflows.md)
- [Android workflow schema](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/android-workflows.md)

## Toolchains and release closeout

Read [guest toolchains and cleanup](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/guest-toolchains-and-cleanup.md)
for desktop MCP handoff, Go staging and global installation, PATH and CGO
configuration, and release cleanup. Check the actual guest environment.
Use interactive sudo only with the owner's approval.

After the final release build, always remind the user to verify retained
artifacts and logs, then clean the completed job and disposable per-project
caches. Check for active builds first. Do not remove source, signing material,
installed toolchains or the only release copy. Ask before deleting anything
whose retention is unclear.
