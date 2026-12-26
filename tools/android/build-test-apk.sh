#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
repo_root=$(cd "$(dirname "$0")/../.." && pwd)
sdk_work="${SDK_WORK:?Set SDK_WORK to the external Android/JDK build workspace}"
upstream_archive="${UPSTREAM_ARCHIVE:?Set UPSTREAM_ARCHIVE to the pinned iDroid v0.11.0 source archive}"
key_dir="${KEY_DIR:?Set KEY_DIR to the existing private MacDroid signing-key directory}"
version_code="${MACDROID_TEST_VERSION_CODE:-4}"
version_name="${MACDROID_TEST_VERSION_NAME:-1.0.0-test}"
[[ "$version_code" =~ ^[1-9][0-9]*$ ]] || { echo 'Invalid test version code' >&2; exit 2; }
for path in "$sdk_work/android-16/aapt2" "$sdk_work/android-16/zipalign" \
            "$sdk_work/android-16/lib/d8.jar" "$sdk_work/android-16/lib/apksigner.jar" \
            "$sdk_work/android-37.0/android.jar" "$sdk_work/base.apk" \
            "$upstream_archive" "$key_dir/macdroid.jks" "$key_dir/pass"; do
    [[ -e "$path" ]] || { echo "Missing required input: $path" >&2; exit 2; }
done
echo '27369108944b10dbbcd2ed744eb497fe0f6a691b36a92b3a4f38b01d12616e7c  '"$sdk_work/base.apk" | shasum -a 256 -c -
echo 'efccdc108e9b0dd061537efdb6c6c86f86162bc550cc5ec841c7cb7036a3197c  '"$upstream_archive" | shasum -a 256 -c -
bash "$repo_root/tools/android/build-local-mcp.sh"
bash "$repo_root/tools/android/build-guest-worker.sh"
export JAVA_HOME
JAVA_HOME=$(echo "$sdk_work"/jdk-17*/Contents/Home)
export PATH="$JAVA_HOME/bin:$PATH"
build=$(mktemp -d "${BUILD_TMP:-$sdk_work}/build-test.XXXXXX")
trap 'rm -rf "$build"' EXIT
cd "$build"
tar xzf "$upstream_archive" --strip-components 1 --include '*/app/*'
python3 "$repo_root/tools/android/prepare.py" "$repo_root"
mkdir classes hidden dex gen
"$sdk_work/android-16/aapt2" compile --dir app/res -o res.zip
"$sdk_work/android-16/aapt2" link --rename-manifest-package dev.macdroid.s21 -o app.apk \
    -I "$sdk_work/android-37.0/android.jar" --manifest app/AndroidManifest.xml --java gen \
    --version-code "$version_code" --version-name "$version_name" res.zip
javac --release 8 -cp "$sdk_work/android-37.0/android.jar" -d hidden $(find app/hidden-api -name '*.java')
javac --release 8 -cp "$sdk_work/android-37.0/android.jar:hidden:app/libs/runtime/*" \
    -d classes $(find app/src gen -name '*.java')
if [[ "${MACDROID_COMPILE_ONLY:-0}" == 1 ]]; then
    echo 'Android sources compiled. Packaging skipped.'
    exit 0
fi
find classes -name '*.class' > dex.txt
ls app/libs/runtime/*.jar >> dex.txt
java -cp "$sdk_work/android-16/lib/d8.jar" com.android.tools.r8.D8 \
    --lib "$sdk_work/android-37.0/android.jar" --min-api 26 --output dex @dex.txt
unzip -qo "$sdk_work/base.apk" 'assets/*' 'lib/*'
bash "$repo_root/tools/android/prepare-experimental-kernel.sh"
if [[ -d app/assets ]]; then cp -R app/assets/. assets/; fi
zip -qr app.apk assets lib
zip -qj app.apk dex/classes.dex
"$sdk_work/android-16/zipalign" -f 4 app.apk aligned.apk
java -jar "$sdk_work/android-16/lib/apksigner.jar" sign \
    --ks "$key_dir/macdroid.jks" --ks-pass "file:$key_dir/pass" \
    --out MacDroid-1.0.0-test.apk aligned.apk
java -jar "$sdk_work/android-16/lib/apksigner.jar" verify --verbose MacDroid-1.0.0-test.apk
"$sdk_work/android-16/aapt2" dump badging MacDroid-1.0.0-test.apk | sed -n '1p'
mkdir -p "$repo_root/outputs"
cp MacDroid-1.0.0-test.apk "$repo_root/outputs/"
echo "Private S21 test APK: $repo_root/outputs/MacDroid-1.0.0-test.apk"
echo 'No AAB or release artifact was created.'
