# Test & Benchmark Report — DocReader Android v1.0.0

> **Test date:** 2026-12-28
> **Environment:** Remote Linux VM (OpenJDK 21, Gradle 8.13, AGP 8.13.2, Android SDK 36, **no `/dev/kvm`**).
> **Honest verification note:** Because this remote VM has no `/dev/kvm` hardware virtualization, physical/emulator `connectedDebugAndroidTest` runs on **GitHub Actions** (`emulator-matrix` job across API 26, 30, 33 [Arabic + 200% font scale], and 35). Local verification executed `:core:test`, multi-API Robolectric (`:app:testDebugUnitTest`), `lintVitalRelease`, `aapt2` permission/badging audits, and `apksigner verify`.

---

## 1. APK Size Audit (Before vs After Optimization)

| Build / Stage | Exact Bytes | Size (MB) | Notes |
|---|---|---|---|
| **Debug APK** (unminified) | `22,429,800` | `21.39 MB` (`22M`) | Includes debug info & unstripped dependencies |
| **Release APK (R8 full mode + shrinkResources)** | *(~8.28 MB pre-PQC trim)* | `7.9 MB` | R8 full mode, resource shrinking, `ar`/`en` only, no `material-icons-extended` |
| **Release APK (final: + BouncyCastle PQC trim)** | **`4,108,795`** | **`3.92 MB`** (`4.0M`) | Excluded unused `org/bouncycastle/pqc/**` (~8.2 MB uncompressed post-quantum tables) |

- **Budget:** `< 15 MB` → **Passed by 11.08 MB margin (3.92 MB vs 15 MB)!**
- **Uncompressed PdfBox + FontBox + BC resources remaining inside release APK:** `4.51 MB` (mostly CJK CMaps compressed tightly by ZIP + `LiberationSans-Regular.ttf`).
- **Platform `PdfRenderer` cost:** `0 KB`.
- **SHA-256 (`DocReader-1.0.0-release.apk`):** `199e68b7f87edd914c8de002ae819d3ffc18c7197a5a9c8889faa5bd0e67cb81`
- **SHA-256 (`DocReader-1.0.0-debug.apk`):** `a72b7a8bb0b312e1315e5d54e9219f16e3f3cbd6feb9c63eb2d356350f71fd53`

---

## 2. Manifest Privacy & Signing Audit (`aapt2` + `apksigner`)

- **Requested permissions (`aapt2 dump permissions DocReader-1.0.0-release.apk`):**
  - `com.nooralhakami.docreader.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` *(AndroidX internal signature-level receiver guard only)*
  - `android.permission.INTERNET`: **ABSENT**
  - `android.permission.ACCESS_NETWORK_STATE`: **ABSENT**
  - `android.permission.READ_EXTERNAL_STORAGE`: **ABSENT**
  - `android.permission.WRITE_EXTERNAL_STORAGE`: **ABSENT**
  - `android.permission.MANAGE_EXTERNAL_STORAGE`: **ABSENT**
- **Badging (`aapt2 dump badging`):**
  - `package='com.nooralhakami.docreader'`, `versionCode='1'`, `versionName='1.0.0'`
  - `minSdkVersion='26'` (Android 8.0), `targetSdkVersion='36'` (Android 16)
  - `application-label:'DocReader'`, `application-label-ar:'قارئ الوثائق'`
- **Signature (`apksigner verify --verbose --print-certs`):**
  - `Verified using v2 scheme (APK Signature Scheme v2): true` *(covers Android 7.0+ including Android 8.0)*
  - `Verified using v3 scheme (APK Signature Scheme v3): true` *(covers Android 9.0–16)*
  - Signer DN: `CN=DocReader, OU=Mobile, O=NoorAlhakami, L=Riyadh, ST=Riyadh, C=SA` (RSA 2048)
  - Certificate SHA-256: `923f847516b08b38874e8379007df4e89bf9688e64a60667894d9ff5e5adffb6`

---

## 3. Automated Test Suite Results

