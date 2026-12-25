# MacDroid Xcodes helper patch

MacDroid bundles an ARM64 build of Xcodes CLI 2.2.1, licensed under MIT. The
upstream source is pinned to commit `9002b35356345e109dc76d19a888c1157bb55783`.
The patches preserve the upstream federated-account check and improve
transport errors. If Apple's preflight returns no HTTP response, Xcodes stops
before the password prompt and reports that the password was not sent. The
AsyncHTTPNetworkService patch also propagates the underlying URLSession error
when Apple returns no HTTP response, rather than replacing it with a generic
empty-response error.

MacDroid also builds a curl transport for Apple authentication requests. It
uses the guest's TLS verification, keeps cookies in the session cookie store,
and removes its private temporary request and response files after each call.
The transport is installed by `tools/xcodes/configure-curl.py` during the
helper build. The Poco preflight reached the password prompt with this change.
Full authentication and Xcode installation still require a device run.

Rebuild the APK helper with `tools/xcodes/build-macdroid-helper.sh`. The script
checks out the pinned upstream tag, applies the patch, builds for the ARM64
macOS guest, and writes the compressed executable to
`app/assets/xcodes-patched-arm64.zip`. Keep the MIT notice at
`THIRD_PARTY_LICENSES/xcodes-MIT.txt` with redistributed builds.
