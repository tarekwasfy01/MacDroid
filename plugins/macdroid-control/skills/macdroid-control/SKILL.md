---
name: macdroid-control
description: "Use when the user asks ChatGPT to operate MacDroid across Android, macOS, or iOS guests; choose ADB, MCP, CLI, HTTPS, or a build workflow; or inspect worker and build results."
---

<!-- Copyright (c) 2026 Tarek Wasfy -->
<!-- SPDX-License-Identifier: GPL-3.0-or-later -->

# MacDroid Control

This is the entry skill for MacDroid operations. It describes how to pick a
working communication path, dispatch ARM64 work, use build workflows, and
report what the result proves. It does not create connectivity or imply that a
feature exists in the installed APK merely because it appears in the source.

## First identify the available connection

Do not invent an MCP tool, device serial, server URL, pairing token, certificate
pin, repository path, or Xcode installation state. Check the current ChatGPT
tools and local workspace first.

1. If a MacDroid MCP server is connected, send `initialize` and `tools/list`.
   Use the live tool names and schemas. MCP tools can be unavailable while a
   phone is disconnected or its service is stopped.
2. If a local shell and the MacDroid repository are available, use its
   `tools/cli/macdroid` and `tools/cli/macdroid-mcp`. Read the repository's
   current [command reference](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md)
   when syntax is unclear.
3. If ADB is available, run `tools/cli/macdroid devices`. Use `-s SERIAL`
   whenever more than one device appears. USB ADB and paired wireless ADB use
   the same CLI. Wireless ADB uses a temporary pairing code and a separate
   debug port; never save the pairing code in project files or chat.
4. If direct ADB is unavailable and the user configured MacDroid Network
   access, use the paired HTTPS route with `--server "$MACDROID_SERVER"`.
   The token and certificate pin must come from the trusted client environment.
   Never print them. The phone must be reachable over the LAN or the owner's
   VPN.
5. If no path is available, state which connection is missing and give the
   matching setup action. Do not claim to control the device.

Use the [communications skill](../macdroid-communications/SKILL.md) for exact
ADB, local MCP, HTTPS, VPN, and terminal setup. Use the other focused skills
for target dispatch, build workflows, and worker lifecycle.

## Know which machine and privilege a command reaches

MacDroid has distinct execution contexts:

- **Android host:** ADB `shell`, normally Android's `shell` user. It can inspect
  Android, launch or install apps, capture a screen, and run compatible Android
  ARM64 ELF files. `--as-root` uses `su` only if the device already provides it.
- **macOS guest:** the iDroid-hosted macOS environment on the Android device.
  The Xcode build worker runs Xcode tools in that guest. Guest MCP has the
  permissions of its configured guest process.
- **iOS guest:** the separate iDroid iOS environment. MacDroid exposes its own
  guest-root command and panel controls; this is not Apple's `devicectl`,
  `simctl`, or a physical iPhone connection.
- **Linux:** Android uses a Linux kernel with Android userspace. A separate
  Linux distribution or proot guest is not provisioned unless a later live
  status check confirms one.

The host Mac does not transparently redirect arbitrary ARM64 process launches
to the phone. Choose an explicit runner target or an Xcode workflow. See
[ARM64 runner targets](../macdroid-arm64-runner/SKILL.md).

## Pick the least complex build route

- Use the **build API queue** for a project on the Mac. It transfers a filtered
  source archive to a job workspace, then returns logs and artifacts. This is
  the normal route for upload, scheme discovery, resolve, build, archive, and
  export.
- Use **mounted SMB** when the macOS guest has a working share to the project
  Mac and avoiding source transfer is useful. Keep `DerivedData` on guest local
  storage and write `.xcresult`/`.xcarchive` to a results folder on the share.
- Use **GitHub workflow mode** only for the workflow type that is actually
  present. Android `watchGitHub` is branch polling; it is not GitHub Actions
  registration or arbitrary workflow YAML execution.
- Use the **native SSH or GitHub-hosted Xcode worker** only when the user asks
  for that alternate backend or the Android guest is not suitable. Clearly
  identify where the job ran.

For detailed examples, use the
[build workflow skill](../macdroid-build-workflows/SKILL.md). Its GitHub links
point to the canonical repository documentation:

- [CLI/MCP/ADB commands](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md)
- [SMB and upload workflows](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/workflows.md)
- [Android saved workflows](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/android-workflows.md)
- [Network access](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/architecture/network-access.md)
- [Guest build worker handoff](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/guest-build-worker.md)

## Preserve active work and verify results

- Inspect guest, server, worker, job, and disk state before starting another
  guest or build. Reuse an active job ID; do not submit duplicates.
- Use `jobs` and `log JOB` to monitor. If it fails, quote the relevant error
  and fix only a cause the log supports.
- Retrieve requested products with `download JOB`. Check the expected files
  and container integrity where practical; a successful download exit alone
  does not prove a complete archive.
- Say a real Xcode build succeeded only when a live Xcode log contains
  `** BUILD SUCCEEDED **` or the current MCP job response confirms success.
  Label `--demo` output as simulation.
- Separate a generic build, archive, signed export, IPA, App Store Connect
  upload, and App Review. Do not call a build store-ready without evidence for
  the actual SDK, signing/export settings, upload, and review state.
- Mention storage requirements before large installs, XIP expansion, or
  archives. Never delete projects, clean broad guest directories, cancel all
  jobs, or change guest security settings unless the user asked.

## Keep device and signing access private

Treat ADB, MCP shell, Android install/uninstall, guest root, and worker tools as
powerful device access. Keep commands scoped to the user's task. Never disclose
Apple passwords, two-factor codes, private signing keys, MacDroid bearer
tokens, TLS pins, or wireless ADB pairing codes. Do not put credentials in
workflow JSON or Git. Use a private LAN or owner-managed VPN; do not expose
MacDroid HTTPS or wireless ADB ports to the public internet.

## Detailed operation references

Choose the exact device and guest with read-only status calls. A running
guest can still be booting its desktop. For build work record the job ID and
report Xcode version, exit status, success marker and downloaded artifacts.
Use the command catalog to disambiguate all flags and endpoints.

- [Complete CLI reference](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md)
- [End-to-end operator workflows](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/operator-workflows.md)
- [Companion commands](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/companion-tools.md)

## Local toolkit and searchable knowledge

When the separately configured local MCP connection is available, prefer its structured
tools for connection checks, builds, status, downloads, screenshots,
diagnostics and documentation search. Read the
[tool guide](references/tools.md) for precise ordering and failure handling.
If the host cannot launch local stdio processes, use a separately connected
MCP or an authorized local shell. Do not claim that installing the skill
grants access to a device.

The standalone package includes the Mac-side CLI and helper sources.
Optional platform tools are unpacked by the launcher into a user cache.
Check the [compatibility record](../../knowledge/compatibility.json) and live
device state. Read the [build](../../knowledge/recipes/builds.md) and
[screen](../../knowledge/recipes/screens.md) recipes for examples.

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
