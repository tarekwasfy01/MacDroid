# Poco real-project builds with MacDroid 1.0.1

MacDroid version code 17 (version 1.0.1) was installed on the Poco. The
existing macOS guest and Xcode remained present. Xcode reported 27.3 (27C47).

The version 17 APK passed a live root-MCP check: `mcp-start` returned ready,
and the authenticated CLI `id` command returned `uid=0(root)`. An authenticated
CLI `xcodebuild -version` returned Xcode 27.3.

Two real project builds then completed through the version 17 app:

| Project | Xcode action | Result |
| --- | --- | --- |
| BallisticsCalculatorX-iOS | Generic iOS, Release, deployment target 17.0, unsigned | `BUILD SUCCEEDED`; iOS 27.3 SDK; Swift and assets compiled |
| STL File Extension | Generic macOS, Release, deployment target 14.0, unsigned | `BUILD SUCCEEDED`; arm64 and x86_64 products; Quick Look extensions built |

Both result archives were retrieved to the Mac. Each passed `gzip -t`; the
macOS archive contains the app and both `.appex` products. These runs validate
real build and artifact-return paths after installing version 1.0.1.

After the build checks, an MCP status request returned stopped. A subsequent
`mcp-start` returned ready and another authenticated `id` request returned
uid 0. On-demand MCP startup is verified; long-running persistence is still
under observation.

Both Xcode builds disabled code signing. They do not verify Apple signing,
distribution archive export, IPA upload, App Store Connect processing, or App
Review acceptance.
