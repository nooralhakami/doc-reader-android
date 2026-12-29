# Test & Benchmark Report — DocReader Android v1.0.0

> **Test date:** 2026-12-29 (updated after Material 3 Expressive UI polish & opt-in update foundation)  
> **Environment:** Remote Linux VM (OpenJDK 21, Gradle 8.13, AGP 8.13.2, Android SDK 36, **no `/dev/kvm`**).  
> **Honest verification note:** Because this remote VM has no `/dev/kvm` hardware virtualization, physical/emulator `connectedDebugAndroidTest` runs on **GitHub Actions** (`emulator-matrix` job across API 26, 30, 33 [Arabic + 200% font scale], and 35 via `scripts/run_instrumented.sh`). Local verification executed `:core:test`, multi-API Robolectric (`:app:testDebugUnitTest`), `lintVitalRelease`, `aapt2` permission audits, and `apksigner verify`.

---

## 1. APK Size Audit (2026-12-29 Verified Rebuild)

| Build / Stage | Exact Bytes | Size (MB) | Notes |
|---|---|---|---|
| **Debug APK** (unminified) | `22,429,456` | `21.39 MB` | Includes debug info & unstripped dependencies |
| **Release APK (previous baseline, 2026-12-28)** | `4,108,795` | `3.92 MB` | R8 full mode + shrinkResources + BouncyCastle PQC trim |
| **Release APK (current v1.0.0, 2026-12-29)** | **`4,129,167`** | **`3.94 MB`** | + Material 3 Expressive UI + `:core` update engine (+20 KB only) |

- **Budget:** `< 15 MB` → **Passed by 11.06 MB margin (`3.94 MB` vs `15 MB`)!**
- **Platform `PdfRenderer` cost:** `0 KB`.
- **SHA-256 (`DocReader-1.0.0-release.apk`):** `ec49f935f325c0739eeedc52eecd970828825f6e0c74799a48f546885dcc243a`
- **SHA-256 (`DocReader-1.0.0-debug.apk`):** `55dd1c54863014edb09df2778e5eba62616471e854252184bbb536da255f49f5`

---

## 2. Manifest Privacy & Signing Audit (`aapt2` + `apksigner`)

- **Requested permissions (`aapt2 dump permissions DocReader-1.0.0-release.apk`):**
  - `com.nooralhakami.docreader.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` *(AndroidX internal signature-level receiver guard only)*
  - `android.permission.INTERNET`: **ABSENT**
  - `android.permission.ACCESS_NETWORK_STATE`: **ABSENT**
  - `android.permission.REQUEST_INSTALL_PACKAGES`: **ABSENT**
  - `android.permission.READ_EXTERNAL_STORAGE`: **ABSENT**
  - `android.permission.WRITE_EXTERNAL_STORAGE`: **ABSENT**
  - `android.permission.MANAGE_EXTERNAL_STORAGE`: **ABSENT**
- **Signature (`apksigner verify --verbose --print-certs`):**
  - `Verified using v2 scheme (APK Signature Scheme v2): true`
  - `Verified using v3 scheme (APK Signature Scheme v3): true`
  - Signer DN: `CN=DocReader, OU=Mobile, O=NoorAlhakami, L=Riyadh, ST=Riyadh, C=SA` (RSA 2048)
  - Certificate SHA-256: `923f847516b08b38874e8379007df4e89bf9688e64a60667894d9ff5e5adffb6`

---

## 3. Automated Test Suite Results (38 / 38 PASSED)

