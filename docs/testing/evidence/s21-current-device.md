# Galaxy S21 integration snapshot

**Captured:** 19 December 2026  
**Device:** Galaxy S21 SM-G991B  
**Android:** 15

## Connection and storage

- Authenticated wireless ADB is reachable from the Mac.
- `/data` reports about 33 GB available at this capture.
- Android reports the emulated internal volume only; no removable USB volume was mounted during this check.

## Installed app state

- `dev.macdroid.s21` is installed as version `0.2` (version code `3`).
- The upstream `dev.idroid.panel` package is also present.
- The current source's ADB CLI calls provider authority `dev.macdroid.s21.build`; the installed 0.2 app does not expose it. A live `macdroid status` request therefore returns “Could not find provider.”
- The installed package version code is `3`; the prepared 1.0.0 build metadata now uses version code `4` so it can update in place. The existing MacDroid signing key matches the installed MacDroid APK signer.
- The iDroid app remains a separate package (`dev.idroid.panel`) with its own signer.
- The official installed iDroid `base.apk` was copied read-only from the device for the local build workspace. Its SHA-256 matches the expected pinned build input. No firmware or project data was copied.
- Official Android Build-Tools 36.0.0 for macOS were downloaded from Google's SDK repository and verified against its published SHA-1 checksum. The complete adapted Java source tree then compiled against API 37. No APK or AAB was produced.

This is a useful connection milestone: the phone is paired and the CLI reaches Android's package/provider layer. The local Android sources and packaging inputs are prepared; the next on-device integration step requires a MacDroid build containing the current provider and UI. The release packaging gate remains tied to a real Xcode 27 build on the target, as described in [release preparation](../../development/release.md).

No project contents, Wi-Fi address, pairing code, or credentials are recorded here.
