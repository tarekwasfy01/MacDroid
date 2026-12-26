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
