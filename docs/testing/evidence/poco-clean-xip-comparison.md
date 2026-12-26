# Poco clean XIP comparison

A separate extraction of the existing Xcode 27.3 XIP was streamed to an APFS
sparse image on the external HDD. The installed Poco Xcode and both original
XIPs were preserved. The two XIPs had identical SHA-256 hashes.

Apple's native xip tool unpacked into its internal container despite the
external working directory. That attempt was stopped before the internal disk
filled, and only its temporary extraction directory was removed. The separate
APFS extraction used the project's CPIO/PBZX logic with native filesystem links.

## Verification

- The staged xcodebuild passed strict signature verification on the Mac.
- The staged DVTFoundation framework and its nested XPC services passed strict
  verification on the Mac.
- The staged app's code signature passed with resource verification omitted.
- The installed and freshly extracted copies matched SHA-256 for xcodebuild,
  DVTFoundation, swift-frontend, the iPhoneOS platform Info.plist, and all
  four DVTFoundation XPC service executables and Info.plists.
- Full deep resource verification was stopped while traversing SDK resources
  because external disk headroom fell below 600 MiB. Full verification remains
  incomplete.

This comparison makes corruption of the checked installed components less
likely. It does not establish that every installed file matches or that the
Poco's XPC and trust services work. The Intel host cannot execute the staged
ARM64 xcodebuild. No Poco installation was replaced. The Poco has insufficient
free space for a second complete bundle.

## Runtime boundary

The iDroid 0.11.0 kernel initializes a new shared IPC arena with
`memfd_create` on each independent loader invocation. MacDroid currently
starts build and MCP commands in separate `--scratch` invocations. These
workers do not inherit the running guest's launchd IPC arena. Sharing the
filesystem or setting HOME does not join that arena.

The next runtime design to evaluate is an explicitly user-started worker
within the booted guest, with an authenticated, bounded job interface. It
must demonstrate access to the guest bootstrap services and complete a real
Xcode build before replacing the scratch worker. This is a design direction,
not an implemented or verified fix. Avoid replacing the working kernel or
altering guest startup services as an unverified repair.
