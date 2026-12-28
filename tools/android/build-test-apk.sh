#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
repo_root=$(cd "$(dirname "$0")/../.." && pwd)
sdk_work="${SDK_WORK:?Set SDK_WORK to the external Android/JDK build workspace}"
upstream_archive="${UPSTREAM_ARCHIVE:?Set UPSTREAM_ARCHIVE to the pinned iDroid v0.12.0 source archive}"
compile_only="${MACDROID_COMPILE_ONLY:-0}"
key_dir="${KEY_DIR:-}"
version_code="${MACDROID_TEST_VERSION_CODE:-20}"
version_name="${MACDROID_TEST_VERSION_NAME:-1.0.4-test}"
[[ "$version_code" =~ ^[1-9][0-9]*$ ]] || { echo 'Invalid test version code' >&2; exit 2; }
for path in "$sdk_work/android-16/aapt2" "$sdk_work/android-16/zipalign" \
            "$sdk_work/android-16/lib/d8.jar" "$sdk_work/android-16/lib/apksigner.jar" \
            "$sdk_work/android-37.0/android.jar" "$upstream_archive"; do
    [[ -e "$path" ]] || { echo "Missing required input: $path" >&2; exit 2; }
done
if [[ "$compile_only" != 1 ]]; then
    : "${key_dir:?Set KEY_DIR to the existing private MacDroid signing-key directory}"
    for path in "$sdk_work/base.apk" "$key_dir/macdroid.jks" "$key_dir/pass"; do
        [[ -f "$path" ]] || { echo "Missing required input: $path" >&2; exit 2; }
    done
    echo '3990d036f47aebf5391faa9812a79b5ca5a536f70c7f93c8b4c9f528ff3fada8  '"$sdk_work/base.apk" | shasum -a 256 -c -
fi
echo '3cb33871dbebc4d3c3b04044bb6ce48561ffe9215fb05d6a0efc286209805573  '"$upstream_archive" | shasum -a 256 -c -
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
if [[ "$compile_only" == 1 ]]; then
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
    --out "MacDroid-${version_name}.apk" aligned.apk
java -jar "$sdk_work/android-16/lib/apksigner.jar" verify --verbose "MacDroid-${version_name}.apk"
"$sdk_work/android-16/aapt2" dump badging "MacDroid-${version_name}.apk" | sed -n '1p'
mkdir -p "$repo_root/outputs"
cp "MacDroid-${version_name}.apk" "$repo_root/outputs/"
echo "Private Poco test APK: $repo_root/outputs/MacDroid-${version_name}.apk"
echo 'No AAB or release artifact was created.'
