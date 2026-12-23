# Poco XcodeServer setup

## Device state

On 21 December 2026, the Poco reported a present macOS root, active interactive guest, Xcode missing, and 26,939,662,336 available bytes. The XcodeServer HTTPS listener started successfully on the paired LAN address. App Store lookup returned Xcode 27.3 as the current version.

## Automated setup behavior

`server-start` now selects XcodeServer mode, checks Apple's public App Store lookup, and starts the network listener. If Xcode is absent, it reports that installation is required and gives the next step. Once the account holder installs the latest Xcode in the guest, another `server-start` verifies the installed version and automatically removes only CoreSimulator runtime data and volumes. The trim path checks that `xcodebuild -version` matches the current App Store version before deleting simulator data.

Apple's Mac App Store requires the user's Apple Account session for Xcode installation. MacDroid does not store or bypass that login. Apple's Xcode 27 compatibility requirements must also be satisfied by the guest; the Snapdragon 695 guest's acceptance by Apple has not been verified. This is setup automation evidence, not evidence of a real Xcode build.

During follow-up, the App Store UI showed “Cannot Connect.” The guest-side HTTPS diagnostic found `/usr/bin/curl` missing, so it could not test Apple's endpoint from inside macOS. A headers-only request from the Mac host to Apple's official Xcode 27.3 archive URL redirected to `developer.apple.com/unauthorized/` without an authenticated Developer session. No installer bytes or credentials were requested or downloaded.
