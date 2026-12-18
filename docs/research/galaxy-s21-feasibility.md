# Galaxy S21 feasibility and remote-server path

## Project direction

MacDroid - XcodeServer is built around a practical idea: use a capable Android device as a dedicated remote build host, then control it from a Mac through a familiar command line and ADB. The Galaxy S21 is the first target because it is already available for direct integration and supports authenticated wireless debugging as well as USB ADB.

The software architecture is in place to move that idea forward: an Android app and authorized provider, a Mac-side CLI, project transfer, a build job queue, logs, cancellation, artifact retrieval, and an end-to-end simulation. The next step is pairing these pieces with a stable guest backend on the phone and verifying real Xcode 27 jobs.

## Captured S21 baseline

The device capture on 18 December 2026 identified a Galaxy S21 SM-G991B (o1s), Exynos 2100, Android 15, Linux 5.4.242, and an aarch64 userspace. At the capture, approximately 2.47 GiB of RAM was available and the data partition showed about 33 GB free. These measurements vary with the running apps and device state.

Wireless pairing and authenticated ADB shell access were confirmed. That gives MacDroid a working control-plane path from the Mac to the S21 for its remote server workflow.

The stock Android shell did not expose `/dev/kvm`, `/dev/gunyah`, `/dev/gzvm`, or `/apex/com.android.virt/bin` during the capture. This narrows the initial backend investigation on the current system image and makes a guest-ready kernel/backend the key enablement milestone. It does not rule out a prepared device image, a different backend, or future compatible kernel work.

## Backend candidates

| Route | Opportunity | S21 work to validate |
| --- | --- | --- |
| Android virtualization backend | DroidVM and related projects provide concrete designs for guest execution on Android | Confirm the Exynos 2100 backend, kernel interfaces, device permissions, memory, and boot support |
| Native or ported XNU environment | Device ports offer an alternative route to a Darwin environment | Confirm board support and all process, filesystem, networking, and service requirements |
| Darwin compatibility layer | Compatibility tooling can provide useful execution and API coverage | Exercise Mach-O loading, dyld, process startup, XPC, and Xcode build services with target tools |
| QEMU or other emulation | Flexible fallback when a direct backend is unavailable | Measure boot viability, usable memory, build throughput, and SDK behavior on the S21 |
| Cross-compilation tools | Swift, LLVM, xtool, and Theos can support specific build tasks | Keep this as a complementary option; verify which Apple build and packaging operations it can cover |

The upstream comparison and pinned review revisions are documented in [the project landscape](upstream-landscape.md).

## Evidence captured so far

The Mac-side environment completed nine tool startup checks under macOS 26.7.4 and Xcode 26.5. A separately present Xcode 27.2 copy had an ad hoc signed `xcodebuild`; its provenance as an unmodified Apple tool was not established. The S21 shell check confirmed basic system queries and returned command-not-found for the other seven tested paths. A Mach-O execution attempt for original Xcode 27 inside a macOS guest has not yet been performed.

Earlier guest experiments are useful stepping stones: selected Darwin/ARM64 runtime and compiler scenarios have been explored, and the repository now includes a repeatable remote-job simulation. The clean next proof is to record guest identity and run the actual Xcode 27 tools in that guest, then execute real Swift and Objective-C builds.

## Milestones toward a working remote Xcode server

1. **Guest foundation:** establish a stable bootable macOS guest and persistent storage profile for the S21.
2. **Toolchain discovery:** verify the guest reports Xcode 27 and enumerates its Apple SDKs through `xcodebuild`.
3. **Build coverage:** run real Swift, Objective-C, asset-catalog, and Metal checks, followed by a scheme build.
4. **Remote service:** route the tested commands through the existing ADB provider and job queue; stream logs to the Mac.
5. **Artifacts:** create and retrieve real archives, verify checksums, and validate configured signing/export workflows.
6. **Server refinement:** measure repeatability and resource use, then streamline the guest for unattended remote jobs.

The project's remote Xcode-server direction remains achievable as a phased engineering target. Each completed milestone directly increases the amount of the Apple build workflow the Android device can host.

## Platform and distribution considerations

Apple's [Xcode and SDKs agreement](https://www.apple.com/legal/sla/docs/xcode.pdf) defines the terms for Apple software and SDK use. Review those terms for the intended host and distribution model as the design advances. Technical compatibility and distribution eligibility are separate questions.
