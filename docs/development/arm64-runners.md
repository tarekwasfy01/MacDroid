# ARM64 runner targets

MacDroid's CLI and stdio MCP bridge expose the current Android, macOS, and iOS
execution targets through one dispatcher. Run `tools/cli/macdroid runner-targets`
for the target boundaries.

## CLI

```sh
tools/cli/macdroid -s DEVICE android-status
tools/cli/macdroid -s DEVICE android-apps
tools/cli/macdroid -s DEVICE android-launch com.example.app
tools/cli/macdroid -s DEVICE runner-exec --target android 'uname -m && id'
tools/cli/macdroid -s DEVICE runner-exec --target macos 'uname -m'
tools/cli/macdroid -s DEVICE runner-exec --target ios 'uname -m'
```

Android also supports `android-install APK_PATH`, `android-uninstall PACKAGE`,
`android-screenshot`, and `android-exec COMMAND`. To run a local Android/Linux
ARM64 ELF, use `android-run FILE --arg VALUE` (repeat `--arg` for additional
arguments); the CLI stages it in `/data/local/tmp`, executes it, and removes
the temporary copy. It rejects macOS Mach-O binaries. `--as-root` requests `su` for
Android commands and works only on a device where `su` already exists and grants
access. Without it, commands run as Android's ADB `shell` user. That account can
control many Android services but is not root on a production Poco. MacDroid
does not unlock the bootloader, grant root, or bypass Android's install prompts.

Use the USB serial or a paired wireless ADB endpoint with `-s`. For remote ADB,
pair and connect over a trusted LAN or private VPN, then use its current
`PHONE-IP:DEBUG-PORT` as the serial. Do not expose the wireless-debugging port
to the public internet. The Android host tools use ADB directly; MacDroid's
paired HTTPS service remains the transport for guest and build APIs.

## MCP

The combined MacDroid bridge advertises `runner_targets`, `runner_execute`,
`android_status`, `android_list_apps`, `android_launch_app`,
`android_install_apk`, `android_uninstall_package`, and `android_screenshot`.
It also provides `android_run_binary` for a local ARM64 Android/Linux ELF.
It can use ADB and a paired MacDroid HTTPS server in the same MCP session:

```sh
tools/cli/macdroid-mcp --serial DEVICE
tools/cli/macdroid-mcp --server "$MACDROID_SERVER" --serial DEVICE
```

For Android-only control, no guest MCP daemon is needed:

```sh
tools/cli/macdroid-mcp --android-only --serial DEVICE
```

`runner_execute` dispatches commands to Android shell over ADB, the macOS guest
through the desktop MCP, or the iOS guest through its root shell. A separate
Linux guest is not installed; `android` means Android userspace on the Linux
kernel. A Termux/proot environment or another Linux guest would need to be
installed and registered before it could appear as an independent target.

The bridge is a powerful local client. Keep its ADB endpoint paired only to
trusted machines. Treat shell commands, package install/uninstall and
screenshots as device-control operations.
