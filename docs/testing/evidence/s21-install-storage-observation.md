# Galaxy S21 firmware-install storage observation

**Captured:** 19 December 2026  
**Device:** Galaxy S21 SM-G991B, Android 15  
**App:** MacDroid 1.0.0-test, version code 4

The app downloaded the complete 13.7 GB firmware package. The user retried **Install macOS** after a previous attempt had stopped. The foreground install service reported progress through the system, cryptex, and shared-cache stages. On this attempt, progress reached 77%; Android's `/data` free-space report fluctuated from about 18 GB down to roughly 1 GB and later recovered to about 17 GB while the UI still showed 77%.

The install service was still reported as running at the last successful ADB observation. The S21 then stopped answering its wireless ADB endpoint; mDNS continued advertising it, but direct reconnection and ping timed out. The final install outcome is therefore **unknown**, not successful. The firmware download remains complete on the phone.

The test did not verify installation resumption after an actual `ENOSPC` failure. The inherited `fwprep` flow deletes its incomplete `root.new` staging tree after failure and starts the install from the beginning on retry. Do not describe the install phase as resumable until the upstream installer is redesigned and validated. No free-space threshold was fabricated, and no APK/AAB or Xcode build was produced by this observation.

No Wi-Fi address, pairing code, project data, or session token is recorded here.
