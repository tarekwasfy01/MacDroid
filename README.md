# MacDroid - XcodeServer

**An Android-hosted remote Xcode build server, controlled from your Mac over ADB.** MacDroid combines an Android app, a device-local build service, and a Mac command-line client so an Android device can act as a compact remote build host for Apple-platform projects.

The repository already includes the ADB-facing CLI, project-transfer flow, build-job queue, log and artifact retrieval, Android service integration, and an isolated end-to-end simulation. The next milestone is bringing up the dedicated macOS guest on the Galaxy S21 and validating each real Xcode 27 toolchain capability. This is a staged engineering project with a clear path toward a practical remote Xcode server.

## How it fits together

```text
Mac workstation
  └── macdroid CLI ── ADB over USB or wireless debugging ──┐
                                                          ▼
Android app + authorized build provider + job queue
                                                          │
                                                          ▼
Dedicated macOS guest ── Xcode 27 / SDKs ── build outputs
                                                          │
Mac workstation ◀──────── logs, archives, artifacts ─────┘
```

The ADB transport avoids requiring a public network listener on the phone. The client can upload a project, inspect the guest and installed SDKs, resolve schemes, start build or archive jobs, follow logs, cancel jobs, and retrieve results. USB and paired wireless ADB are supported transport modes.

## Current capabilities

| Area | Current state |
| --- | --- |
| Android app identity and English interface | MacDroid branding, custom logo, and upstream update prompts removed |
| Remote control | ADB provider and Mac CLI with project upload, status, SDK and scheme inspection, build/archive requests, logs, cancellation, and downloads |
| Job handling | Isolated job workspace, queued workers, output collection, and failure handling |
| Workflow simulation | Full local fixture path exercises the client-to-job lifecycle without Apple tools |
| Android target | Galaxy S21 is the initial target; on-device service and UI validation is the next integration milestone |
| Real Xcode 27 execution | Planned target validation; the simulation does not claim a real Apple toolchain build |

This foundation is designed to grow into a usable remote Xcode build server. The first target is a Mac guest running on Android; later work can refine unattended operation, resource use, signing, exports, and artifact delivery.

## Quick start

Connect the Android device with USB debugging or paired wireless debugging. Install Android Platform Tools and put `adb` on your Mac's `PATH`.

```sh
./tools/cli/macdroid devices
./tools/cli/macdroid status
./tools/cli/macdroid probe
./tools/cli/macdroid sdks

JOB=$(./tools/cli/macdroid upload "/path/to/App.xcworkspace")
./tools/cli/macdroid schemes "$JOB"
./tools/cli/macdroid resolve "$JOB" --scheme App
./tools/cli/macdroid build "$JOB" --scheme App --sdk iphoneos --deployment 17.0
./tools/cli/macdroid log "$JOB"
./tools/cli/macdroid download "$JOB"
```

Use `-s SERIAL` to choose a device when more than one ADB target is connected. Use `archive` for the project-configured archive workflow, or `cancel JOB` from another terminal to stop a running job. Add `--demo` to an action to exercise it against fixture data; demo output is explicitly marked as simulation.

## Development and verification

Run the workflow simulation with JDK 17, Python 3.9 or later, and `tar`:

```sh
bash tests/test.sh
```

The test uses a local ADB/Binder fixture and Java job engine. It covers project upload, SDK and scheme discovery, build/archive requests, streamed logs, downloads, failed jobs, cancellation, queue progression, and separation from the real workspace. It does not launch Apple tools or produce a real Xcode build. The recorded fixture transcript is in [simulation evidence](docs/testing/evidence/simulation.log).

See [development setup](docs/development/build.md), [architecture](docs/architecture/overview.md), [research findings](docs/research/README.md), and the [project roadmap](ROADMAP.md).

## Upstream and licensing

MacDroid builds on the open-source Android guest project [tiann/iDroid v0.10](https://github.com/tiann/iDroid/tree/v0.10), licensed under GPL-3.0-or-later. The upstream archive is intentionally not stored in this repository; [upstream instructions and attribution](upstream/iDroid/README.md) identify the pinned source and explain how a developer can obtain it locally. The upstream GPL, dependency license bundle, AEA MIT license, and trademark notice are included in [the license index](licenses/README.md). MacDroid has its own app name, package identifier, CLI, service, and logo.

The Xcode guest and Apple SDKs are separate software governed by Apple's terms. Read the [release notes](docs/development/release.md) before creating distributable packages.

## Project structure

```text
app/src/main/java/dev/macdroid/s21/  Android app and build service
docs/                                Research, architecture, development, evidence
licenses/                            MacDroid and upstream license texts
tests/                               Workflow fixtures and tests
tools/android/                       Android preparation and packaging scripts
tools/cli/                           Mac-side ADB client
upstream/iDroid/                     Upstream references, retrieval, and notices
```

MacDroid-authored source files include a `Copyright (c) 2026 Tarek Wasfy` notice. Upstream files retain their original attribution and license notices.
