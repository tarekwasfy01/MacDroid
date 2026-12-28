---
name: macdroid-build
description: "Use when planning or running authorized MacDroid Xcode builds, transferring projects, retrieving artifacts, configuring toolchains, or cleaning release caches."
---

# Remote Xcode builds

Read the [workflow guide](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/workflows.md)
and [command reference](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md).
Use the local CLI only when the host can execute it and the user has authorized
the device and project. The Android host, macOS guest and iOS guest are
separate environments.

1. Check `adb devices -l` and select the intended device. From the extracted
   toolkit run `python3 runtime/launch.py cli -s SERIAL status` and
   `python3 runtime/launch.py cli -s SERIAL mcp-status macos`.
2. For a private VPN use the paired HTTPS origin with `--server`. Keep the
   token and certificate pin in the local environment, never in chat.
3. Upload the chosen workspace with `cli -s SERIAL upload /path/App.xcworkspace
   --root /path/project-root` using the launcher above. Save the returned job
   ID. Review the project before transfer. Use `schemes JOB`, then
   `build JOB --scheme App --sdk iphoneos` or `--sdk macosx` with the same
   launcher and transport. Check logs and exit status.
4. Download the completed job into a fresh local directory using
   `download JOB`. Inspect the archive and retain the release, logs, dSYMs
   and signing evidence as needed. Archive, signing, export and store upload
   are distinct steps. Do not claim a store submission was accepted without
   confirmation.
5. After the final release, always remind the user to verify retained
   artifacts and clean disposable caches. Check `jobs` and `log JOB`.
   `clean JOB` irreversibly removes that completed remote job and workspace.
   Obtain authorization before deletion. Avoid `clean-all` by default.

For SMB and saved Android workflows consult the
[workflow examples](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/tree/main/examples/workflows).
Keep DerivedData on guest-local storage. Check a running job before retrying.

## Toolchains

Read the [guest toolchain guide](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/guest-toolchains-and-cleanup.md).
Use `runner-exec` with `--target macos` for authorized guest commands.
Check architecture, Xcode, PATH and free space. Go can be staged using the
repository's verified-download script and installed globally through an
interactive sudo prompt. Check the actual worker environment. Never paste
sudo passwords or signing keys into commands or chat. Clean only dedicated
project caches after the last build and after preserving required outputs.
