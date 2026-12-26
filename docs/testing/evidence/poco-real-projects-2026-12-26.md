# Poco real-project builds, 2026-12-26

MacDroid version code 15 ran Xcode 27.3 (27C47) on the Poco. ADB status,
SDK and scheme discovery, project upload, pinned HTTPS status, and gzip
artifact validation passed.

| Project | Destination | Result |
| --- | --- | --- |
| BallisticsCalculatorX-iOS | Generic iOS, Release, unsigned | Build succeeded |
| STL File Extension | Generic macOS, Release, unsigned | Build succeeded after adding the existing STLSceneBuilder.swift to Preview Sources |

The iOS build compiled Swift and assets. The macOS build produced arm64 and
x86_64 products with the Quick Look extensions. Both apps and result bundles
were returned. The logs showed duplicate Metal registration and legacy
headermap warnings. The matching Metal toolchain was selected.

The isolated guest terminal reported uid 0, but its system launchd probe
returned 141. The privileged MCP remained stopped after the approval request.
Persistent root service operation and signed archive export remain unverified.
