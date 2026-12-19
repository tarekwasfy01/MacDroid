# Samsung progress-status fix test

**Captured:** 19 December 2026  
**Device:** Galaxy S21 SM-G991B, Android 15  
**App:** MacDroid 1.0.0-test, version code 4

## Build and update

- Built a private test APK from the updated source with the existing Android SDK inputs and signing key.
- APK SHA-256: `baa1ac76d702f19103073f52e2c5a9ad9c075befc15f4e657f868d59c1ba7593`.
- Installed over the existing S21 app with `adb install -r`; app data was retained. A pulled copy of the installed APK had the same SHA-256.
- No AAB or release artifact was created.

## Samsung result

After the update and launch, the completed 13.7 GB firmware download was shown as **Firmware is ready for installation**, rather than the stale **Connecting to Apple's firmware server…** status. The app retained the 100% download state. The Mac CLI `status` request returned successfully and reported `mode=mac_vm`, `loader=true`, `macOS=false`, and `xcodebuild=false`.

This verifies the stale-status recovery on the S21. After the user freed storage, a retry completed the guest file install: the Mac CLI reports `macOS=true` and `xcodebuild=false`. The user reports that the guest appears to start, but the display is black, so visible desktop operation remains unverified. A real Xcode 27 build remains unavailable: this Mac has Xcode 26.5 and the Android guest reports no `xcodebuild`.

## POCO handoff

The same APK could not be installed on the POCO X4 Pro 5G (`INSTALL_FAILED_USER_RESTRICTED`). It was copied to `/sdcard/Download/MacDroid-1.0.0-test.apk`; the SHA-256 on the POCO matched the APK on the Mac. The POCO's installer restriction was not bypassed.
