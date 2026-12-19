# Release preparation

The first planned app release is **1.0.0**. Its Android version code is `4`, so it upgrades the installed 0.2/version-code-3 app without a downgrade. The APK and AAB build paths use the same release version.

MacDroid - XcodeServer is intended to provide remote Xcode build service from an Android-hosted macOS guest. Before producing 1.0.0 packages, complete an actual Xcode 27 build on the target device and retain the device log, job record, and retrieved artifact as evidence. The source packaging script checks for a real Xcode 27 build marker and rejects simulation transcripts as an additional guard.

A private `1.0.0-test` APK may be produced for a directly requested device test through `tools/android/build-test-apk.sh`. It updates the S21 installation using the existing MacDroid key and does not produce an AAB or release package. This test-only exception does not open the APK/AAB release gate.

An alpha draft may attach the currently used private test APK for controlled device testing, clearly retaining its `1.0.0-test` package version and describing known limitations. It is not the stable 1.0.0 release, Play Store submission, or evidence that Xcode 27 works. Do not publish the alpha draft until the user has reviewed and approved its notes and asset.

The app's release checker reads the GitHub latest-release API and opens a release page only after user confirmation. GitHub API metadata for this private repository needs authentication; do not embed a personal access token in the APK. In-place APK upgrades preserve the installed macOS guest in app-private storage only when package ID and signing key stay the same. Never implement an updater by uninstalling first.

Release validation should confirm app identity, provider authorization, project upload, real tool discovery, Swift/Objective-C compilation, assets, archive generation, artifact retrieval, signing, and repeated execution. Then build and validate both APK and AAB. Never include Apple software, user projects, signing credentials, or device-specific secrets in the repository or release artifact.

The 1.0.0 label describes the planned first release. It does not claim that the real Xcode 27 target test has already passed.
