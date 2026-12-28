# Third-Party Notices — DocReader Android

DocReader Android v1.0.0 uses only permissively licensed dependencies. No AGPL, GPL, LGPL, or MPL libraries are shipped inside the APK.

| Component | Version | Licence | Purpose |
|---|---|---|---|
| Android SDK `android.graphics.pdf.PdfRenderer` | Platform (API 26+) | Apache-2.0 | PDF page rendering & thumbnails (0 KB APK cost) |
| Apache PDFBox-Android (`com.tom-roush:pdfbox-android`) | `2.0.27.0` | Apache-2.0 | PDF outline (TOC) & text extraction/search |
| Bouncy Castle (transitive via PDFBox-Android) | `1.72` | MIT (Bouncy Castle Licence) | PDF encryption detection |
| commonmark-java + GFM extensions (`org.commonmark:*`) | `0.33.0` | BSD-2-Clause | CommonMark + GFM tables, strikethrough, task lists, autolink |
| Kotlin stdlib & kotlinx-coroutines | `2.2.20` / `1.10.2` | Apache-2.0 | Language runtime & structured concurrency |
| AndroidX Core, Activity, Lifecycle, Navigation, DocumentFile | Verified Dec 2026 | Apache-2.0 | Android framework compat & SAF |
| Jetpack Compose BOM + Material 3 + Foundation | `2026.05.01` | Apache-2.0 | Declarative RTL-first UI |
| AndroidX Room | `2.8.5` | Apache-2.0 | Local SQLite database |
| AndroidX DataStore Preferences | `1.2.1` | Apache-2.0 | Local reading preferences |

## Test-Only Dependencies (Not Shipped in Release APK)
- JUnit `4.13.2` (EPL-1.0)
- Robolectric `4.16.1` (MIT)
- AndroidX Test Core/JUnit `1.7.0`/`1.3.0` & Espresso `3.7.0` (Apache-2.0)

## Explicitly Excluded Due to Licence or Bloat
- **MuPDF** & **iText** (AGPL-3.0)
- **juniversalchardet** (MPL-1.1 / GPL-3.0 / LGPL-3.0)
- **PdfiumAndroid** (native `.so` size exceeds 15 MB target)
- **Markwon** (unmaintained since Feb 2021; View-based)
