#!/bin/bash
set -euo pipefail
src=$(cd "$(dirname "$0")" && pwd)
# Packaging is only enabled after a real, reviewed Xcode 27 test on the target.
: "${XCODE_TEST_LOG:?Provide a verified device build log before packaging}"
if grep -qi 'simulation' "$XCODE_TEST_LOG" || ! grep -Eq '^Xcode 27([.]|$)' "$XCODE_TEST_LOG" ||
    ! grep -Fq '** BUILD SUCCEEDED **' "$XCODE_TEST_LOG"; then
    echo "Real Xcode 27 build evidence required" >&2
    exit 1
fi
cd "${SDK_WORK:?external build directory}"
bundletool="${BUNDLETOOL:?Provide bundletool 1.18.3 as an absolute path}"
echo "a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29  $bundletool" | shasum -a 256 -c -
export JAVA_HOME=$(pwd)/$(ls -d jdk-17* | head -1)/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
bt="$PWD/android-16"
jar="$PWD/android-37.0/android.jar"
echo 'fe09ed677e39ade857a7fcdc4a50fac3e3dc64bb1caf2463c54512341d35998c  base.apk' | shasum -a 256 -c -
build=$(mktemp -d "$PWD/build.XXXXXX")
cd "$build"
tar xzf "$src/iDroid-v0.10.tar.gz" --strip-components 1 --include '*/app/*'
python3 "$src/prepare.py"
mkdir classes hidden dex gen
"$bt/aapt2" compile --dir app/res -o res.zip
"$bt/aapt2" link --rename-manifest-package dev.macdroid.s21 -o app.apk -I "$jar" --manifest app/AndroidManifest.xml --java gen --version-code 4 --version-name 0.3 res.zip
javac --release 8 -cp "$jar" -d hidden $(find app/hidden-api -name '*.java')
javac --release 8 -cp "$jar:hidden:app/libs/runtime/*" -d classes $(find app/src gen -name '*.java')
find classes -name '*.class' > dex.txt
ls app/libs/runtime/*.jar >> dex.txt
java -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --lib "$jar" --min-api 26 --output dex @dex.txt
unzip -qo ../base.apk 'assets/*' 'lib/*'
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
"$bt/aapt2" link --proto-format --rename-manifest-package dev.macdroid.s21 -o proto.zip -I "$jar" --manifest app/AndroidManifest.xml --version-code 4 --version-name 0.3 res.zip
unzip -qo proto.zip -d module
mv module/AndroidManifest.xml module/manifest/
cp dex/*.dex module/dex/
cp -R lib assets module/
(cd module && zip -qr ../module.zip .)
java -jar "$bundletool" build-bundle --modules=module.zip --output=MacDroid.aab
jarsigner -keystore "$KEY_DIR/macdroid.jks" -storepass:file "$KEY_DIR/pass" MacDroid.aab local
jarsigner -verify MacDroid.aab
java -jar "$bundletool" validate --bundle=MacDroid.aab
cp MacDroid.apk MacDroid.aab "$src/../"
