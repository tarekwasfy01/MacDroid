# Guest storage strategy

## What the current 65 GB check means

The upstream iDroid v0.10 setup computes a real free-space requirement for downloading and unpacking the guest firmware. Its Mac profile lists a 25.6 GB full IPSW, but the installer downloads selected compressed members totaling about 13.8 GB. The listed install-stage estimates total about 24.8 GB; those two figures imply a roughly 38.5 GB data footprint before additional scratch space and safety margin. The upstream profile currently sets a 65 GB free-space threshold. `Setup.storageOk()` compares the remaining requirement with `StatFs` free bytes at the guest's data path. This makes the threshold conservative, but does not by itself prove a lower peak is safe. [Pinned Mac profile](https://github.com/tiann/iDroid/blob/v0.10/app/src/dev/idroid/panel/Device.java) · [Upstream setup calculation](https://github.com/tiann/iDroid/blob/v0.10/app/src/dev/idroid/panel/Setup.java).

A sparse image or a fabricated capacity value would change only what the installer reports. It would not reserve blocks or provide somewhere for the firmware and expanded files to go. If the measured peak can be safely lowered, change the downloader/install sequence and calculate peak live bytes from actual files; do not lower the guard by assumption. Later Xcode data and build products need additional real capacity.

## Existing test hook

Upstream includes a `setup-ignore-space` marker next to the guest root for testing the setup guide on a device with insufficient storage. It bypasses capacity checks; it does not provision a disk. Keep it confined to disposable UI/workflow tests. Do not enable it for a real firmware download or installation on a device without the required physical space.

MacDroid's `--demo` mode remains the safe way to test remote build-job flows without launching Apple tools or consuming guest storage.

## Options to evaluate for real installations

1. **Use a device/storage target with enough free internal capacity.** This matches the upstream installer design and is the simplest reliable route for a complete guest plus Xcode and build data.
2. **Investigate USB-C storage support.** This requires a deliberate storage-provider redesign: pick and persist a user-granted volume, measure its true available bytes, handle disconnects and filesystem constraints, and store all firmware, guest, and build data there. Android's removable-volume APIs and the guest's file-permission/symlink requirements must be validated on the target before promising this path.
3. **Keep the phone as the remote controller and run Xcode on a separate Mac host.** This avoids a large local guest footprint while retaining the MacDroid ADB job-control concept, but it is a separate operating mode from running macOS on the S21.

The next storage milestones are to measure the actual peak live-byte usage during a clean Mac firmware install, then test whether a USB-C volume can support guest file operations and sustained build workloads. Until those measurements and tests pass, the app must report actual free bytes and preserve the install guard.
