# Xcode installation test

Use XcodeServer mode. Keep the guest image and existing Xcode installation backed up. An official Xcode XIP and enough free space for both the archive and expanded application are required.

## Routes

1. **Install latest Xcode** checks the App Store version, tries Apple's direct download and then the bundled Xcodes helper. Follow any Apple authentication prompts. The helper uses guest curl for Apple HTTPS. Authentication may require an interactive session.
2. **Download Xcode from Apple link** downloads an authorized Apple HTTPS XIP on Android and starts guest expansion. A sign-in page is rejected. Signed links may expire. Never share the URL.
3. **Import an existing Xcode XIP** selects a local document on Android, copies it with progress, verifies its transfer hash and starts expansion. The document provider must report its size.
4. **Mac import** uses `macdroid xcode-import /path/to/official.xip` over authorized ADB or the paired HTTPS server. Attach to the returned terminal session.

Apple XIP expansion is tried first. If the guest reports that the secure
container is unavailable, the on-device extractor fills deduplicated CPIO
entries while extracting and requires Apple code-signature verification
before moving the assembled application into Applications. First-launch setup
can stage missing private frameworks from the bundled Apple package if the
guest Installer cannot install that package. **Complete Xcode setup** retries
this step for an existing installation.

## Verify

Watch the terminal for expansion, selection and first-launch output. Check `macdroid guest-status`, then `macdroid probe` and `macdroid sdks`. A successful download alone does not establish a working toolchain. Upload a small project and run a real build before declaring success. Existing Xcode.app is preserved and blocks import until moved manually. Guest compatibility and Apple authentication remain unverified on this device.

## Poco results

- Xcode 27.3 (27C47) listed the iOS and macOS 27.3 SDKs after restoring 26,163 CPIO resource placeholders.
- The project fixture uploaded successfully over wireless ADB. The first build attempts stopped in Xcode plug-in loading because the guest lacked private frameworks from Apple's bundled `XcodeSystemResources.pkg`.
- Apple's Installer could not locate the guest root volume. Package inspection and framework extraction ran inside the guest.
- After the bundled frameworks were staged, Xcode opened the fixture and reached build initialization. The process aborted, and the Metal toolchain download separately failed to fetch Apple's asset catalog for build 27C47.
- The single-pass Android extractor was checked with a synthetic CPIO containing references on both sides of their data entry and a separate archive with a missing data entry. The Android installer sources compiled. A fresh device installation still needs validation.
