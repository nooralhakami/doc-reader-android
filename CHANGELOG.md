# Changelog

All notable changes to **DocReader Android (قارئ الوثائق)** are documented here.

## [1.0.0] - 2026-12-29 (Material 3 Expressive, Download Site & Update Foundation)

### Added & Improved
- **Material 3 Expressive (2027) UI polish** (`material3:1.4.0`, zero extra dependencies):
  - Replaced deprecated `TabRow` in `LibraryScreen` with `PrimaryTabRow` (and `PrimaryScrollableTabRow` automatically at `fontScale >= 1.4f` up to `200%`) with rounded `TabRowDefaults.PrimaryIndicator`.
  - Added `DocReaderExpressiveShapes` and Arabic-friendly `DocReaderTypography` in `ReaderTheme.kt`.
  - Added opt-in **Dynamic Color** on Android 12+ (`useDynamicColor = false` by default to preserve Paper/Sepia/Night/True Black consistency).
  - Added **Expressive Motion** toggle (`useExpressiveMotion = true` by default) controlling lightweight `180 ms` tab transitions for 2 GB RAM devices.
  - Added TalkBack `heading()` semantics on section titles, `mergeDescendants = true` on cards and document row info areas (action buttons remain independently focusable at `>= 48 dp`), tonal offline pill badge, and Updates & About header icon.
- **Privacy-first optional & forced update foundation** (zero `INTERNET`, zero `REQUEST_INSTALL_PACKAGES` in `:app`):
  - Pure-Kotlin `:core` `SemanticVersion`, `UpdateManifest`, `UpdateManifestParser`, and `UpdatePolicyEvaluator` (`DisabledByPrivacyDefault`, `UpToDate`, `OptionalUpdate`, `ForcedUpdate`) with 7 unit tests.
  - `UpdatesBottomSheet`, `OptionalUpdateDialog`, and `ForcedUpdateDialog` (opt-in OFF by default, browser `ACTION_VIEW` + local SAF `update.json` inspection, SHA-256 copy button, no silent forcing).
  - Synced `update.json` and `docs/update.json` with verified `v1.0.0` release APK SHA-256 and canonical + legacy fields.
- **Arabic RTL download site (`docs/`):**
  - Self-contained `docs/index.html`, `docs/icon.svg`, `docs/update.json`, and `docs/.nojekyll` with zero tracking, zero ads, zero external CDNs, SHA-256 copy button, requirements, sideload instructions, and changelog.
- **CI & Release automation:**
  - Fixed all 4 emulator matrix jobs by extracting inline shell commands into `scripts/run_instrumented.sh`.
  - Added `.github/workflows/release-assets.yml` (`contents: write`) to build APKs on GitHub Actions runners and attach them + `SHA256SUMS.txt` to GitHub Releases without storing secrets in the repo.
- **Documentation:**
  - Added `docs/UI_2027_AUDIT.md` and `docs/UPDATE_MECHANISM.md`; updated `README.md` and `docs/TEST_REPORT.md`.

### Baseline (2026-12-28)
- **Zero-permission offline architecture:** zero `INTERNET` permission, zero storage permissions (SAF only), zero ads/analytics/accounts/Firebase, `largeHeap="false"`.
- **Arabic-first (RTL) experience:** automatic direction detection + manual RTL/LTR override, Arabic-Indic (`٠-٩`) / Western (`0-9`) digit toggle, diacritic/Alef/presentation-form search normalization, BiDi punctuation isolation, full Arabic & English string resources.
- **Library, PDF, Markdown & TXT readers:** Room cache, Continue Reading, Folders/Favorites/Collections, SAF pickers, `PdfRenderer` + bounded `RGB_565` LRU cache + `PdfBox-Android` lazy outline/search, CommonMark + GFM (`commonmark-java 0.33.0`) Rendered/Raw/Split, pure-Kotlin `EncodingDetector` + `ChunkedTextIndex` for 20 MB+ files, 4 reading themes, brightness edge gesture, Keep Screen On, TalkBack labels.
- **Testing & CI:** 7 deterministic test fixtures, `:core` unit tests (20 tests), multi-API Robolectric tests (18 tests across API 26/30/33/35, Arabic locale, 200% font scale, < 256 MB memory ceiling), instrumented UI test suite.
