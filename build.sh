#!/bin/bash
# DocReader build without Gradle: aapt2 + javac + d8 + zipalign + apksigner
set -e
ROOT="$(cd "$(dirname "$0")" && pwd)"
TOOLS="$HOME/workspace/tools/android"
export JAVA_HOME="$TOOLS/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$TOOLS/sdk/build-tools/34.0.0"
AJAR="$TOOLS/sdk/platforms/android-34/android.jar"
OUT="$ROOT/build"
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/res"
"$BT/aapt2" compile --dir "$ROOT/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$AJAR" \
  --manifest "$ROOT/AndroidManifest.xml" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 2 --version-name 2.0.0 \
  "$OUT/res.zip"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 11 -target 11 \
  -classpath "$AJAR" -d "$OUT/classes" \
  "$ROOT"/src/com/nooralhakami/docreader/*.java
"$BT/d8" --lib "$AJAR" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')
cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex && cd "$ROOT"
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
KS="$TOOLS/docreader.keystore"
if [ ! -f "$KS" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -alias docreader \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass ${DOCREADER_KS_PASS:?set DOCREADER_KS_PASS} -keypass ${DOCREADER_KS_PASS:?set DOCREADER_KS_PASS} \
    -dname "CN=DocReader, O=Noor, C=SA"
fi
mkdir -p "$HOME/workspace/your_files/pdf-reader-app"
FINAL="$HOME/workspace/your_files/pdf-reader-app/DocReader-2.0.0-release.apk"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:${DOCREADER_KS_PASS:?set DOCREADER_KS_PASS} \
  --key-pass pass:${DOCREADER_KS_PASS:?set DOCREADER_KS_PASS} --out "$FINAL" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose "$FINAL"
"$BT/aapt2" dump badging "$FINAL" | head -6
ls -lh "$FINAL"
