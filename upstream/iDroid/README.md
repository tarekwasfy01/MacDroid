# iDroid upstream source

MacDroid uses the Android guest framework from [tiann/iDroid](https://github.com/tiann/iDroid), pinned to the `v0.11.0` release. This release adds Turnip support for Adreno 619 by removing the 16-bit storage feature requirement that the Poco's driver lacks. The upstream project and release page are the authoritative source for the code and its original history.

The upstream source archive is intentionally excluded from this repository to keep the project checkout focused on MacDroid code, documentation, and tooling. To prepare a local build, download the `iDroid-v0.11.0.tar.gz` source archive from [GitHub Releases](https://github.com/tiann/iDroid/releases/tag/v0.11.0) and provide its path with `UPSTREAM_ARCHIVE` when invoking `tools/android/build.sh`. The build script checks the expected SHA-256 digest before extraction.

```sh
UPSTREAM_ARCHIVE="/path/to/iDroid-v0.11.0.tar.gz" \
  tools/android/build.sh
```

The build requires the external Android/JDK inputs described in [development build setup](../../docs/development/build.md). Do not commit the downloaded archive or generated guest, Android, or Apple artifacts.

Read [trademark notices](TRADEMARKS.md) and the [license index](../../licenses/README.md) when modifying or redistributing upstream-derived components. The repository includes the upstream GPL, notices and Apache license for app dependencies, and the AEA utility's MIT license. Preserve original notices in upstream files; MacDroid attribution applies to MacDroid-authored source only.
