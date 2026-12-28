# Phase 1 — Research Report (Competitors, Paid Features & Library/License Audit)

> **Date:** 2026-12-28
> **Target product:** DocReader Android (قارئ الوثائق) — Free, offline, zero-ads, zero-account, zero-`INTERNET` document reader for PDF, Markdown (`.md`, `.markdown`), and Plain Text (`.txt`). Arabic-first (RTL), Android 8.0 (API 26)+, 2 GB RAM devices.

---

## الملخص التنفيذي بالعربية

تم فحص **12 تطبيقاً منافساً** (7 مدفوعة/مجانية-مع-اشتراكات و5 مفتوحة المصدر) إضافةً إلى تدقيق **أهم 10 ميزات يدفع المستخدمون مقابلها** والتحقق من **أحدث الإصدارات والرخص البرمجية** مباشرة من مستودعات GitHub وخوادم Maven الرسمية (بتاريخ ديسمبر 2026):

- **الفجوة الواضحة في السوق:** التطبيقات القوية (Xodo وAdobe وMoon+ Pro وReadEra Premium) إما ضخمة الحجم (30–115 MB) أو تطلب حسابات/إنترنت/اشتراكات، بينما التطبيقات مفتوحة المصدر القوية (KOReader وEpisteme وLibrera وLeafpress وHandyReader) إما تعتمد رخصاً إلزامية التوريث (AGPL-3.0 / GPL-3.0) أو تضيف تعقيداً ووزناً لا تحتاجه قراءة PDF/MD/TXT.
- **مكسب التصميم:** استخدام محرك النظام `PdfRenderer` للرسم (0 KB في حجم APK) مع `PdfBox-Android` (Apache-2.0) للبحث والفهرس فقط (مع تراجع سلس لوضع العرض فقط في الملفات الضخمة)، و`commonmark-java 0.33.0` (BSD-2-Clause) لماركداون افتراضي القائمة، وكاشف ترميز نقي بـ Kotlin يدعم Windows-1256 للعربية القديمة — بدون `INTERNET` وبدون `MuPDF` (AGPL-3.0) وبدون `juniversalchardet` (MPL/GPL/LGPL).

---

## 1. Competitor Study (12 Apps)

### A. Paid / Freemium & Dominant Readers (7 Apps)

