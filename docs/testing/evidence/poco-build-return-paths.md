# Poco build and return paths

The latest live check used the recovered Poco guest and Xcode 27.3 (27C47).
The ADB job API attempted a real iOS build of MacDroidSmoke and returned
exit 134. Its log was retrieved through the job log API. A direct MCP shell
invocation of a macOS build also failed. Both reported filesystem event stream
errors. No successful Xcode product was produced.

The new guest-result fetch command retrieved the failed run's directory over
ADB/MCP and verified the archive SHA-256. The failed run contained no usable
result bundle. This verifies transport, not successful app or IPA generation.

The paired HTTPS API and MCP were tested in earlier sessions. They use the
same guest execution paths. SMB requires a reachable, mounted share and has
not been tested against a live share in this check. Local workflow tests cover
failure logging and export configuration validation. Real archive signing,
export and retrieval still require a successful guest build and valid signing
assets.
