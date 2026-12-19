# Galaxy S21 integration snapshot

**Captured:** 19 December 2026  
**Device:** Galaxy S21 SM-G991B  
**Android:** 15

## Connection and storage

- Authenticated wireless ADB is reachable from the Mac.
- `/data` reports about 33 GB available at this capture.
- Android reports the emulated internal volume only; no removable USB volume was mounted during this check.

## Installed app state

- `dev.macdroid.s21` is updated to `1.0.0-test` (version code `4`) using `adb install -r`; MacDroid's private data was retained.
- The upstream `dev.idroid.panel` package remains installed as a separate app with its own signer.
- The updated app registers provider authority `dev.macdroid.s21.build`. The Mac CLI `status` request returns guest and Xcode discovery state through the provider.
- With the default **Mac VM** mode selected, `server-profile` correctly returns exit code 77 and asks the user to select XcodeServer before issuing server-profile requests.
- The existing private MacDroid signing key matches the installed MacDroid APK signer.
- The official installed iDroid `base.apk` was copied read-only from the device for the local build workspace. Its SHA-256 matches the expected pinned build input. No firmware or project data was copied.
- Official Android Build-Tools 36.0.0 for macOS were downloaded from Google's SDK repository and verified against its published SHA-1 checksum. The complete adapted Java source tree then compiled against API 37. The requested test-only APK was installed; no AAB or release APK was produced.

The phone is paired, the updated app is installed, and the CLI reaches its provider. The next step is selecting XcodeServer in the app and exercising the remote-job workflow. Release APK/AAB packaging remains tied to a real Xcode 27 build on the target, as described in [release preparation](../../development/release.md).

No project contents, Wi-Fi address, pairing code, or credentials are recorded here.
