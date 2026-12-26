# Poco real Xcode project run — 2026-12-26

## Device and software

- Device: Poco 2201116PG (`veux`), Android 13 build `TKQ1.221114.001`.
- Guest: macOS running on the Poco in XcodeServer mode.
- Xcode: 27.3, build 27C47. `xcodebuild -version` and `-showsdks` returned
  successfully, including iOS 27.3 and macOS 27.3 SDKs.
- Installed app at test time: MacDroid 1.0.0-test, versionCode 4. The local
  MacDroid 1.0.0 release APK is versionCode 5. Updating the device package was
  rejected by Android with `INSTALL_FAILED_USER_RESTRICTED`; that APK was
  copied to the Poco Downloads folder for its normal installer flow.

## Project and transfer

The selected source was a user-owned iOS project with Swift sources and an
asset catalog. Build caches were omitted. The original source directory was
read only.

- ADB project upload completed.
- Paired HTTPS project upload completed.
- Folder-path ADB upload completed.

## Control paths

- ADB status and project upload worked.
- Paired HTTPS status and project upload worked with certificate pinning.
- MCP over ADB listed 34 tools. `run_command` returned `xcodebuild -version`.
- The interactive terminal returned a harmless marker over paired HTTPS.
- The paired HTTPS MCP route returned HTTP 404 on installed versionCode 4.
  The current source includes the route, but the newer APK could not be
  installed in this run because Android restricted the update.

## Build result

Scheme discovery and the generic iOS build both aborted inside
`xcodebuild` before source compilation. The direct MCP command
`xcodebuild -project … -list` also aborted with shell status 134. The repeated
Xcode diagnostic was `assertion failure: "error" -> 141`. This run does not
show a Swift or project-source compiler error and does not establish a
successful Xcode build.