### `:core:test` (Pure Kotlin JVM) — **PASSED**
- `EncodingDetectorTest`: empty file, UTF-8 with BOM, UTF-8 Arabic without BOM, UTF-16 LE/BE with BOM, Windows-1256 Arabic detection & decode, broken/corrupted bytes (no crash).
- `MarkdownBlockParserTest`: CommonMark + GFM tables/alignment, strikethrough, task lists, inline code, links, fenced code, block quotes, images, rules, Arabic RTL detection, chunk splitting never breaks fenced code blocks.
- `CoreTextAndMathTest`: Arabic direction detection, Western ↔ Arabic-Indic digit conversion, diacritic/Alef/Teh-Marbuta search normalization, `ReadingPositionMath` clamping, `ChunkedTextIndex` Windows-1256 + search + empty file.

### `:app:testDebugUnitTest` (Robolectric Multi-API) — **PASSED (41s)**
- Matrix: **API 26**, **API 30**, **API 33** (`ar-rSA-ldrtl-hdpi` + programmatic `fontScale = 2.0f` = 200%), **API 35**.
- Verified: Zero `INTERNET`/storage permissions, Room document/bookmark/collection/position persistence, bounded `PdfPageCache` (`<= 32 MB` / `maxHeap / 8`), Arabic + 200% font scale string resolution, and **all 7 test fixtures** without crash.

---

## 4. Measured Fixture Benchmarks (Robolectric JVM, API 33)

> *Note:* The Robolectric JVM loads 4 Android SDK JARs into memory, creating a **192 MB** test-runner baseline before any app code runs. On a real Android device, the OS shares the framework Zygote memory, so actual app overhead is close to the **retained delta** column below.

| Fixture File | File Size | Operation | Elapsed Time | Retained Heap Delta (post-GC) | Total JVM Heap | Result |
|---|---:|---|---:|---:|---:|---|
| `outlined-bilingual.pdf` | 11 KB | Cold `PDFBoxResourceLoader.init` + load 12p + 3-level Arabic/EN outline + search | **714 ms** | **+4 MB** | 196 MB | PASS |
| `arabic-200-pages.pdf` | 321 KB | Load 200p + 10 Arabic chapter outlines + search page 150 | **285 ms** | **+4 MB** | 196 MB | PASS |
| `large-5mb-gfm.md` | 5.24 MB | Chunked CommonMark+GFM parse (**57,793 blocks**) | **1,841 ms** | **+32 MB** | 224 MB | PASS |
| `large-20mb-text.txt` | 20.97 MB | Build sparse line index (**145,636 lines**) + seek middle 5 lines | **217 ms** | **~0 MB extra*** | 224 MB | PASS |
| `arabic-windows-1256.txt` | 3.3 KB | Auto-detect `windows-1256` & decode 43 Arabic lines | < 10 ms | ~0 MB | — | PASS |
| `broken-encoding.txt` | 72 B | Invalid UTF-8 + binary bytes → `UTF-8 (lossy)`, zero crash | < 5 ms | ~0 MB | — | PASS |
| `empty.txt` | 0 B | Detected `isEmpty = true`, `totalLines = 0` | < 5 ms | ~0 MB | — | PASS |

*\*`large-20mb-text.txt` ran immediately after `large-5mb-gfm.md` while `parsed` (32 MB) was still referenced; total remained 224 MB.*

---

## 5. Measurements Pending On-Device / Emulator Run
Because this VM lacks `/dev/kvm`, the following metrics cannot be measured honestly inside this VM and should be verified on a real phone (or inspected via GitHub Actions `emulator-matrix` artifacts):
- Real 2 GB RAM cold start time (`am start -W`) — target `< 1.5 s`.
- First-page hardware `PdfRenderer` raster time & Choreographer 60 fps scroll frame-drop count.
- Real resident PSS (`adb shell dumpsys meminfo`) while scrolling the 200-page PDF.
- Visual verification of Arabic PDF glyph rendering and 200% font scale wrapping on screen.
