# Metal toolchain on the Poco

The Poco experiment successfully built the repository's macOS smoke project with Xcode 27.3 (27C47), including Swift, Objective-C, asset catalogs and Metal. See the [build evidence](../testing/evidence/poco-metal-xcode-27-3.md).

## Setup

Use Xcode's component installer first. The guest's normal MobileAsset import failed with disk-image error 153 during testing. The experimental fallback extracts a compiler subset from the matching Apple Metal DMG into the user's toolchain directory. It does not modify Xcode.app.

The helper requires the exact tested DMG, a working `7zz` executable for the guest architecture, Python 3 and sufficient free storage for temporary extraction. It verifies the pinned SHA-256 and Xcode build before writing. Apple software is never bundled in this repository.

```sh
python3 tools/guest-worker/install-metal.py \
  --dmg /path/to/metalToolchain.dmg --7zz /path/to/7zz
```

In the Android app, worker setup stages the helper and a login agent. If the matching DMG and executable `7zz` are already in the guest worker directory, the agent can run the fallback. Otherwise it attempts Apple's component installation. Inspect `metal-setup.log` in the worker directory for errors. The worker starts independently of component setup. A pre-existing toolchain destination is preserved.

MacDroid selects the extracted toolchain for builds only when the installed Xcode build is 27C47. The helper is deliberately version-specific. Other Xcode builds need their own matching components. Xcode must discover the toolchain identifier for the selection to work.

The fallback covers the tested compiler and linker subset. Additional Metal utilities, GPU execution, signed exports and all SDK variants remain unverified. The full Xcode component installation is preferred whenever available.
