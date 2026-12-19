# Galaxy S21 macOS guest boot confirmation

**Recorded:** 19 December 2026  
**Device:** Galaxy S21 SM-G991B, Android 15  
**App:** MacDroid 1.0.0-test, version code 4

The user confirmed that macOS now runs on the S21 after freeing storage and retrying the install. The latest direct Mac CLI status available before this confirmation reported `macOS=true`, `loader=true`, and `xcodebuild=false`; the guest's `root/sbin/launchd` was present.

Wireless ADB was unavailable during this documentation update, so the current display and guest process were not independently rechecked. This confirmation establishes that the user observed macOS running; it does not establish Xcode availability or a real Xcode 27 build. The prior storage report records that the install was stopped once for insufficient space and restarted from the beginning after storage was freed.