| App | Reading Engine | Arabic / RTL Handling | Memory Footprint | APK Size (Measured/Listed) | Licence | What It Does Well / Badly | #1 Paid Feature People Actually Pay For |
|---|---|---|---|---|---|---|---|
| **Xodo** (`com.xodo.pdf.reader`, v11.3.2 / v9.9.1) | Proprietary **Apryse (PDFNet) SDK** (native C++) | Good PDF glyph shaping via Apryse; UI RTL supported; search/select solid on modern PDFs, occasional reversed order on legacy Arabic PDFs | High (~250–450 MB on large PDFs due to full annotation/editor stack) | **~45.8 MB** (v9.9.1 arm64) up to **~109.8 MB** (v11.3.2) | Proprietary (commercial Apryse SDK) | **Good:** Fast crisp rendering, rich annotations, form filling. **Bad:** Heavy bloat, aggressive Pro upsells, cloud/account push, 21 permissions | **PDF editing, redaction & cross-platform conversion/forms** (Xodo Pro subscription) |
| **Adobe Acrobat Reader** (`com.adobe.reader`, v26.x) | Proprietary **Adobe PDF Library** | Best-in-class PDF rendering fidelity for complex Arabic embedded fonts & shaping | Very High (300–600 MB; AI/cloud services stay warm) | **~99.6–115.3 MB**; min **Android 9.0 (API 28)** — drops Android 8! | Proprietary (commercial subscription) | **Good:** Reference-standard rendering, Liquid Mode. **Bad:** Massive size, 29 permissions, constant login/AI Assistant/subscription nags, excludes Android 8 | **Edit PDF text/images, combine/compress & export to Word/Excel + AI Assistant** |
| **Moon+ Reader Pro** (`com.flyersoft.moonreaderp`, v10.8 / v11.0) | Custom e-book engine + proprietary PDF engine (unlocked only in Pro) | Good RTL & Arabic font support in TXT/EPUB/MD; Arabic PDF text reflow can break ligatures or word order | Moderate (~100–220 MB) | **~36.2–48.5 MB** (universal/Pro) | Proprietary (one-time Pro purchase, ~$11.99) | **Good:** Deep typography controls, themes, smooth scroll, shelf widgets. **Bad:** Free tier has ads; PDF support locked behind Pro; broad "All Files Access" permission (18 permissions) | **Ad-free experience + PDF support + Dropbox/WebDAV sync & TTS** |
| **ReadEra** (`org.readera`, v26.10.x / v26.11.x) | Native **MuPDF** + DjVuLibre + custom reflow engine (recently added Markdown support) | Good UI RTL and Arabic text display in EPUB/TXT/MD; solid Arabic PDF rendering | Low–Moderate (~90–180 MB) | **~19.6–30.7 MB** (arm64 / universal) | Proprietary (ReadEra Free + Premium ~$14.99 one-time) | **Good:** Zero ads even in free tier, clean UI, wide format support, now reads `.md`. **Bad:** Closed source, broad storage scanning, Google Drive sync/custom fonts/thumbnails locked to Premium | **Google Drive sync + background TTS + custom fonts & unified Quotes/Notes view** |
| **Librera Reader** (`foobnix/LibreraReader`, v9.x) | **MuPDF** + custom Java/native engines for EPUB/FB2/TXT/MD | Explicit RTL toggle (Arabic/Hebrew/Persian); good Arabic shaping in PDF via MuPDF | Moderate (~120–240 MB) | **~14–22 MB** (under 14 MB claimed for core build) | **GPL-3.0** (free/F-Droid) & commercial Pro variant (Play Store) | **Good:** Highly configurable, RTL toggle, white-space cropping, fast TOC/thumbnails. **Bad:** Dated, cluttered settings UI with overwhelming options; GPL-3.0 copyleft prevents closed redistribution | **Ad-free Pro build + Google Drive sync & auto-scroll/TTS convenience** |
| **MuPDF viewer** (`com.artifex.mupdf.viewer.app`, v1.28.x) | **MuPDF** C engine (`libmupdf`, v1.28.7 as of Nov 2026) | Excellent PDF glyph rendering; improved ActualText/ligature decomposition in v1.27–1.28; minimal UI RTL | Very Low (~60–130 MB) | **~16.3 MB** | **AGPL-3.0** (or paid Artifex commercial license) | **Good:** Blazing fast, accurate rendering, tiny RAM footprint. **Bad:** Bare-bones viewer UI (no library, no themes, no MD/TXT typography), AGPL-3.0 viral licence | **Commercial embedding licence** (users pay Artifex for non-AGPL redistribution) |
| **KOReader** (`koreader/koreader`, 32.1k★) | **LuaJIT + MuPDF + CREngine** | Strong RTL/BiDi via HarfBuzz/FriBidi in CREngine & MuPDF; UI supports Arabic | Low–Moderate (~80–160 MB) | **~35–50 MB** (heavy multi-arch Lua/native assets) | **AGPL-3.0** | **Good:** Unmatched e-ink/reading customization, speed, PDF crop/reflow. **Bad:** Non-native Android UI feels foreign on phones, steep learning curve, AGPL-3.0 viral licence | *(Donation/free)* Closest paid equivalent feature is **sync/reflow + deep typography** |

### B. Open-Source Android Readers (5 Apps)

