---
name: macdroid-arm64-runner
description: "Use when deciding where ARM64 code or Xcode work can execute, selecting Android/macOS/iOS runner targets, or explaining process redirection limits."
---

<!-- Copyright (c) 2026 Tarek Wasfy -->
<!-- SPDX-License-Identifier: GPL-3.0-or-later -->

# ARM64 runner targets

MacDroid exposes explicit runners. It does not transparently intercept every
process launched on the controlling Mac and forward it to Android. Select a
target in the command/workflow and verify that the target is provisioned.
Canonical reference: [ARM64 runners](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/arm64-runners.md).

| Target | Runtime | Appropriate work | Do not imply |
| --- | --- | --- | --- |
| `android` | Android Linux kernel and Android userspace on phone | Android shell tools and compatible ARM64 Android/Linux ELF through the documented runner | macOS Mach-O execution or full GNU/Linux distribution |
| `macos` | iDroid macOS guest on Android | `xcodebuild`, macOS ARM64 apps, and Apple build tools installed in that guest | Native execution on the controlling Mac or automatic simulator availability |
| `ios` | Separate iDroid iOS guest when provisioned | Only operations advertised by the live iOS control tools | Apple's `simctl`/`devicectl`, physical iPhone access, or full root access without checking |
| `linux` | No independent guest by default | Only if a live status/tool inventory confirms a separately provisioned Linux guest | That Android's Linux kernel means a general Linux distro is installed |

Use `runner-exec --target android|macos|ios` and inspect current syntax in the
command reference. Android ELF execution stages an executable in a temporary
location such as `/data/local/tmp`, invokes it, then cleans up. It is not a
Mac-side `execve` proxy. ARM64 alone does not make binaries interchangeable:
Mach-O, Android ELF, Linux ELF, OS APIs, dynamic loaders, and entitlements are
different.

## Product and display boundaries

- To build iOS apps, route Xcode actions to the macOS guest. The iOS guest is a
  separate runtime/control target, not a substitute for Xcode's compiler.
- A remote desktop or VNC-like view is a display/control stream. It does not
  return the guest's rendered pixels as a native host window without capture,
  transport, and host-side rendering. Do not describe it as transparent native
  window redirection.
- A host Mac's global process launcher cannot send arbitrary clicked ARM64 apps
  to the phone without an explicit proxy/launcher, compatible ABI and OS APIs,
  and result/display integration. Do not claim this is already implemented.
- Build cache sharing across multiple phones is not implied. A shared writable
  DerivedData cache can corrupt or invalidate concurrent builds; use explicit
  artifact/cache design and concurrency control.

Check live target status, binary format/architecture, tool availability, and
exit code. Report exactly where execution occurred. See [remote display architecture](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/architecture/arm64-remote-display.md)
for the rendering route and its limits.

## Detailed operation references

For an app-specific launch, use the guest or local bundle launcher.
Check window discovery with `macdroid-remote windows`, then confirm actual
frame delivery independently. Use the iOS panel, Mirrorcord or scrcpy for
the corresponding display workflow. The tested guest returned a Screen
Recording approval requirement when capturing a macOS window.

- [Launcher and capture commands](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/companion-tools.md)
- [iOS control reference](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/ios-remote-control.md)
- [Runner options](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md)
