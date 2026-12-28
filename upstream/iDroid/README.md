# iDroid upstream source

MacDroid uses the Android guest framework from [tiann/iDroid](https://github.com/tiann/iDroid), pinned to the `v0.12.0` release. The v0.11.0 Turnip changes enable Adreno 619 by removing the 16-bit storage feature requirement that the Poco's driver lacks. Release v0.12.0 updates the guest GPU libraries, retains compiled pipelines across app restarts, and includes further rendering-path and scheduling improvements. The first launch after updating may rebuild translated shaders. These upstream notes do not establish an iOS frame-rate improvement on the Poco; that needs a live comparison.

The upstream source archive is intentionally excluded from this repository to keep the project checkout focused on MacDroid code, documentation, and tooling. To prepare a local build, download the `iDroid-v0.12.0.tar.gz` source archive from [GitHub Releases](https://github.com/tiann/iDroid/releases/tag/v0.12.0) and provide its path with `UPSTREAM_ARCHIVE` when invoking `tools/android/build.sh`. The source archive SHA-256 is 3cb33871dbebc4d3c3b04044bb6ce48561ffe9215fb05d6a0efc286209805573. The matching official base APK SHA-256 is 3990d036f47aebf5391faa9812a79b5ca5a536f70c7f93c8b4c9f528ff3fada8. Build scripts check both digests before use.

```sh
UPSTREAM_ARCHIVE="/path/to/iDroid-v0.12.0.tar.gz" \
  tools/android/build.sh
```

The build requires the external Android/JDK inputs described in [development build setup](../../docs/development/build.md). Do not commit the downloaded archive or generated guest, Android, or Apple artifacts.

Read [trademark notices](TRADEMARKS.md) and the [license index](../../licenses/README.md) when modifying or redistributing upstream-derived components. The repository includes the upstream GPL, notices and Apache license for app dependencies, and the AEA utility's MIT license. Preserve original notices in upstream files; MacDroid attribution applies to MacDroid-authored source only.
