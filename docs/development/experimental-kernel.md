# Experimental FSEvents kernel

The pinned iDroid 0.11.0 kernel has a limited FSEvents descriptor
implementation. Upstream commit
[3b16fdf](https://github.com/tiann/iDroid/commit/3b16fdf461757a06dde5b42b8eaf9de90f466d6d)
adds event delivery to `fseventsd`. The Poco's Xcode project discovery
previously reported an FSEvents stream failure before aborting. The upstream
change is a candidate for investigation. Its effect on Xcode is unverified.

The optional native kernel comes from the
[iDroid beta release](https://github.com/tiann/iDroid/releases/tag/beta)
identified as `0.12.0-352-g23102567`. Its source is pinned to
[231025678613d2036131341c8e0edf9a8f3a19c0](https://github.com/tiann/iDroid/tree/231025678613d2036131341c8e0edf9a8f3a19c0).
The beta is marked untested by upstream. MacDroid verifies the full APK
SHA-256 and the extracted `libikernel.so` SHA-256 before replacing that
single native file in the packaging directory. The beta notices are copied
into the package. The default continues to use the 0.11.0 kernel.

To select the candidate for a future authorized package, download the
specified release APK and set `MACDROID_EXPERIMENTAL_KERNEL_APK` to its
absolute path in the build environment. The helper is shared by the test and
release packaging scripts. The source archive and APK stay outside Git.
Redistributors must provide the corresponding GPL source and applicable
notices for the selected kernel, including the upstream build instructions.

The new kernel has the same documented root, scratch and panel flags used by
MacDroid. Other kernel interfaces, GPU helpers and guest compatibility may
differ. A private Poco test with the candidate failed `xcodebuild -list` and
the iOS smoke build with the same FSEvents abort. The full guest also entered
a rapid restart loop. The test was stopped and the original 0.11.0 kernel
restored through an in-place app update. The original guest reported running
after recovery. The precise cause of the restart remains unknown.

Keep the original kernel as the default. MacDroid now limits repeated rapid
automatic guest restarts. A future candidate needs a separate boot and
filesystem investigation before another build test. No successful Xcode
build has been established.

## Backport assessment

The upstream `3b16fdf` patch changes 21 files, including BSD syscall,
filesystem, process and descriptor handling. Applying it directly to the
pinned 0.11.0 source fails in several kernel files. A clean backport needs
those changes reconciled with the older kernel and tested for event delivery,
descriptor lifetime and guest boot. Replacing only the new FSEvents header
or source file is insufficient.

The Poco worker's `launchctl` cannot query the system domain even though
the fseventsd executable and launch plist are present. The newer kernel's
event delivery alone therefore does not establish a working Xcode service
context. Use `tools/cli/macdroid-fsevents-check` to test the worker and
`tools/cli/macdroid-toolchain-smoke` for independent compiler checks.

## Build the upstream kernel locally

The native build script pins the full iDroid revision and requires a clean
checkout, Android NDK r29, CMake and Ninja. It builds an Android ARM64
executable without creating an APK or changing the installed guest.

```sh
export IDROID_SOURCE=/path/to/clean/iDroid
git -C "$IDROID_SOURCE" checkout 231025678613d2036131341c8e0edf9a8f3a19c0
export ANDROID_NDK=/path/to/android-ndk-r29
tools/android/build-idroid-kernel.sh
# Optional isolated native FSEvents tests on an authorized Android device
tools/android/build-idroid-kernel.sh --test-device DEVICE_SERIAL
```

The output defaults to `build/idroid-kernel`. It includes the executable,
revision, SHA-256 and upstream license notices. Set
`MACDROID_LOCAL_KERNEL_DIR` to that directory to select it in the existing
experimental packaging hook. The default kernel is unchanged.

The locally compiled upstream FSEvents tests passed on the Poco, including
30,000 events under concurrent writers. This checks the native event queue in
an Android shell process. It does not verify macOS boot, launchd connectivity,
or Xcode. The pinned revision is the same source revision as the previously
tested beta kernel, which caused guest restart loops. Do not select it for
the default installation until a compatible guest boot and genuine Xcode
build have been verified. MacDroid APK/AAB packaging remains gated on a
genuine target-device Xcode build.
