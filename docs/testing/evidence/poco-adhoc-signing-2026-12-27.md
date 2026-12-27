# Poco macOS ad hoc signing test

On 2026-12-27, a minimal ARM64 macOS app bundle was compiled inside the Poco's
macOS guest. The test used `codesign --force --sign - --timestamp=none`.
`codesign --verify --strict --verbose=2` reported “valid on disk” and
“satisfies its Designated Requirement”. The executable exited successfully.

The signature inspection reported `Signature=adhoc` and
`TeamIdentifier=not set`. The guest reported zero valid code-signing
identities. The temporary test bundle was removed after verification.

This confirms local ad hoc macOS signing and verification only. Apple
Development/Distribution identity signing, provisioning, signed iOS archives,
IPA export, notarization and App Store acceptance remain unverified.

Copyright (c) 2026 Tarek Wasfy