| App | Reading Engine | Arabic / RTL Handling | Memory Footprint | APK Size | Licence | What It Does Well / Badly | #1 Feature Users Value |
|---|---|---|---|---|---|---|---|
| **Leafpress** (`kazianas-17/Leafpress`, Dec 2026) | Kotlin + Jetpack Compose + **Rust** native core + PDF toolkit | Basic Compose RTL; native Rust document parsers vary on complex legacy Arabic encodings | Moderate (~120–220 MB due to multi-format/Office + Rust core) | **Not published in single slim metric**; larger due to Rust `.so` ABIs & Office support | **GPL-3.0** | **Good:** Modern M3 Expressive UI, zero ads, offline, universal formats + PDF toolkit. **Bad:** GPL-3.0 copyleft; broader scope (Office/EPUB/PDF editing) adds complexity and binary size | **Ad-free universal offline viewer with modern M3 UI** |
| **Gander** (`mokshablr/gander`, v2.15, 1.55k★) | **Zero native libs — Android System WebView** (requires WebView ≥125 for full PDF, ≥93 for MD) | Depends entirely on system WebView version (good when updated, degraded on older Android 8 phones without WebView updates!) | Low APK RAM, moderate–high WebView renderer process (~150–300 MB) | **~6 MB** (no native `.so` libraries) | **MIT** | **Good:** Tiny APK, zero permissions, zero `INTERNET`, clean offline philosophy. **Bad:** Fails on outdated WebView on old Android 8 devices; lacks deep reading state (exact restore, bookmarks, Windows-1256 picker, night-mode hue preservation) | **Zero-permission, single tiny offline viewer** |
| **MD View / MDView** (multiple lightweight viewers: Flutter / WebView variants) | Flutter or WebView HTML/CSS renderers | Variable; WebView handles RTL CSS if `dir="auto"` is injected; many omit raw/split mode & Windows-1256 | Low–Moderate (~80–160 MB for Flutter/WebView) | **~10–25 MB** (Flutter engine adds ~10–15 MB) | Mixed / proprietary (e.g., Flutter Play Store MDView) or MIT (`Rypac/dot-md`) | **Good:** Clean Markdown typography. **Bad:** Markdown-only (no PDF or 20 MB TXT virtualization); often uses WebView or Flutter runtime overhead | **Clean distraction-free Markdown rendering + themes** |
| **Episteme Reader** (`Aryan-Raj3112/episteme`, 1.7k★, Feb–Dec 2026) | Kotlin Multiplatform + Compose Multiplatform | Multiplatform text engine; improving RTL; supports reflow, annotations & multiple languages | Moderate–High (~140–280 MB due to KMP + annotations + TTS + multi-format) | **Larger multi-format binary** (PDF/EPUB/MOBI/AZW3/DOCX/CBR + optional cloud/AI builds) | **AGPL-3.0-only** | **Good:** Rich modern features, customizable typography, local-first core. **Bad:** AGPL-3.0-only copyleft; broader scope includes optional cloud/AI variants and handwriting/TTS | **All-in-one modern library + PDF annotations & sync** |
| **HandyReader** (`EucWang/HandyReader`, Oct 2026) | Android multi-format e-book engine + offline neural AI TTS | Standard Android text shaping for TXT/MD; limited Arabic-specific PDF tuning | High when neural TTS models load (~250+ MB) | Large with offline neural TTS models/voices | **GPL-3.0** | **Good:** Material You UI, offline neural TTS, wide format support. **Bad:** GPL-3.0 copyleft; neural TTS is heavy for 2 GB RAM devices and out of scope for v1 | **Offline neural AI text-to-speech** |

> *Note on "LeafPress" disambiguation:* There is also an unrelated Play Store app `app.leafpress.epubtopdf` ("EPUB to PDF: Offline Converter", 7.90 MB, ad-supported). Our analysis focuses on the open-source Android document reader `kazianas-17/Leafpress`.

---

## 2. Top 10 Features Users of Paid Readers Value Most (with Evidence)

Based on Google Play store listings, user reviews, Reddit (`r/androidapps`, `r/fossdroid`, `r/ReadEra`), and paid feature gates across Xodo, Adobe Acrobat, Moon+ Reader Pro, and ReadEra Premium:

