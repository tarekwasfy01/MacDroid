# Guest storage strategy

## What the current 65 GB check means

The upstream iDroid setup computes a real free-space requirement for downloading and unpacking the guest firmware. On the current Galaxy S21 profile, `Device.java` specifies `65_000_000_000` bytes. `Setup.storageOk()` compares that requirement with `StatFs` free bytes at the guest's data path. The download and install flow then writes the firmware and its expanded files to that same storage area.

A sparse image or a fabricated capacity value would change only what the installer reports. It would not reserve blocks or provide somewhere for the firmware and expanded files to go. The download step itself also checks available bytes. If a bypass lets it proceed, Android storage can fill before the guest is installed, and later Xcode data would need additional real capacity.

## Existing test hook

Upstream includes a `setup-ignore-space` marker next to the guest root for testing the setup guide on a device with insufficient storage. It bypasses capacity checks; it does not provision a disk. Keep it confined to disposable UI/workflow tests. Do not enable it for a real firmware download or installation on a device without the required physical space.

MacDroid's `--demo` mode remains the safe way to test remote build-job flows without launching Apple tools or consuming guest storage.

## Options to evaluate for real installations

1. **Use a device/storage target with enough free internal capacity.** This matches the upstream installer design and is the simplest reliable route for a complete guest plus Xcode and build data.
2. **Investigate USB-C storage support.** This requires a deliberate storage-provider redesign: pick and persist a user-granted volume, measure its true available bytes, handle disconnects and filesystem constraints, and store all firmware, guest, and build data there. Android's removable-volume APIs and the guest's file-permission/symlink requirements must be validated on the target before promising this path.
3. **Keep the phone as the remote controller and run Xcode on a separate Mac host.** This avoids a large local guest footprint while retaining the MacDroid ADB job-control concept, but it is a separate operating mode from running macOS on the S21.

The next storage milestone is to test whether a USB-C volume can support the guest's required file operations and sustained build workload. Until that is proven, the app must report actual free bytes and preserve the install guard.
