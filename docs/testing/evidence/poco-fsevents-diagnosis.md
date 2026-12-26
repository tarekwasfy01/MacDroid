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

## Follow-up compiler and component checks

The same uploaded smoke sources compiled with the installed Apple clang and
Swift compiler for arm64 iOS. The SwiftUI executable linked successfully
(Mach-O arm64). This direct compiler test does not run the Xcode build system
or produce a signed app.

The Metal compiler reported a missing Metal Toolchain. An Xcode component
query returned no downloaded Metal Toolchain assets. An official
`xcodebuild -downloadComponent metaltoolchain -exportPath <temporary-directory>`
attempt failed with exit 70 while fetching the catalog for build 27C47.
The temporary export directory was removed. The guest had approximately
4.4 GiB free at the time. The cause of the catalog failure is unconfirmed.

For comparison, a genuine smoke build with Xcode 27.2 on the Intel host
aborted with an unresolved Objective-C import in SymbolicationDT. This is a
separate host compatibility issue and does not validate the Poco build.

## Experimental kernel trial and recovery

A private diagnostic update with the pinned beta kernel was installed in
place on the Poco. Scheme discovery and the real iOS build still aborted
with the filesystem event error (exit 134). Starting the full guest caused
repeated automatic restarts. The guest was stopped, the original 0.11.0
kernel restored with an in-place update, and the guest reported running
after recovery. App data was retained. The restart cause is unknown.

The source now includes a rapid-restart guard and a test for its time
window. The guard was compiled and unit tested locally; it has not been
verified on the device. No AAB or public release was produced.

## Repeatable component smoke test

Run `tools/cli/macdroid-toolchain-smoke --serial <adb-serial>` with the local
MCP service started. A paired HTTPS origin can be supplied with `--server`
using the existing token and certificate-pin environment variables. The test
uses temporary guest files and reports each component separately.

On the recovered Poco runtime, Objective-C and SwiftUI compilation/linking,
asset catalog compilation and FSEvents probe compilation succeeded. The
Metal compiler reported its missing toolchain and the FSEvents stream failed
to start. The command returned nonzero. These are direct toolchain probes,
not an Xcode project build. The full Xcode build remains blocked.

## Device and worker boundary

`tools/cli/macdroid-fsevents-check -s DEVICE_SERIAL` runs the expanded
probe in the isolated worker. On the Poco, opening `/dev/fsevents` and
cloning a watcher succeeded, and the current event ID was zero. CoreServices
created streams but could not start them, with or without file events, on both
`/tmp` and the workspace. The service query returned error 141.

The pinned iDroid 0.11.0 source implements the device with a synthetic
descriptor and an idle pipe, and reports zero for its current event ID.
Upstream commit `3b16fdf` adds event delivery. The earlier beta kernel trial
still failed and caused a full-guest restart loop. The original kernel remains
the default. These observations identify limitations in the compatibility layer
and worker service visibility. They do not prove which one causes the Xcode
assertion. The guest's `com.apple.fseventsd` plist exists, but the scratch
worker cannot query its launchd domain.

A temporary process-local experiment suppressing the stream-start failure
still produced an Xcode abort. It supplied no events and was discarded.
A fix needs a working service context and event delivery, followed by real
iOS and macOS builds.

The versioned guest helper can be installed without an APK:

```sh
tools/cli/macdroid-deploy-diagnostics -s DEVICE_SERIAL
tools/cli/macdroid -s DEVICE_SERIAL exec '/Users/darwin/MacDroid/Diagnostics/fsevents-HASH/check.sh'
```

The first command prints the exact path. It installs only diagnostic source
and a runner under the guest workspace. It does not update the Android app,
replace the kernel or change startup services. The Poco helper was run and
reported the same stream-start failure.