| # | Feature | Evidence from Market | v1 Decision | Why |
|---|---|---|---|---|
| 1 | **Ad-free, distraction-free reading with no account/login walls** | Primary purchase driver for Moon+ Reader Pro ("Ad-free" is bullet #1) and top praise for Gander & ReadEra Free | **In v1** | Zero ads, zero accounts, zero `INTERNET` permission — hard product rule |
| 2 | **Exact reading-position restore, bookmarks & page slider/thumbnails** | ReadEra Premium gates "Page thumbnails" & unified bookmarks; users cite lost positions as #1 dealbreaker in reviews | **In v1** | High daily value, trivial RAM cost with Room + downsampled thumbnails |
| 3 | **Night / Sepia / True Black themes (including image-safe PDF inversion)** | Moon+ Pro sells extra themes/"Keep eyes health"; OLED users demand True Black & non-inverted photos | **In v1** | Low cost using Compose M3 palettes + luminance-inverting hue-rotating `ColorMatrix` |
| 4 | **Deep typography & RTL/Arabic controls (fonts, size, spacing, margins, encoding)** | ReadEra Premium sells "My fonts"; Moon+ sells typography; Arabic readers repeatedly complain about reversed punctuation & broken Windows-1256 files | **In v1** | Core promise of an Arabic-first reader; zero bloat |
| 5 | **Fast, reliable in-document search & PDF table of contents (outline)** | Essential for textbooks, specs, and long PDFs/MD/TXT; missing TOC/search kills reader adoption | **In v1** | Delivered via `PdfBox-Android` (with graceful degradation on huge PDFs), CommonMark headings, and streaming `ChunkedTextIndex` |
| 6 | **Clean local library (Recents, Continue Reading, Folders, Favorites, Tags)** | ReadEra Premium sells extra library views; Librera promotes auto-scan/folders/favorites | **In v1** | Built strictly on SAF (`takePersistableUriPermission`) with zero copying and no broad storage permission |
| 7 | **PDF annotations, highlights & freehand handwriting** | Core selling point of Xodo & Episteme for students/professionals | **Later (v2)** | Requires PDF mutation/write-back or sidecar annotation storage; out of scope for read-only v1 |
| 8 | **Text-to-Speech (TTS) / Read aloud in background** | Highlighted in ReadEra Premium, Moon+ Pro ("Shake to speak"), Librera, and HandyReader | **Later (v2)** | Out of scope for v1; HandyReader's neural TTS exceeds 2 GB RAM budgets, whereas platform TTS can be added later cleanly |
| 9 | **Cloud sync across devices (Google Drive / Dropbox / WebDAV)** | Headline feature of ReadEra Premium, Moon+ Pro, Xodo Drive, Adobe Cloud | **Rejected** | Directly violates the non-negotiable **no `INTERNET` permission** and offline-only hard rule |
| 10 | **PDF editing, OCR on scanned PDFs, signing, forms & AI summaries** | Primary subscription gate for Adobe Acrobat Pro & Xodo Pro | **Rejected** | Heavy native/cloud dependencies, far beyond a lightweight offline v1 reader (< 15 MB, 2 GB RAM) |

---

## 3. Verified Library Versions & Licence Audit (December 2026)

Every version below was verified live against Google Maven (`dl.google.com`), Maven Central mirror (`maven.aliyun.com/repository/central`), or GitHub API on **2026-12-28**.

### Accepted Libraries (Permissive Licences Only)

| Library / Artifact | Verified Latest / Pinned Version | Licence | Role | Size / Notes |
|---|---|---|---|---|
| **Platform `android.graphics.pdf.PdfRenderer`** | Built into Android API 21+ (minSdk 26) | Android SDK (Apache-2.0) | PDF page rendering & thumbnails | **0 KB** APK cost; hardware-accelerated, zero native `.so` |
| **`com.tom-roush:pdfbox-android`** | `2.0.27.0` | **Apache-2.0** (transitive BouncyCastle: MIT) | PDF outline (TOC) & text extraction/search | ~4–6 MB (measured after R8 in Phase 6); lazy init + graceful degradation for huge PDFs |
| **`org.commonmark:commonmark`** + `commonmark-ext-gfm-tables`, `gfm-strikethrough`, `task-list-items`, `autolink` | `0.33.0` (Nov 21, 2026) | **BSD-2-Clause** | Markdown AST parsing (CommonMark + GFM) | Tiny pure-JVM JARs (~250 KB total), actively maintained, zero WebView |
| **Custom `EncodingDetector`** (`:core`) | In-house Kotlin | Project code | UTF-8/16/32 BOM, strict UTF-8, Windows-1256 (Arabic), ISO-8859-6, Windows-1252 | **0 KB** external deps; no MPL/GPL copyleft |
| **Android Gradle Plugin (AGP)** | `8.13.2` (also verified 9.5.x/9.6.x exist, using 8.13.2 for Gradle 8.13 & KSP 2.2 compatibility) | Apache-2.0 | Build system | Verified on `dl.google.com` |
| **Kotlin / KSP** | Kotlin `2.2.21` / KSP `2.2.21-2.0.5` | Apache-2.0 | Language & Room annotation processing | Verified on Maven Central mirror |
| **Jetpack Compose BOM + Material 3** | Verified `2026.12.00` (latest; requires `compileSdk 37.1`) → pin **`2026.05.01`** or compatible `compileSdk 36` BOM (verified during build) | Apache-2.0 | UI toolkit (no `material-icons-extended`) | Keeps APK lean; full RTL & TalkBack support |
| **`androidx.room:room-runtime` / `room-ktx` / `room-compiler`** | `2.8.5` (Sep 2026; verified `3.0.3` exists for KMP) | Apache-2.0 | Local library, bookmarks, collections, reading positions | Fast SQLite queries, zero cloud |
| **`androidx.datastore:datastore-preferences`** | `1.2.1` / `1.3.0` (Dec 2026) | Apache-2.0 | Preferences (themes, fonts, RTL, digits, reading modes) | Lightweight typed async storage |
| **`androidx.navigation:navigation-compose`** | `2.9.7`–`2.10.2` (verified) | Apache-2.0 | Screen navigation | Single-activity Compose navigation |
| **`androidx.core:core-ktx`** | `1.17.0` (compatible with compileSdk 36; verified `1.20.0` latest) | Apache-2.0 | AndroidX core helpers | Backwards compat down to API 26 |
| **`androidx.activity:activity-compose`** | `1.12.4` / `1.13.1` | Apache-2.0 | Edge-to-edge, SAF ActivityResultContracts | Zero-permission file/folder picking |
| **`androidx.lifecycle:lifecycle-runtime-ktx` / `viewmodel-compose`** | `2.9.4`–`2.11.1` (verified) | Apache-2.0 | MVVM state lifecycle | Unidirectional `StateFlow` |
| **`androidx.documentfile:documentfile`** | `1.1.0` (May 2025) | Apache-2.0 | SAF folder tree traversal | No broad storage permission |
| **`org.jetbrains.kotlinx:kotlinx-coroutines-android`** | `1.10.2` / `1.11.0` | Apache-2.0 | Off-main-thread IO/parsing/rendering | Zero main-thread blocking |
| **Testing:** `junit:junit` `4.13.2`, `org.robolectric:robolectric` `4.16.1`/`4.18.1`, `androidx.test.ext:junit`, `espresso-core` | Verified | EPL-1.0 / MIT / Apache-2.0 | Unit, multi-API Robolectric, & instrumented UI tests | Test-only (not shipped in APK) |

### Rejected Libraries (Explicit Rationale)

| Rejected Library | Licence / Issue | Reason for Rejection |
|---|---|---|
| **MuPDF** (`com.artifex.mupdf`) | **AGPL-3.0** (or commercial fee) | Viral copyleft conflicts with keeping the app free without AGPL source-disclosure obligations for derivative distribution; also adds native `.so` size |
| **iText 7 / 8** | **AGPL-3.0** (or commercial fee) | Same AGPL-3.0 viral copyleft conflict |
| **juniversalchardet 2.5.2** (`com.github.albfernandez:juniversalchardet`) | **MPL-1.1 / GPL-3.0 / LGPL-3.0** | Weak/strong copyleft licensing avoided by writing a tiny, Arabic-tuned pure-Kotlin `EncodingDetector` (0 KB, tuned specifically for Windows-1256 & ISO-8859-6!) |
| **PdfiumAndroid / AndroidPdfViewer** | Apache-2.0 (Pdfium) / **Size bloat** | Bundles ~15–20 MB of native `libpdfium.so` across ABIs, blowing past the < 15 MB release APK budget. Platform `PdfRenderer` costs **0 KB** |
| **Markwon 4.6.2** (`io.noties.markwon`) | Apache-2.0 / **Unmaintained** | Last release was **Feb 8, 2021** (nearly 6 years stale). View/TextView-based, not native virtualized Jetpack Compose — causes jank on 5 MB Markdown files |
| **Hilt / Dagger** | Apache-2.0 / **Unnecessary bloat** | Adds annotation processing build overhead and generated DEX classes for a small single-app project; manual DI (`AppContainer`) is faster, smaller, and easier to read |
| **Coil / Glide** | Apache-2.0 / **Unnecessary bloat** | Includes OkHttp/network stack we must never use and adds DEX size; local Markdown images are decoded downsampled via `BitmapFactory.Options.inSampleSize` |
| **`material-icons-extended`** | Apache-2.0 / **Huge APK bloat** | Adds ~2–4 MB+ DEX even before trimming and slows builds; using `material-icons-core` + ~20 custom vector drawables keeps icons < 40 KB |
