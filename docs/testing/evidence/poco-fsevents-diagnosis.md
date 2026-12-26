# Poco Xcode build diagnosis

## Observed

The installed Xcode 27.3 (27C47) reports its version and SDKs on the Poco
macOS guest. A real iOS build of the bundled MacDroidSmoke project aborted
before compilation. Scheme discovery printed JSON but also logged
`DVTFilePathFSEvents: Failed to start fs event stream` and an ikernel
assertion with error 141. The loader sometimes returned zero after the abort.
No successful Xcode build was produced.

A direct invocation of the installed Swift compiler produced an ARM64 iOS
Mach-O object from a minimal Swift source. This verifies compiler startup
only. A CoreServices probe created an FSEvent stream but
`FSEventStreamStart` returned false. Starting fseventsd in a separate scratch
invocation did not establish a working service. These tests run in MacDroid's
isolated scratch loader, which does not establish that the same failure
occurs in the interactive guest's launchd session.

## Next checks

1. Compare the FSEvents probe in the booted guest and the scratch worker.
2. Test the checksum-pinned experimental iDroid kernel with filesystem event
   support. Its boot and Xcode behavior on this device remain unverified.
3. If necessary, provide a worker launched by the guest's own launchd rather
   than a separate scratch bootstrap. Preserve the current guest and its
   data when planning any restart.
4. Repeat scheme discovery, then the real iOS and macOS smoke builds. Verify
   artifacts before testing archives or signing.

## Probe

Compile `tools/guest-probes/fsevents.c` inside macOS using
`clang tools/guest-probes/fsevents.c -framework CoreServices -framework CoreFoundation -o /tmp/macdroid-fsevents`
and run `/tmp/macdroid-fsevents`. It creates and removes a temporary directory
and returns nonzero if stream startup or event delivery fails.

The Android worker now detects loader aborts even when its exit code is zero
and requires an Xcode success marker before publishing build results.
