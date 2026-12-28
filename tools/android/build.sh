#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
src=$(cd "$(dirname "$0")" && pwd)
repo_root=$(cd "$src/../.." && pwd)
app_version=${MACDROID_RELEASE_VERSION:-1.0.28}
version_code=${MACDROID_RELEASE_VERSION_CODE:-47}
[[ "$app_version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ && "$version_code" =~ ^[1-9][0-9]*$ ]] || {
    echo "Invalid release version or version code" >&2
    exit 2
}
# The explicit override only authorizes packaging. It does not record an Xcode pass.
if [[ "${1:-}" == --allow-unverified-xcode ]]; then
    shift
echo "Packaging with supplied Xcode 27 build evidence."
else
    : "${XCODE_TEST_LOG:?Provide a verified device build log or explicitly allow packaging with validation pending}"
    if grep -qi 'simulation' "$XCODE_TEST_LOG" || ! grep -Eq '^Xcode 27([.]|$)' "$XCODE_TEST_LOG" ||
        ! grep -Fq '** BUILD SUCCEEDED **' "$XCODE_TEST_LOG"; then
        echo "Real Xcode 27 build evidence required" >&2
        exit 1
    fi
fi
[[ $# == 0 ]] || { echo "Unexpected packaging arguments" >&2; exit 2; }
cd "${SDK_WORK:?external build directory}"
bundletool="${BUNDLETOOL:?Provide bundletool 1.18.3 as an absolute path}"
echo "a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29  $bundletool" | shasum -a 256 -c -
export JAVA_HOME=$(pwd)/$(ls -d jdk-17* | head -1)/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
bt="$PWD/android-16"
jar="$PWD/android-37.0/android.jar"
echo '3990d036f47aebf5391faa9812a79b5ca5a536f70c7f93c8b4c9f528ff3fada8  base.apk' | shasum -a 256 -c -
bash "$src/build-local-mcp.sh"
bash "$src/build-guest-worker.sh"
bash "$src/fetch-7zip.sh"
build=$(mktemp -d "$PWD/build.XXXXXX")
trap 'rm -rf "$build"' EXIT
cd "$build"
upstream_archive="${UPSTREAM_ARCHIVE:-$repo_root/upstream/iDroid/iDroid-v0.12.0.tar.gz}"
if [[ ! -f "$upstream_archive" ]]; then
    echo "Pinned iDroid archive missing. See upstream/iDroid/README.md or set UPSTREAM_ARCHIVE." >&2
    exit 1
fi
echo '3cb33871dbebc4d3c3b04044bb6ce48561ffe9215fb05d6a0efc286209805573  '"$upstream_archive" | shasum -a 256 -c -
tar xzf "$upstream_archive" --strip-components 1 --include '*/app/*'
python3 "$src/prepare.py" "$repo_root"
mkdir classes hidden dex gen
"$bt/aapt2" compile --dir app/res -o res.zip
"$bt/aapt2" link --rename-manifest-package dev.macdroid.s21 -o app.apk -I "$jar" --manifest app/AndroidManifest.xml --java gen --version-code "$version_code" --version-name "$app_version" res.zip
javac --release 8 -cp "$jar" -d hidden $(find app/hidden-api -name '*.java')
javac --release 8 -cp "$jar:hidden:app/libs/runtime/*" -d classes $(find app/src gen -name '*.java')
find classes -name '*.class' > dex.txt
ls app/libs/runtime/*.jar >> dex.txt
java -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --lib "$jar" --min-api 26 --output dex @dex.txt
unzip -qo ../base.apk 'assets/*' 'lib/*'
bash "$src/prepare-experimental-kernel.sh"
cp -R app/assets/. assets/
zip -qr app.apk assets lib
zip -qj app.apk dex/classes.dex
"$bt/zipalign" -f 4 app.apk aligned.apk
if [[ ! -f "$KEY_DIR/macdroid.jks" ]]; then
    umask 077
    openssl rand -hex 32 > "$KEY_DIR/pass"
    keytool -genkeypair -keystore "$KEY_DIR/macdroid.jks" -storepass:file "$KEY_DIR/pass" -keypass:file "$KEY_DIR/pass" -alias local -keyalg RSA -keysize 3072 -validity 3650 -dname CN=MacDroid
fi
java -jar "$bt/lib/apksigner.jar" sign --ks "$KEY_DIR/macdroid.jks" --ks-pass "file:$KEY_DIR/pass" --out MacDroid.apk aligned.apk
java -jar "$bt/lib/apksigner.jar" verify MacDroid.apk
mkdir -p module/manifest module/dex
"$bt/aapt2" link --proto-format --rename-manifest-package dev.macdroid.s21 -o proto.zip -I "$jar" --manifest app/AndroidManifest.xml --version-code "$version_code" --version-name "$app_version" res.zip
unzip -qo proto.zip -d module
mv module/AndroidManifest.xml module/manifest/
cp dex/*.dex module/dex/
cp -R lib assets module/
(cd module && zip -qr ../module.zip .)
java -jar "$bundletool" build-bundle --modules=module.zip --output=MacDroid.aab
jarsigner -keystore "$KEY_DIR/macdroid.jks" -storepass:file "$KEY_DIR/pass" MacDroid.aab local
jarsigner -verify MacDroid.aab
java -jar "$bundletool" validate --bundle=MacDroid.aab
mkdir -p "$repo_root/outputs"
cp MacDroid.apk "$repo_root/outputs/MacDroid-$app_version.apk"
cp MacDroid.aab "$repo_root/outputs/MacDroid-$app_version.aab"
