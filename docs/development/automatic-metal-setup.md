# Automatic Metal setup

Starting XcodeServer stages the desktop worker and checks the installed Xcode
build. For Xcode 27.3 (27C47), if the matching Metal compiler is missing,
MacDroid queries Apple's Metal asset catalog and downloads the matching
encrypted component on Android. The download can resume after interruption
when the Apple CDN supports byte ranges. The server-start dialog shows
download progress when the response provides a length.

The guest streams the decrypted Apple Archive through the built-in `aea` and `aa` tools to extract its DMG. The
installer verifies the pinned DMG SHA-256 and toolchain identifier, then
extracts the tested compiler, linker and Clang resources. The worker starts
only after installation succeeds. The temporary archive, key and DMG are
removed after a successful install. On failure, inspect
`~/MacDroid/guest-worker/desktop/metal-setup.log` in the guest. The log may
contain local paths. Retrying preserves the downloaded archive where possible.

Other Xcode builds use Apple's `xcodebuild -downloadComponent metalToolchain`.
That route depends on the guest's Apple network access and Apple component
availability. The 27C47 fallback is a compiler subset, not a full replacement
for every Metal developer tool. Metal compilation can run without a working
GPU; GPU execution and signed exports require separate validation. Allow space
for the encrypted archive, decrypted DMG and extracted compiler at the same
time. Apple supplies the component directly to the user. It is not bundled
with the app or repository.

## 7-Zip

The Android package includes the unmodified macOS ARM64 `7zz` from 7-Zip
26.06 to read the DMG. `tools/android/fetch-7zip.sh` downloads the pinned
upstream release and verifies both archive and executable hashes during
packaging. The license is in `THIRD_PARTY_LICENSES/7zip-License.txt` and
included in the app assets. Corresponding source and release downloads are
available from [7-Zip upstream](https://github.com/ip7z/7zip) and its
[26.06 release](https://github.com/ip7z/7zip/releases/tag/26.06).
