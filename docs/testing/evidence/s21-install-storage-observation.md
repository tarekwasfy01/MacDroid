# Galaxy S21 firmware-install storage observation

**Captured:** 19 December 2026  
**Device:** Galaxy S21 SM-G991B, Android 15  
**App:** MacDroid 1.0.0-test, version code 4

The app downloaded the complete 13.7 GB firmware package. The user retried **Install macOS** after a previous attempt had stopped. The foreground install service reported progress through the system, cryptex, and shared-cache stages. On this attempt, progress reached 77%; Android's `/data` free-space report fluctuated from about 18 GB down to roughly 1 GB and later recovered to about 17 GB while the UI still showed 77%.

The first install attempt stopped with **Install stopped · free space, then retry**. After the user freed storage, a second attempt moved through the system, shared-cache, and data-volume stages. The UI appeared stalled at 98%, but the foreground service later exited and the CLI status returned `macOS=true`, confirming that `root/sbin/launchd` was present. The latest CLI status reports about 38 GB free and `xcodebuild=false`. The user reports that the guest appears to start, while the display remains black; visible desktop operation is not confirmed. This stale **Connecting** status prompted source fix `8e20023`; the updated APK was installed on the S21.

The test confirmed that the install phase is not resumable: after the first low-storage failure, retry began from the beginning. The inherited `fwprep` flow discards its incomplete `root.new` staging tree after failure. No free-space threshold was fabricated, and no Xcode build was produced by this observation.

No Wi-Fi address, pairing code, project data, or session token is recorded here.
