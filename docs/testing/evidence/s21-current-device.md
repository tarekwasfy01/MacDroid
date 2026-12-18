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

This is a useful connection milestone: the phone is paired and the CLI reaches Android's package/provider layer. The next on-device integration step requires a MacDroid build containing the current provider and UI. The release packaging gate remains tied to a real Xcode 27 build on the target, as described in [release preparation](../../development/release.md).

No project contents, Wi-Fi address, pairing code, or credentials are recorded here.
