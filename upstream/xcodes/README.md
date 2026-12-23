# MacDroid Xcodes helper patch

MacDroid bundles an ARM64 build of Xcodes CLI 2.2.1, licensed under MIT. The
upstream source is pinned to commit `9002b35356345e109dc76d19a888c1157bb55783`.
The small patch in `macdroid-login-fallback.patch` handles one failure in the
Apple account preflight: when Apple's federated-account probe returns
`noDataInResponse`, Xcodes continues to its normal password prompt. Other
errors still stop the login, and valid federated responses still use the
upstream browser flow.

Rebuild the APK helper with `tools/xcodes/build-macdroid-helper.sh`. The script
checks out the pinned upstream tag, applies the patch, builds for the ARM64
macOS guest, and writes the compressed executable to
`app/assets/xcodes-patched-arm64.zip`. Keep the MIT notice at
`THIRD_PARTY_LICENSES/xcodes-MIT.txt` with redistributed builds.
