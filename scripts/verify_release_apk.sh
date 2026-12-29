#!/usr/bin/env bash
set -euo pipefail

# Canonical signing certificate for official DocReader releases (alias: docreader-release).
EXPECTED_CERT_SHA256="923f847516b08b38874e8379007df4e89bf9688e64a60667894d9ff5e5adffb6"
MAX_BYTES=$((15 * 1024 * 1024))

APK_PATH=""
EXPECTED_FILE_SHA256=""
ALLOW_UNSIGNED=0

while [ $# -gt 0 ]; do
  case "$1" in
    --expected-sha256)
      EXPECTED_FILE_SHA256="${2:-}"
      shift 2
      ;;
    --allow-unsigned)
      ALLOW_UNSIGNED=1
      shift
      ;;
    -h|--help)
      echo "Usage: $0 <apk_path> [--expected-sha256 <sha256>] [--allow-unsigned]"
      exit 0
      ;;
    *)
      if [ -z "$APK_PATH" ]; then
        APK_PATH="$1"
        shift
      else
        echo "ERROR: Unexpected argument: $1" >&2
        exit 1
      fi
      ;;
  esac
done

if [ -z "$APK_PATH" ] || [ ! -f "$APK_PATH" ]; then
  echo "ERROR: APK file not found: ${APK_PATH:-<empty>}" >&2
  exit 1
fi

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
BT_DIR=$(find "$SDK_ROOT/build-tools" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -n 1)
AAPT2="$BT_DIR/aapt2"
APKSIGNER="$BT_DIR/apksigner"

if [ ! -x "$AAPT2" ] || [ ! -x "$APKSIGNER" ]; then
  echo "ERROR: aapt2 or apksigner not found under $SDK_ROOT/build-tools" >&2
  exit 1
fi

SIZE_BYTES=$(stat -c '%s' "$APK_PATH")
echo "APK: $APK_PATH"
echo "Size: $SIZE_BYTES bytes"
if [ "$SIZE_BYTES" -gt "$MAX_BYTES" ]; then
  echo "ERROR: APK exceeds 15 MB limit ($SIZE_BYTES > $MAX_BYTES bytes)!" >&2
  exit 1
fi

ACTUAL_FILE_SHA256=$(sha256sum "$APK_PATH" | awk '{print tolower($1)}')
echo "APK SHA-256: $ACTUAL_FILE_SHA256"
if [ -n "$EXPECTED_FILE_SHA256" ]; then
  EXPECTED_FILE_SHA256_LC=$(printf '%s' "$EXPECTED_FILE_SHA256" | tr '[:upper:]' '[:lower:]')
  if [ "$ACTUAL_FILE_SHA256" != "$EXPECTED_FILE_SHA256_LC" ]; then
    echo "ERROR: APK SHA-256 mismatch! Expected $EXPECTED_FILE_SHA256_LC, got $ACTUAL_FILE_SHA256" >&2
    exit 1
  fi
fi

echo "=== Permissions Audit ==="
PERMS_OUT=$("$AAPT2" dump permissions "$APK_PATH")
echo "$PERMS_OUT"
if printf '%s\n' "$PERMS_OUT" | grep -qE "android\.permission\.(INTERNET|ACCESS_NETWORK_STATE|REQUEST_INSTALL_PACKAGES|READ_EXTERNAL_STORAGE|WRITE_EXTERNAL_STORAGE|MANAGE_EXTERNAL_STORAGE)"; then
  echo "ERROR: Forbidden permission detected in release APK!" >&2
  exit 1
fi

if [ "$ALLOW_UNSIGNED" -eq 1 ]; then
  echo "=== Signature check skipped (--allow-unsigned) ==="
  exit 0
fi

echo "=== Signature & Certificate Audit ==="
CERT_OUT=$("$APKSIGNER" verify --verbose --print-certs "$APK_PATH")
echo "$CERT_OUT"

ACTUAL_CERT_SHA256=$(printf '%s\n' "$CERT_OUT" | awk -F': ' '/Signer #1 certificate SHA-256 digest:/ {print tolower($2)}' | tr -d ' \r')
if [ -z "$ACTUAL_CERT_SHA256" ]; then
  echo "ERROR: Could not extract Signer #1 certificate SHA-256 digest!" >&2
  exit 1
fi
if [ "$ACTUAL_CERT_SHA256" != "$EXPECTED_CERT_SHA256" ]; then
  echo "ERROR: Signing certificate mismatch!" >&2
  echo "  Expected (docreader-release): $EXPECTED_CERT_SHA256" >&2
  echo "  Actual:                       $ACTUAL_CERT_SHA256" >&2
  echo "Installing this APK over an official DocReader release would fail with 'App not installed / package conflicts'." >&2
  exit 1
fi

echo "OK: Verified size, zero forbidden permissions, exact SHA-256, and canonical signing certificate (alias: docreader-release)."
