# Android release package verification, 2026-12-26

- Source: MacDroid version 1.0.1, Android version code 17.
- Application ID: `dev.macdroid.s21`.
- APK signature: verified with Android `apksigner`.
- AAB signature: verified with `jarsigner`.
- AAB format: passed `bundletool validate`.
- Xcode gate: accepted the supplied real Xcode 27.3 device build evidence.
- APK SHA-256: `5fd988371a5803a74c0c7a1f8703228d3b0faf46a2d6935335ab41691304b3f5`.
- AAB SHA-256: `076ef7298638e3ca616c505afb203c628e7c01fd4f21497ee60684f174a90362`.

The first USB `adb install -r` was rejected by the Poco with
`INSTALL_FAILED_USER_RESTRICTED: Install canceled by user`. The APK was copied
to `/sdcard/Download/MacDroid-1.0.1.apk`, opened in the Android Package
Installer, and installed through the user-confirmed flow. ADB then reported
version code 17 and version name 1.0.1. The existing macOS guest remained
present and `xcodebuild` was detected after the update.

The installed version 17 package started the root MCP successfully; `id`
returned `uid=0(root)`. A later status check found it stopped, and a new
`mcp-start` returned ready again. See the [version 17 real-build report](poco-real-projects-v17-2026-12-26.md).
