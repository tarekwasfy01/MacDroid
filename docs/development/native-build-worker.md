# Native Mac build worker

The Android-hosted Poco worker has now completed real Xcode 27.3 builds of a
user-owned iOS project and a macOS project. See the [Poco build report](../testing/evidence/poco-real-projects-2026-12-26.md).
The native Mac and GitHub-hosted workers below remain useful alternate paths
for larger or repeatable builds; both return unsigned products unless a
separate signing workflow is configured.

## SSH worker

Configure an SSH alias for a Mac you administer. The command uses normal SSH
host-key verification and noninteractive authentication. It transfers a
temporary copy of the source tree, runs xcodebuild, retrieves the results and
removes its temporary workspace after retrieval.

```sh
tools/cli/macdroid-native-build --host build-mac \
  --root /path/to/project-root --project App.xcodeproj --scheme App \
  --sdk iphoneos --developer-dir /Applications/Xcode.app/Contents/Developer \
  --output ./build-results
```

The default requires Xcode 27. Use `--local` in place of `--host build-mac`
to test the current Mac. An explicit `--xcode-major` can select another
version for a baseline test. The output directory must not already exist.

The output includes build.log, manifest.json and results.tar.gz. Results are
unsigned. An archive can be requested with `--action archive`. Signing and
IPA export require a separately configured signing workflow. Source transfer
omits common build caches, Git metadata, symlinks and common credential file
extensions. Review the source directory before transfer.

## GitHub-hosted test

The manually triggered **Native Xcode 27 smoke** workflow checks the runner's
installed Xcode and Metal toolchain, then builds the iOS and macOS fixtures.
The workflow selects the official `xcode-27` ARM64 image and defaults to
Xcode 27.3. The [image inventory](https://github.com/actions/runner-images/blob/main/images/macos/xcode-27-arm64-Readme.md)
lists 27.3 (27C47), 27.2 and earlier versions. The [GA announcement](https://github.com/actions/runner-images/issues/15397)
documents the runner label. If the requested version is absent, the job fails
explicitly and lists available versions. No workflow runs automatically on
push. A suitable self-hosted Apple-silicon Mac can use the SSH worker.

Start the smoke test with `gh workflow run native-xcode-smoke.yml -f xcode_version=27.3`.
Only the checked-in public smoke fixture is built. No private project or signing
credentials are required. The job uploads unsigned results and logs.

## Verification

A local run on the Intel host with Xcode 26.5 reached the real Xcode build
system, but failed with exit 70 while loading an incompatible arm64e
CoreSimulator framework. The Xcode 27.2 installation on the same host also
failed with an unresolved Objective-C import in SymbolicationDT. The remote
SSH path and GitHub-hosted workflow have not been live-tested. This backend
does not repair local Poco xcodebuild.

## Build a project in its own GitHub repository

The reusable `native-xcode-build.yml` workflow accepts a project or workspace
path, shared scheme, SDK, action and exact Xcode version. A caller in another
repository can use the following job. It checks out the caller's repository
and uploads unsigned results to that run's artifacts.

```yaml
jobs:
  build:
    uses: tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/.github/workflows/native-xcode-build.yml@main
    with:
      project: App.xcodeproj
      scheme: App
      sdk: iphoneos
      action: build
      xcode_version: '27.3'
```

The same workflow can be started manually in the MacDroid repository for
projects already committed there. Do not copy private source into this public
repository. Run the reusable workflow from the private project repository
instead. Signing and IPA export are not configured.

The [verified native smoke run](../testing/evidence/github-xcode-27-3.md)
passed on Xcode 27.3 for both platforms. Real Poco project builds also passed;
the native workflow does not configure signing or upload. A separate [Poco macOS build](../testing/evidence/poco-macos-store-upload-2026-12-27.md) was signed on the Mac and uploaded successfully.
