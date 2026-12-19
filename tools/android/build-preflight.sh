#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
sdk_work="${SDK_WORK:?Set SDK_WORK to the external Android/JDK build workspace}"
bundletool="${BUNDLETOOL:?Set BUNDLETOOL to the bundletool 1.18.3 jar}"
upstream_archive="${UPSTREAM_ARCHIVE:?Set UPSTREAM_ARCHIVE to the pinned iDroid v0.10 source archive}"
key_dir="${KEY_DIR:?Set KEY_DIR to the private Android signing-key directory}"
must_exist() { [[ -e "$1" ]] || { echo "Missing required input: $1" >&2; exit 2; }; }
must_exist "$sdk_work/android-16/aapt2"
must_exist "$sdk_work/android-16/zipalign"
must_exist "$sdk_work/android-16/apksigner"
must_exist "$sdk_work/android-16/lib/d8.jar"
must_exist "$sdk_work/android-16/lib/apksigner.jar"
must_exist "$sdk_work/android-37.0/android.jar"
found_jdk=false
for javac in "$sdk_work"/jdk-17*/Contents/Home/bin/javac; do
    if [[ -x "$javac" ]]; then found_jdk=true; break; fi
done
[[ "$found_jdk" == true ]] || { echo "Missing JDK 17 under $sdk_work/jdk-17*/Contents/Home" >&2; exit 2; }
must_exist "$sdk_work/base.apk"
must_exist "$bundletool"
must_exist "$upstream_archive"
must_exist "$key_dir/macdroid.jks"
must_exist "$key_dir/pass"
echo 'a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29  '"$bundletool" | shasum -a 256 -c -
echo 'fe09ed677e39ade857a7fcdc4a50fac3e3dc64bb1caf2463c54512341d35998c  '"$sdk_work/base.apk" | shasum -a 256 -c -
echo 'a8982624f8da6a81438487cfbbbec3ca5eb22d045c5250791803446433123c92  '"$upstream_archive" | shasum -a 256 -c -
if [[ -z "${XCODE_TEST_LOG:-}" ]]; then
    echo 'Android packaging inputs: ready'
    echo 'Xcode 27 release gate: closed (no reviewed device build log supplied)'
    exit 0
fi
if grep -qi 'simulation' "$XCODE_TEST_LOG" || ! grep -Eq '^Xcode 27([.]|$)' "$XCODE_TEST_LOG" ||
    ! grep -Fq '** BUILD SUCCEEDED **' "$XCODE_TEST_LOG"; then
    echo 'Xcode 27 release gate: closed (device build evidence did not match requirements)' >&2
    exit 3
fi
echo 'Android packaging inputs: ready'
echo 'Xcode 27 release gate: evidence marker passed; review artifact provenance before packaging'
