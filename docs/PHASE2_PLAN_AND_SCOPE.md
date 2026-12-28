# Phase 2 — Scope, Architecture, Library Catalog & Risk Plan

> **Product:** DocReader Android (قارئ الوثائق) v1.0.0
> **Package / Application ID:** `com.nooralhakami.docreader`
> **Target:** Android 8.0 (API 26) through Android 16 (API 36), optimized for 2 GB RAM / 720p / slow eMMC devices.
> **Hard rules:** Zero `INTERNET` permission · Zero broad storage permission · Zero ads/analytics/accounts/Firebase/telemetry · Free & offline forever · Arabic-first (RTL).

---

## 1. v1 Scope & Feature Matrix

| Area | Feature | Status | Notes |
|---|---|---|---|
| **Library** | Recents, Continue Reading row, Folders, Favorites, Tags/Collections, filename search | **In v1** | Backed by Room; renders immediately before folder indexing finishes |
| **Library** | SAF file picker & folder picker; never copies or moves files without asking | **In v1** | Uses `takePersistableUriPermission`; removing from library never deletes disk files |
| **External Intents** | Open from WhatsApp, Gmail, file managers, browsers (`ACTION_VIEW` & `ACTION_SEND`) | **In v1** | Registers PDF, Markdown (`.md`, `.markdown`), and Plain Text (`.txt`) |
| **PDF Reader** | Continuous vertical scroll & single-page mode | **In v1** | `LazyColumn` & `HorizontalPager` (RTL-aware) |
| **PDF Reader** | Pinch zoom ≥ 500% (1×–5×), double-tap zoom, fit-width & fit-page | **In v1** | Clamped bitmap resolution prevents OOM at 5× zoom |
| **PDF Reader** | Image-safe Night Mode | **In v1** | Luminance inversion + 180° hue rotation `ColorMatrix` preserves photo colors |
| **PDF Reader** | Table of Contents (PDF outline), in-document text search with highlights | **In v1** | Extracted lazily via `PdfBox-Android` on `Dispatchers.IO`; degrades gracefully to render-only for huge PDFs |
| **PDF Reader** | Bookmarks, exact last-read position restore, page jump, fast slider + thumbnail preview | **In v1** | Persisted in Room |
| **Markdown Reader** | CommonMark + GFM tables, strikethrough, task lists, fenced code (monospace + horizontal scroll), block quotes, local images, links (external browser only on tap) | **In v1** | Pure-Kotlin virtualized Compose renderer over `commonmark-java 0.33.0` |
| **Markdown Reader** | Three view modes: Rendered, Raw, Split + Raw wrap toggle | **In v1** | Plus heading TOC, search, bookmarks |
| **Text Reader** | Auto encoding detection (UTF-8, UTF-16 LE/BE, UTF-32, Windows-1256, ISO-8859-6, Windows-1252) + manual override | **In v1** | Pure-Kotlin `EncodingDetector`; never crashes on broken bytes |
| **Text Reader** | Font family, size, line spacing, margins, justification | **In v1** | Saved in DataStore |
| **Text Reader** | Themes: Paper, Sepia, Night, True Black + in-file search + Jump to Line | **In v1** | Streams via `ChunkedTextIndex` (handles 20 MB TXT smoothly) |
| **Shared Experience** | Edge brightness gesture, Keep Screen On, page-turn animation toggle | **In v1** | Applied uniformly across PDF/MD/TXT |
| **Shared Experience** | RTL/LTR toggle (auto-detect document direction + manual override) | **In v1** | Also enforces proper BiDi punctuation & Arabic ligatures |
| **Shared Experience** | Western (`0-9`) vs Arabic-Indic (`٠-٩`) digits choice | **In v1** | Applied to page numbers, counts, progress & line numbers |
| **Shared Experience** | Text selection action bar with Copy & Share | **In v1** | Native `SelectionContainer` (MD/TXT) + extracted page text sheet (PDF) |
| **Accessibility** | TalkBack labels, system font scale up to 200%, 48 dp minimum touch targets | **In v1** | Verified in Robolectric & instrumented tests |
| **Out of Scope** | PDF annotations, highlights & handwriting | **Later (v2)** | Requires write-back or sidecar layer; read-only v1 |
| **Out of Scope** | Text-to-Speech (TTS) | **Later (v2)** | Deferring until v2 (platform TTS only; no heavy neural models) |
| **Out of Scope** | OCR on scanned PDFs | **Rejected** | Heavy native models (Tesseract/ML) exceed 15 MB & 2 GB RAM budget |
| **Out of Scope** | PDF editing, signing, forms | **Rejected** | Read-only player philosophy for v1 |
| **Out of Scope** | Cloud sync, accounts, login | **Rejected** | Violates zero-`INTERNET` hard rule |
| **Out of Scope** | EPUB, Office formats (DOCX/XLSX/PPTX), AI features | **Rejected** | Explicitly excluded to keep v1 razor-focused, fast, and slim |

