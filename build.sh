#!/bin/sh
# 切切开手电 —— 手动工具链构建（无 Gradle）
set -e
PROJ="$(cd "$(dirname "$0")" && pwd)"
SRC="$PROJ/app/src/main"
BUILD="$PROJ/build"
if [ -z "$JAVA_HOME" ] && [ -d "$HOME/workspace/virtualstage/build-env/jdk21" ]; then
  JAVA_HOME="$HOME/workspace/virtualstage/build-env/jdk21"
fi
if [ -z "$ANDROID_HOME" ]; then
  if [ -d "$HOME/workspace/virtualstage/build-env/sdk" ]; then
    ANDROID_HOME="$HOME/workspace/virtualstage/build-env/sdk"
  else
    ANDROID_HOME="$HOME/Android/Sdk"
  fi
fi
BUILD_TOOLS="$ANDROID_HOME/build-tools/36.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-36/android.jar"
KS="$PROJ/build-env/chop-torch.keystore"
VERSION_CODE=46
VERSION_NAME=1.0.1
OUT_APK="$PROJ/切切开手电-$VERSION_NAME.apk"
export PATH="$JAVA_HOME/bin:$BUILD_TOOLS:$PATH"
export LANG=C.UTF-8 LC_ALL=C.UTF-8

if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias chop -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Chop Torch,O=Chop,C=CN"
fi

# Detector unit tests (pure Java, synthetic traces)
rm -rf "$BUILD"
mkdir -p "$BUILD/test-classes" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"
javac -encoding UTF-8 -d "$BUILD/test-classes" \
  "$SRC/java/cn/chop/torch/ChopDetector.java" "$PROJ/test/DetectorTest.java"
java -cp "$BUILD/test-classes" DetectorTest

aapt2 compile --dir "$SRC/res" -o "$BUILD/res.zip"
aapt2 link -o "$BUILD/base.apk" -I "$ANDROID_JAR" \
  --manifest "$SRC/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --min-sdk-version 33 --target-sdk-version 35 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  "$BUILD/res.zip"

find "$SRC/java" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
javac --release 17 -encoding UTF-8 \
  -cp "$ANDROID_JAR" \
  -d "$BUILD/classes" @"$BUILD/sources.txt"

d8 --lib "$ANDROID_JAR" --min-api 33 --output "$BUILD/dex" \
  $(find "$BUILD/classes" -name '*.class')

cp "$BUILD/base.apk" "$BUILD/app.apk"
cd "$BUILD/dex" && zip -q "$BUILD/app.apk" classes.dex && cd "$PROJ"

zipalign -p -f 4 "$BUILD/app.apk" "$BUILD/aligned.apk"
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT_APK" "$BUILD/aligned.apk"
apksigner verify --print-certs "$OUT_APK" | head -3
aapt2 dump badging "$OUT_APK" | head -8
ls -la "$OUT_APK"
sha256sum "$OUT_APK"
echo "BUILD OK"
