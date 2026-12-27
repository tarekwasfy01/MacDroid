# Verified macOS Store upload from a Poco build

On 2026-12-27, MacDroid on the Poco completed a real Xcode 27.3 Release build
of STL File Extension 1.0, build 9. The returned universal app contained
arm64 and x86_64 code and both Quick Look extensions.

The build product was downloaded to the Mac. The Mac supplied the existing
App Store ICNS icon, installed the three matching provisioning profiles, signed
the extensions and app with the Mac App Store application identity, verified
the signatures with `codesign --verify --deep --strict`, and created a signed
installer package with the Store installer identity. Apple credentials and
private keys remained on the Mac.

Apple initially rejected validation because the Xcode product lacked the
required 512pt @2x ICNS icon. After the icon was added and the package
re-signed, `altool --validate-app` reported VERIFY SUCCEEDED and
`altool --upload-package` reported UPLOAD SUCCEEDED. The App Store Connect API
subsequently reported build 9 as VALID.

This verifies a macOS Store package built on the Poco and signed and uploaded
on the Mac. It does not verify signing inside the Poco guest, an iOS
distribution archive or IPA export, App Review acceptance, or a built-in
network signing service. The build was not submitted for App Review by this
test.

Copyright (c) 2026 Tarek Wasfy
