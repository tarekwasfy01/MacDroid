# Poco runtime options

The installed Xcode 27.3 executable and selected frameworks match a fresh
extraction. The current build and MCP commands start independent iDroid
scratch workers. The kernel initializes a new IPC arena using memfd_create
for each invocation. A shared filesystem does not share Mach ports.

## Recommended path

Run the build worker inside the booted macOS guest, using its existing
bootstrap context. The source in tools/guest-worker implements an
authenticated loopback Xcode endpoint. The Android integration is staged
in source. It still needs compilation and a live guest test. Start it
explicitly from the booted guest's Terminal. The existing scratch terminal
cannot establish that context. The worker checks launchctl before accepting
builds. Verify a real Xcode project build and returned artifacts before
considering this path complete.

## Kernel development

A kernel solution would need a way to join the running instance safely or
forward commands to it. Sharing the current arena would require a design
for handle lifetime, process and port namespaces, synchronization, access
control, and guest shutdown. Mapping the same file alone cannot provide this.

The newer upstream kernel previously caused repeated full guest restarts.
Its FSEvents tests passed independently, but the Xcode build still aborted
in scratch mode. Keep the working kernel as the recovery baseline. Develop
and debug changes in an isolated candidate before attempting a boot.

## Native Mac worker

The existing SSH worker can build on a Mac with a compatible Xcode
installation. This provides a separate build backend while Poco work continues.
It requires a reachable Mac and does not establish a local Poco build.
