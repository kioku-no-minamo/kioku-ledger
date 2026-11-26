#!/data/data/com.termux/files/usr/bin/bash
# Coinbook — 手动构建链（无需 Gradle/网络）
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
SDK="$HOME/android-sdk"
PLATFORM="$SDK/platforms/android-35/android.jar"
BT="$SDK/build-tools/35.0.0"
STDLIB="/data/data/com.termux/files/usr/opt/kotlin/lib/kotlin-stdlib.jar"
KEYSTORE="$HOME/.android/debug.keystore"
OUT="$PROJ/build"
MIN_SDK=26
TARGET_SDK=36
VERSION_NAME="$(grep -oP '(?<=android:versionName=")[^"]+' "$PROJ/app/src/main/AndroidManifest.xml" | head -1 || true)"
VERSION_NAME="${VERSION_NAME:-1.0}"
FILTER='jansi|Failed to load native library|WARNING:'

echo "==> clean"
rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "==> aapt2 compile"
find "$PROJ/app/src/main/res" -type f -name '*.xml' -print0 \
  | xargs -0 -n1 aapt2 compile -o "$OUT/res"

echo "==> aapt2 link"
aapt2 link -o "$OUT/base.apk" \
  -I "$PLATFORM" \
  --manifest "$PROJ/app/src/main/AndroidManifest.xml" \
  --java "$OUT/gen" \
  --min-sdk-version $MIN_SDK \
  --target-sdk-version $TARGET_SDK \
  --auto-add-overlay \
  $(find "$OUT/res" -name '*.flat' -print)

echo "==> javac (R.java)"
javac -source 17 -target 17 -nowarn -encoding UTF-8 \
  -classpath "$PLATFORM" -d "$OUT/classes" \
  $(find "$OUT/gen" -name '*.java') 2>&1 | grep -Ev 'bootstrap class path|source value 17|target value 17|suppress this warning' || true

echo "==> kotlinc"
if kotlinc -jvm-target 17 -nowarn \
    -classpath "$PLATFORM:$OUT/classes" \
    -d "$OUT/classes" \
    $(find "$PROJ/app/src/main/java" -name '*.kt') > "$OUT/kotlinc.log" 2>&1; then
  grep -Ev "$FILTER" "$OUT/kotlinc.log" || true
else
  echo "---- kotlinc 错误 ----"
  grep -Ev "$FILTER" "$OUT/kotlinc.log" || true
  echo "!! Kotlin 编译失败"
  exit 1
fi
grep -Ev "$FILTER" "$OUT/kotlinc.log" || true

if [ ! -f "$OUT/classes/dev/m/coinbook/MainActivity.class" ]; then
  echo "!! 缺少 MainActivity.class，编译未完成"
  exit 1
fi

echo "==> d8"
find "$OUT/classes" -name '*.class' > "$OUT/classlist.txt"
echo "classes: $(wc -l < "$OUT/classlist.txt")"
d8 --release --min-api $MIN_SDK --lib "$PLATFORM" \
   --output "$OUT/dex" $(cat "$OUT/classlist.txt") "$STDLIB"

echo "==> package"
cp "$OUT/base.apk" "$OUT/app-unsigned.apk"
( cd "$OUT/dex" && zip -q -u "$OUT/app-unsigned.apk" classes.dex )
zipalign -f -p 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"

echo "==> sign"
APK="$PROJ/Coinbook-$VERSION_NAME.apk"
rm -f "$APK"
"$BT/apksigner" sign \
  --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey \
  --min-sdk-version $MIN_SDK \
  --out "$APK" "$OUT/app-aligned.apk"
"$BT/apksigner" verify --min-sdk-version $MIN_SDK "$APK"

echo "==> done: $APK ($(du -h "$APK" | cut -f1))"
