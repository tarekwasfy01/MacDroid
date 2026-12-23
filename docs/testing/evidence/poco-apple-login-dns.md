# Poco Apple sign-in DNS investigation

## Device and build

- Device: Poco 2201116PG, connected over ADB Wi-Fi.
- Test package: `dev.macdroid.s21`, private `1.0.0-test` APK.
- Xcodes helper: pinned Xcodes 2.2.1, ARM64 macOS guest build.

## Findings

- Apple sign-in service-key retrieval from `appstoreconnect.apple.com` succeeds.
- A guest `curl` request to `idmsa.apple.com` succeeds with HTTP 302 and valid TLS.
- macOS `dscacheutil` and `dig` resolve `idmsa.apple.com` to `17.157.64.74`.
- Xcodes' `URLSession` request to the same login host fails with NSURLErrorDomain's “A server with the specified hostname could not be found.”
- The failure remains after refreshing the guest hosts file, adding Apple's documented account hosts, and restarting the guest.
- Xcodes now stops before the Apple Account password prompt when the federation preflight has no HTTP response. The previous behavior incorrectly treated that transport failure as a non-federated account.

## Status

Apple Account authentication is still blocked in the macOS guest. The working curl and system resolver checks alongside the failing Xcodes URLSession request point to a guest networking or URLSession resolver compatibility issue. No password was entered during these diagnostic runs, and no Xcode archive was downloaded or installed.