---

## 2. Pinned Library Catalog (`gradle/libs.versions.toml`)

All licences are permissive (`Apache-2.0`, `BSD-2-Clause`, or `MIT`). Test-only deps are never shipped in the APK.

| Alias | Artifact | Version | Licence | Scope |
|---|---|---|---|---|
| `agp` | `com.android.application` | `8.13.2` | Apache-2.0 | Build |
| `kotlin` | `org.jetbrains.kotlin.*` | `2.2.20` | Apache-2.0 | Build |
| `ksp` | `com.google.devtools.ksp` | `2.2.20-2.0.2` | Apache-2.0 | Build |
| `composeBom` | `androidx.compose:compose-bom` | `2026.05.01` | Apache-2.0 | UI |
| `material3` | `androidx.compose.material3:material3` | *(from BOM)* | Apache-2.0 | UI |
| `coreKtx` | `androidx.core:core-ktx` | `1.17.0` | Apache-2.0 | Core |
| `activityCompose` | `androidx.activity:activity-compose` | `1.12.4` | Apache-2.0 | UI |
| `lifecycle` | `androidx.lifecycle:lifecycle-runtime-ktx` / `viewmodel-compose` | `2.9.4` | Apache-2.0 | MVVM |
| `navigationCompose` | `androidx.navigation:navigation-compose` | `2.9.7` | Apache-2.0 | Nav |
| `room` | `androidx.room:room-runtime` / `room-ktx` / `room-compiler` | `2.8.5` | Apache-2.0 | DB |
| `datastore` | `androidx.datastore:datastore-preferences` | `1.2.1` | Apache-2.0 | Prefs |
| `documentfile` | `androidx.documentfile:documentfile` | `1.1.0` | Apache-2.0 | SAF |
| `coroutines` | `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `1.10.2` | Apache-2.0 | Async |
| `commonmark` | `org.commonmark:commonmark` (+ `ext-gfm-tables`, `ext-gfm-strikethrough`, `ext-task-list-items`, `ext-autolink`) | `0.33.0` | **BSD-2-Clause** | `:core` |
| `pdfboxAndroid` | `com.tom-roush:pdfbox-android` | `2.0.27.0` | **Apache-2.0** (BouncyCastle: MIT) | PDF TOC/search |
| `junit` | `junit:junit` | `4.13.2` | EPL-1.0 | Test |
| `robolectric` | `org.robolectric:robolectric` | `4.16.1` | MIT | Test |
| `androidxTestJunit` | `androidx.test.ext:junit` | `1.3.0` | Apache-2.0 | AndroidTest |
| `espressoCore` | `androidx.test.espresso:espresso-core` | `3.7.0` | Apache-2.0 | AndroidTest |

---

## 3. Architecture Diagram (Two-Module MVVM + Manual DI)

```text
┌─────────────────────────────────────────────────────────────────────────┐
│                             :app (Android)                              │
│  ┌───────────────────────────────────────────────────────────────────┐  │
│  │  UI Layer (Jetpack Compose Material 3, RTL-first, 4 Themes)       │  │
│  │   LibraryScreen │ PdfReaderScreen │ MarkdownReader │ TextReader   │  │
│  │   Shared Overlays: BrightnessGesture, SettingsSheet, Search, TOC  │  │
│  └──────────────────────────┬────────────────────────────────────────┘  │
│                             │ StateFlow<UiState>  ▲  Actions            │
│  ┌──────────────────────────▼────────────────────────────────────────┐  │
│  │  ViewModel Layer (MVVM, Unidirectional Data Flow)                 │  │
│  │   LibraryVM │ PdfReaderVM │ MarkdownReaderVM │ TextReaderVM       │  │
│  └──────────────┬─────────────────────────┬──────────────────────────┘  │
│                 │                         │                             │
│  ┌──────────────▼──────────┐   ┌──────────▼──────────────────────────┐  │
│  │  Data Layer (Room/SAF)  │   │  Engine Layer (Dispatchers.IO)      │  │
│  │  • ReaderDatabase       │   │  • PdfRenderEngine (PdfRenderer +   │  │
│  │    (Docs, Bookmarks,    │   │    Mutex + bounded RGB_565 LRU)     │  │
│  │     Collections,        │   │  • PdfTextSearchEngine (PdfBox      │  │
│  │     WatchedFolders)     │   │    lazy + temp-file + graceful deg) │  │
│  │  • ReaderPreferences    │   │  • Downsampled local image loader   │  │
│  │    (DataStore)          │   │  • Intent / SAF URI handler         │  │
│  │  • SafDocumentHelper    │   │                                     │  │
│  └──────────────┬──────────┘   └──────────┬──────────────────────────┘  │
│                 └───────────┬─────────────┘                             │
│                             │ Wired lazily by manual DI: AppContainer   │
└─────────────────────────────┼───────────────────────────────────────────┘
                              │ depends on
