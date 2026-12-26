# Xcode installation test

Use XcodeServer mode. Keep the guest image and existing Xcode installation backed up. An official Xcode XIP and enough free space for both the archive and expanded application are required.

## Routes

1. **Install latest Xcode** checks the App Store version, tries Apple's direct download and then the bundled Xcodes helper. Follow any Apple authentication prompts. The helper uses guest curl for Apple HTTPS. Authentication may require an interactive session.
2. **Download Xcode from Apple link** downloads an authorized Apple HTTPS XIP on Android and starts guest expansion. A sign-in page is rejected. Signed links may expire. Never share the URL.
3. **Import an existing Xcode XIP** selects a local document on Android, copies it with progress, verifies its transfer hash and starts expansion. The document provider must report its size.
4. **Mac import** uses `macdroid xcode-import /path/to/official.xip` over authorized ADB or the paired HTTPS server. Attach to the returned terminal session.

## Verify

Watch the terminal for expansion, selection and first-launch output. Check `macdroid guest-status`, then `macdroid probe` and `macdroid sdks`. A successful download alone does not establish a working toolchain. Upload a small project and run a real build before declaring success. Existing Xcode.app is preserved and blocks import until moved manually. Guest compatibility and Apple authentication remain unverified on this device.
