# Signing & Release Guide — DocReader Android

> **Never commit `*.jks`, `*.keystore`, or `keystore.properties` to Git.** They are already blocked in `.gitignore`.

## 1. Generating a Release Keystore (One-Time)

```bash
keytool -genkeypair -v \
  -keystore "$HOME/.keys/docreader-release.jks" \
  -alias docreader-release \
  -keyalg RSA \
  -keysize 2048 \
  -validity 9125 \
  -dname "CN=DocReader, OU=Mobile, O=NoorAlhakami, L=Riyadh, S=Riyadh, C=SA"
```

Keep a secure backup of `docreader-release.jks` and its password outside the repository so future updates can be installed cleanly over v1.0.0.

## 2. Signing Locally via Environment Variables

```bash
export KEYSTORE_FILE="$HOME/.keys/docreader-release.jks"
export KEYSTORE_PASSWORD="<your-store-password>"
export KEY_ALIAS="docreader-release"
export KEY_PASSWORD="<your-key-password>"

./gradlew :app:assembleRelease
```

Alternatively, copy `keystore.properties.example` to `keystore.properties` (gitignored):

```properties
storeFile=/absolute/path/to/docreader-release.jks
storePassword=<your-store-password>
keyAlias=docreader-release
keyPassword=<your-key-password>
```

## 3. Signing in GitHub Actions (No Exposed Secrets)

Add these 4 repository secrets under **Settings → Secrets and variables → Actions**:
1. `RELEASE_KEYSTORE_BASE64` — output of `base64 -w0 docreader-release.jks`
2. `RELEASE_KEYSTORE_PASSWORD`
3. `RELEASE_KEY_ALIAS` (`docreader-release`)
4. `RELEASE_KEY_PASSWORD`

If those secrets are not set, the CI workflow still builds the debug APK (debug-signed and directly installable for testing) and an unsigned release APK without exposing any credentials.

## 4. Direct Sideload Verification (Android 8.0–16)

```bash
# Verify v1 + v2 + v3 APK signatures
apksigner verify --verbose --print-certs DocReader-1.0.0-release.apk

# Verify ZERO INTERNET and ZERO broad storage permissions
aapt2 dump permissions DocReader-1.0.0-release.apk

# Install via ADB on device or emulator
adb install -r DocReader-1.0.0-release.apk
```

On the phone itself (WhatsApp / Downloads): tap `DocReader-1.0.0-release.apk`, allow "Install unknown apps" for the source app if prompted, and confirm install. No Play Store or internet connection is required.
