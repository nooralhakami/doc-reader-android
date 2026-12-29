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

## 4. Canonical Signing Key Identity (Unified Across Local, `build.sh`, CI & Release)

> **Warning:** Never install an APK signed with a different key — Android rejects it with "App not installed / package conflicts" («حزمة التثبيت لا تطابق»).

| Field | Public Value (No Secrets) |
|---|---|
| Keystore filename (outside Git) | `docreader-release.jks` |
| Key Alias | `docreader-release` |
| Algorithm / Schemes | RSA-2048 · APK Signature Scheme v2 + v3 |
| Certificate DN | `CN=DocReader, OU=Mobile, O=NoorAlhakami, L=Riyadh, ST=Riyadh, C=SA` |
| Certificate SHA-256 | `923f847516b08b38874e8379007df4e89bf9688e64a60667894d9ff5e5adffb6` |
| Certificate SHA-1 | `0566015d697e6e388ce764937f5217d8ab9e4e68` |

Prior differently-signed builds:
- Java/`build.sh` prototype (`816a954` / `9676e2f`): `alias: docreader`, DN `CN=DocReader, O=Noor, C=SA`, APK SHA-256 `565cfcb9d0726089c59d53ea6a0ef6f77ae7a9eee333cbde0af57b13e0e3b587`. (`build.sh` is now unified to require `docreader-release.jks` and refuses to auto-generate a random key.)
- Debug builds (`CN=Android Debug`, e.g. local VM cert SHA-256 `5739ba49a13523cea688ba013180ab0388e11486d692637d338b41a306815db5`): Gradle `:app` debug uses `com.nooralhakami.docreader.debug` so it installs side-by-side with the official release.
- Unsigned `DocReader-1.0.0-release-unsigned.apk`: removed from Release `v1.0.0`.

**One-time migration step:** uninstall any previous build signed with a different key once, then install the official `DocReader-1.0.0-release.apk`. User files stay untouched on storage (SAF in-place access).

## 5. Direct Sideload Verification (Android 8.0–16)

```bash
# Unified gate: size (<= 15 MB), zero forbidden permissions, and canonical cert SHA-256
./scripts/verify_release_apk.sh DocReader-1.0.0-release.apk

# Install via ADB on device or emulator
adb install -r DocReader-1.0.0-release.apk
```

On the phone itself (WhatsApp / Downloads): tap `DocReader-1.0.0-release.apk`, allow "Install unknown apps" for the source app if prompted, and confirm install. No Play Store or internet connection is required.

