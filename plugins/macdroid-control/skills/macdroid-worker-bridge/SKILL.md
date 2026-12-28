---
name: macdroid-worker-bridge
description: "Use when starting, diagnosing, or explaining the macOS guest Xcode worker, desktop-session bootstrap handoff, launch agent, token/port, or worker build request path."
---

<!-- Copyright (c) 2026 Tarek Wasfy -->
<!-- SPDX-License-Identifier: GPL-3.0-or-later -->

# Guest worker handoff

The worker is a Darwin ARM64 process inside the macOS guest. MacDroid stages
the worker executable, launcher, and login agent during XcodeServer setup.
The worker then accepts authenticated build requests from the Android-side
controller and invokes Xcode in the guest. See the [guest worker guide](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/guest-build-worker.md)
and [native worker guide](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/native-build-worker.md).

## Why the desktop session matters

Some guest tools require the booted macOS system/desktop launchd bootstrap
domain. A process started in a temporary scratch terminal can run in a
different Mach/bootstrap namespace and fail with “guest worker cannot access
the macOS bootstrap domain.” The documented fallback launches Terminal in the
already booted, logged-in guest desktop through the app's guest UI/control
path, then starts the worker there. The launcher can establish the correct
session context; a login agent may start it on later logins when installed.

This is a user-session handoff, not a kernel patch or proof that arbitrary
processes have root. Check the actual session and worker status. Do not solve
bootstrap failures by disabling SIP, changing kernel protections, or assuming
Android ADB root maps to macOS root.

## Request and return path

The controller stages source or gives the guest a mounted share, prepares a
workspace, and calls the worker's authenticated loopback endpoint. The worker
uses a dynamically assigned local port and private token/endpoint files; the
Android controller reads those files and invokes the worker. Build output and
status return through the MacDroid build job/API; artifacts return by the
configured ADB/HTTPS download path or remain in the configured SMB results
folder. It is not a public listener by default. Keep its credentials private.

The worker serializes jobs (one Xcode invocation at a time), applies a command
timeout, streams output/heartbeats, and reports exit status. Never launch a
second copy just because a client request timed out: check worker/job status
first; the original process may still be active. A worker `busy`/HTTP 409 means
inspect the active job and logs, not kill unrelated processes.

## Diagnose in this order

1. Verify the app/guest is running and identify the correct device and guest.
2. Check that the macOS desktop is booted and logged in; for session-sensitive
   startup, use the staged desktop launcher or documented UI handoff.
3. Read worker status and the current endpoint/token files without displaying
   token contents. Confirm protocol and bootstrap availability.
4. Check Xcode path/version and required components. A Metal failure is not
   automatically a worker-session failure; inspect the actual compiler error
   and matching component state.
5. Check job state and worker logs before retrying. Capture the precise
   sanitized error and distinguish timeout, process exit, HTTP transport,
   missing SDK/component, signing failure, and artifact download failure.
6. Confirm returned artifact exists and is intact. A staged executable or
   successful status probe is not evidence that a real build passed.

Always disclose the evidence boundary: source changes, worker binary staging,
running worker, successful scheme query, successful real build, Metal build,
archive, signing, and IPA export are separate milestones. Check the live
device and current docs instead of repeating historical status claims.

## Detailed operation references

Distinguish the desktop MCP from the worker serving the Xcode queue. A
reachable `run_command` tool can coexist with an unavailable build worker.
Inspect job state before retrying. The Poco's final build recovered after
restarting the existing Xcode worker LaunchAgent from an active desktop
session. Check that the worker is idle before restarting it, then confirm
the actual build and returned result.

- [Worker diagnosis walkthrough](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/operator-workflows.md#5-inspect-a-stalled-build-in-the-goulash-observatory)
- [Desktop MCP lifecycle](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/privileged-mcp.md)
- [Command and error reference](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md)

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
