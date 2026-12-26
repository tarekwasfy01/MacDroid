# Guest Xcode worker

The worker runs xcodebuild inside the booted macOS session.
MacDroid stages the ARM64 executable, desktop launcher and login agent when
XcodeServer starts or Xcode setup completes. If the worker is unavailable,
MacDroid opens the running guest desktop and launches Terminal through its
keyboard connection. Terminal starts the worker in the guest's launchd session.
The desktop must be logged in and unlocked for this fallback. The login agent
can start the worker on subsequent guest logins.

The Android loader starts a separate Mach IPC arena for each invocation.
Starting a worker from the scratch terminal cannot provide access to the
running guest's bootstrap domain. MacDroid verifies `launchctl print system`
in the worker before accepting builds. This uses the existing kernel and
desktop session without changing kernel security settings.

The [Metal setup guide](metal-toolchain.md) describes the version-specific
Poco fallback. The [real Metal build evidence](../testing/evidence/poco-metal-xcode-27-3.md)
covers a direct Terminal build. The new Android worker integration still
requires a packaged device test.

The worker checks the system launchd domain before accepting jobs. It listens
on an automatically assigned loopback port and creates private token and endpoint files. MacDroid uses
that file to authenticate requests and streams output back to the build log.
Stop the worker with Ctrl-C. If it terminates abruptly, check that no worker
is running before removing its stale token file.

When no token file exists, builds continue to use the existing scratch worker.
A token with an unavailable worker produces an error. The worker permits one
Xcode invocation at a time and limits it to 30 minutes. Xcode build scripts
can execute code from the submitted project. Use trusted projects.

Android compilation and repository simulation tests passed. The worker has
not been started in the booted Poco guest and no real Xcode build has passed
through it. The Android changes have not been packaged or installed.

## Poco staging check

The ARM64 worker was transferred to the Poco and its SHA-256 verified.
An authenticated status request succeeded in a temporary scratch process.
It reported `bootstrap_available=false`, as expected for that process.
The process was stopped after the check. The staged executable is at
`/private/var/tmp/macdroid/guest-worker/worker-staged`. It has not been
started in the booted guest session. A real Xcode build remains unverified.

## Booted guest test

The user started the desktop launcher on the Poco. The worker reported
`bootstrap_available=true`. Xcode 27.3 successfully listed the
MacDroidSmoke scheme. Real iOS and macOS builds reached CompileMetalFile and
failed with exit 65 because the matching Metal Toolchain was missing.

A follow-up build of a temporary project copy without Metal was attempted.
The first MCP request exceeded its timeout and the worker subsequently
returned HTTP 409 while still busy. No successful build is claimed.

## Desktop setup

XcodeServer setup stages the worker and creates
`Start-MacDroid-Worker.command` on the guest desktop if it is absent.
Opening the launcher checks the bootstrap domain and attempts to download
the matching Metal Toolchain when the Metal compiler is unavailable.
It then starts the worker. A failed component download is shown in Terminal.
The launcher remains a manual desktop item. It does not register a login item.

## Metal catalog attempt

A direct Xcode component download in the Poco scratch environment failed
fetching the catalog for build 27C47. The booted worker remained busy during
the retry. The desktop launcher runs the component installer before starting
the worker, so reopening it can attempt the download in the desktop session.
The worker now bounds waits on inherited output pipes after xcodebuild exits.
The updated worker needs a new application build and a fresh worker start.

## Metal component recovery

The desktop launcher first checks for a locally supplied matching
`metalToolchain.dmg` in `/Users/darwin/MacDroid/guest-worker/`. It imports the
component with Xcode's `-importComponent` command. Otherwise it attempts
`-downloadComponent metalToolchain`. The worker still starts if either operation
fails, allowing non-Metal builds. Metal builds require a successful compiler
probe. The component must match the selected Xcode build.

On a Mac with a working installation of the same Xcode, use Apple's documented
`xcodebuild -downloadComponent metalToolchain -exportPath <directory>` and copy
the exported component to the guest path above. Apple documents component
export and import at
https://developer.apple.com/documentation/xcode/downloading-and-installing-additional-xcode-components

On the Poco, Xcode 27.3 (27C47) reported a catalog fetch failure. A matching
component has not yet been imported or verified. The host's Xcode 26.5 export
attempt failed while loading a required simulator plugin.


## Dynamic port and booted-session checks

On the Poco, fixed ports 8767 and 18767 remained unavailable after the
worker exited. The worker now asks the OS for a free loopback port and writes
it to a private endpoint file. The Android client reads this file before
authenticating. The live worker returned protocol 1 and
`bootstrap_available=true`; Xcode 27.3 version, scheme discovery and build
settings queries succeeded.

The booted-session diagnostic found fseventsd running and the system
launchd domain available. Earlier build requests timed out without output.
A direct Terminal build then reached ** BUILD SUCCEEDED ** for the macOS
smoke project with Metal excluded. The updated session-isolated worker
also returned exit 0 and ** BUILD SUCCEEDED ** for the arm64 macOS build.
The unsigned app was retrieved and its ZIP integrity verified.

The iOS build has not yet been verified. A cold attempt timed out, and a
subsequent request found the worker busy. An unsigned iOS app executable
and Assets.car appeared in the derived directory, but no success marker
was received. The worker now isolates each
build in its own session, terminates its process group on cancellation,
and sends heartbeat messages while Xcode is quiet. These latest changes
passed local tests and compilation. They still need a clean live iOS test.

Metal installation continues to fail while fetching the Apple catalog.
The successful macOS test excluded Metal and disabled code signing.
No full Metal build, archive, or IPA has been verified. No APK or AAB was
packaged.


The Android source also assigns guest workspace ownership before invoking the
worker and assigns each new result directory to the guest user. This change
has been compiled, and its behavior in the packaged Android app still needs
a device test.
