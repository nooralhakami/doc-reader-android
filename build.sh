#!/bin/bash
# DocReader build without Gradle: aapt2 + javac + d8 + zipalign + apksigner
# NOTE: Uses the SAME unified signing key & env vars as Gradle (:app) and CI.
set -e
ROOT="$(cd "$(dirname "$0")" && pwd)"
TOOLS="${DOCREADER_TOOLS:-$HOME/workspace/tools/android}"
export JAVA_HOME="${JAVA_HOME:-$TOOLS/jdk17}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="${ANDROID_HOME:-$TOOLS/sdk}/build-tools/34.0.0"
AJAR="${ANDROID_HOME:-$TOOLS/sdk}/platforms/android-34/android.jar"
OUT="$ROOT/build"
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/res" "$OUT/gen"
"$BT/aapt2" compile --dir "$ROOT/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$AJAR" \
  --manifest "$ROOT/AndroidManifest.xml" \
  -A "$ROOT/assets" \
  --extra-packages io.noties.markwon:io.noties.markwon.ext.tables \
  --java "$OUT/gen" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 6 --version-name 1.0.0 \
  "$OUT/res.zip"
LIBS=$(ls "$ROOT"/libs/*.jar | tr '\n' ':')
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 11 -target 11 \
  -classpath "$AJAR:$LIBS" -d "$OUT/classes" \
  "$ROOT"/src/com/nooralhakami/docreader/*.java $(find "$OUT/gen" -name '*.java')
"$BT/d8" --lib "$AJAR" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') "$ROOT"/libs/*.jar
cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex && cd "$ROOT"
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# Unified signing config (matches Gradle :app, CI, and Release)
EXPECTED_CERT_SHA256="923f847516b08b38874e8379007df4e89bf9688e64a60667894d9ff5e5adffb6"
KS="${KEYSTORE_FILE:-${DOCREADER_KEYSTORE:-$HOME/.keys/docreader-release.jks}}"
ALIAS="${KEY_ALIAS:-docreader-release}"
STORE_PASS="${KEYSTORE_PASSWORD:-${DOCREADER_KS_PASS:-}}"
KEY_PASS="${KEY_PASSWORD:-$STORE_PASS}"

if [ -z "$STORE_PASS" ]; then
  echo "ERROR: Set KEYSTORE_PASSWORD (or DOCREADER_KS_PASS)." >&2
  exit 1
fi

if [ ! -f "$KS" ]; then
  if [ "${ALLOW_NEW_KEYSTORE:-0}" = "1" ]; then
    "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -alias "$ALIAS" \
      -keyalg RSA -keysize 2048 -validity 9125 \
      -storepass "$STORE_PASS" -keypass "$KEY_PASS" \
      -dname "CN=DocReader, OU=Mobile, O=NoorAlhakami, L=Riyadh, ST=Riyadh, C=SA"
  else
    echo "ERROR: Unified release keystore not found at: $KS" >&2
    echo "Generating a new random keystore would break upgrades with 'حزمة التثبيت لا تطابق'." >&2
    echo "Provide the canonical docreader-release.jks keystore (alias: $ALIAS), or set ALLOW_NEW_KEYSTORE=1 only for isolated testing." >&2
    exit 1
  fi
fi

mkdir -p "${DOCREADER_OUT:-$HOME/workspace/your_files/pdf-reader-app}"
FINAL="${DOCREADER_OUT:-$HOME/workspace/your_files/pdf-reader-app}/DocReader-1.0.0-release.apk"
"$BT/apksigner" sign --ks "$KS" --ks-key-alias "$ALIAS" \
  --ks-pass "pass:$STORE_PASS" --key-pass "pass:$KEY_PASS" \
  --out "$FINAL" "$OUT/aligned.apk"
CERT_OUT=$("$BT/apksigner" verify --verbose --print-certs "$FINAL")
echo "$CERT_OUT"
if [ "${ALLOW_NEW_KEYSTORE:-0}" != "1" ]; then
  ACTUAL_CERT=$(printf '%s\n' "$CERT_OUT" | awk -F': ' '/Signer #1 certificate SHA-256 digest:/ {print tolower($2)}' | tr -d ' \r')
  if [ "$ACTUAL_CERT" != "$EXPECTED_CERT_SHA256" ]; then
    echo "ERROR: Signing certificate mismatch! Expected $EXPECTED_CERT_SHA256, got $ACTUAL_CERT" >&2
    exit 1
  fi
fi
"$BT/aapt2" dump badging "$FINAL" | head -6
ls -lh "$FINAL"