┌─────────────────────────────▼───────────────────────────────────────────┐
│                      :core (Pure Kotlin JVM — 0 Android deps)           │
│  • EncodingDetector (UTF-8/16/32 BOM, strict UTF-8, Windows-1256,       │
│    ISO-8859-6, Windows-1252, safe REPLACE decoding)                     │
│  • ArabicTextUtils (BiDi direction, Arabic-Indic digits, search norm)   │
│  • ChunkedTextIndex (64 KB streaming, sparse line checkpoints, search)  │
│  • MarkdownBlockParser (CommonMark + GFM -> flat virtualizable blocks)  │
│  • ReadingPositionMath (progress %, safe restore, empty/resize clamp)   │
└─────────────────────────────────────────────────────────────────────────┘
```

**Why manual DI (`AppContainer`) instead of Hilt/Dagger?**
Zero annotation-processing overhead for DI, faster cold builds (especially for Rea on a laptop next week), smaller APK DEX footprint, and trivial readability.

---

## 4. Weak-Device Performance Budgets

| Metric | Target Budget | Design Strategy |
|---|---|---|
| **Cold start** | < 1.5 s on 2 GB RAM | Library draws immediately from cached Room rows; folder scan & PdfBox init run lazily after first frame |
| **PDF scrolling** | 60 fps, no jank on 300 pages | Pre-render `page ± 1` on `Dispatchers.IO`; `RGB_565` bitmaps clamped to viewport; cancel stale jobs on fling |
| **Large MD / TXT** | Open 5 MB MD & 20 MB TXT with zero freeze | Off-main-thread chunked parsing + sparse line index; `LazyColumn` virtualization (never one huge composable) |
| **Peak memory** | < 256 MB resident | Bounded `PdfPageCache` (`min(32 MB, maxHeap / 8)`); `MemoryUsageSetting.setupTempFileOnly()` in PdfBox; `largeHeap="false"` |
| **Main thread block** | < 16 ms | All file IO, decoding, PDF rendering, search, and DB calls run on `Dispatchers.IO` / `Dispatchers.Default` |
| **Release APK size** | < 15 MB | Platform `PdfRenderer` (0 KB), no `material-icons-extended`, no `INTERNET`/OkHttp/Coil, R8 full mode + resource shrinking |

---

## 5. Risks & Mitigations

| Risk | Severity | Mitigation |
|---|---|---|
| **Arabic PDF search returns reversed/disconnected letters** | High | Normalize Presentation Forms (`U+FB50..U+FDFF`, `U+FE70..U+FEFF`), strip tashkeel/tatweel, and match both logical and reversed order during search |
| **PdfBox-Android OOM on huge PDFs on 2 GB RAM devices** | High | Lazy init, `setupTempFileOnly()`, threshold guard (> 50 MB or > 800 pages) with explicit render-only fallback banner and `OutOfMemoryError` catch |
| **PdfBox-Android inflates release APK size** | Medium | R8 full mode + resource shrinking + stripping unused non-essential metadata/resources; measure exact byte delta in Phase 6 |
| **Android 8 (API 26) SAF URI permission loss across reboots** | Medium | Persist with `takePersistableUriPermission` when available; gracefully display a clear "Re-open file" banner if permission expired instead of crashing |
| **Local VM lacks `/dev/kvm` for hardware emulators** | Low | Run full unit + Robolectric multi-API matrix (26/30/33/35, Arabic locale, 200% font scale) locally and run real emulator `connectedDebugAndroidTest` matrix in GitHub Actions |