### `:core:test` (Pure Kotlin JVM — 4 suites, 20 tests, 0 failures)
- `EncodingDetectorTest` (6 tests, `0.198s`): empty file, UTF-8 with BOM, UTF-8 Arabic without BOM, UTF-16 LE/BE with BOM, Windows-1256 Arabic detection & decode, broken/corrupted bytes (no crash).
- `MarkdownBlockParserTest` (3 tests, `0.425s`): CommonMark + GFM tables/alignment, strikethrough, task lists, inline code, links, fenced code, block quotes, images, rules, Arabic RTL detection, chunk splitting.
- `CoreTextAndMathTest` (4 tests, `0.115s`): Arabic direction detection, Western ↔ Arabic-Indic digit conversion, diacritic/Alef/Teh-Marbuta search normalization, `ReadingPositionMath` clamping, `ChunkedTextIndex` Windows-1256 + search + empty file.
- `UpdatePolicyEvaluatorTest` (7 tests, `0.02s`): `SemanticVersion` comparison, disabled-by-default privacy guard, up-to-date, optional update, forced update (`minSupportedVersion` & `forceUpdate`), canonical + legacy `update.json` parsing.

### `:app:testDebugUnitTest` (Robolectric Multi-API — 1 suite, 18 tests, 0 failures, `59.045s`)
- Matrix: **API 26**, **API 30**, **API 33** (`ar-rSA-ldrtl-hdpi` + programmatic `fontScale = 2.0f` = 200%), **API 35**.
- Verified: Zero `INTERNET` / `ACCESS_NETWORK_STATE` / `REQUEST_INSTALL_PACKAGES` / storage permissions, `ReaderPreferences().updateCheckOptIn == false`, `useDynamicColor == false`, `../update.json` parsing & disabled policy default, Room persistence, bounded `PdfPageCache`, Arabic + 200% font scale strings, and **all 7 test fixtures** without crash.

---

## 4. Measured Fixture Benchmarks (Robolectric JVM, API 33, 2026-12-29)

> *Note:* The Robolectric JVM loads 4 Android SDK JARs into memory, creating a **192 MB** test-runner baseline before any app code runs. On a real Android device, the OS shares framework Zygote memory, so actual app overhead is close to the **retained delta** column below.

| Fixture File | File Size | Operation | Elapsed Time | Retained Heap Delta (post-GC) | Total JVM Heap | Result |
|---|---:|---|---:|---:|---:|---|
| `outlined-bilingual.pdf` | 11 KB | Cold `PDFBoxResourceLoader.init` + load 12p + 3-level Arabic/EN outline + search | **851 ms** | **+4 MB** | 196 MB | PASS |
| `arabic-200-pages.pdf` | 321 KB | Load 200p + 10 Arabic chapter outlines + search page 150 | **397 ms** | **+5 MB** | 197 MB | PASS |
| `large-5mb-gfm.md` | 5.24 MB | Chunked CommonMark+GFM parse (**57,793 blocks**) | **2,470 ms** | **+32 MB** | 224 MB | PASS |
| `large-20mb-text.txt` | 20.97 MB | Build sparse line index (**145,636 lines**) + seek middle 5 lines | **520 ms** | **+32 MB*** | 224 MB | PASS |
| `arabic-windows-1256.txt` | 3.3 KB | Auto-detect `windows-1256` & decode 43 Arabic lines | < 10 ms | ~0 MB | — | PASS |
| `broken-encoding.txt` | 72 B | Invalid UTF-8 + binary bytes → `UTF-8 (lossy)`, zero crash | < 5 ms | ~0 MB | — | PASS |
| `empty.txt` | 0 B | Detected `isEmpty = true`, `totalLines = 0` | < 5 ms | ~0 MB | — | PASS |

*\*`large-20mb-text.txt` ran immediately after `large-5mb-gfm.md` while `parsed` (32 MB) was still referenced; total heap stayed at 224 MB (< 256 MB ceiling).*

---

## 5. Measurements Pending On-Device / Emulator Run
Because this VM lacks `/dev/kvm`, the following metrics cannot be measured inside this VM and should be verified on a real phone (or via GitHub Actions `emulator-matrix` artifacts):
- Real 2 GB RAM cold start time (`am start -W`) — target `< 1.5 s`.
- First-page hardware `PdfRenderer` raster time & Choreographer 60 fps scroll frame-drop count.
- Real resident PSS (`adb shell dumpsys meminfo`) while scrolling the 200-page PDF.
- Visual verification of Arabic PDF glyph rendering and 200% font scale wrapping on screen.
