# Changelog

All notable changes to **DocReader Android (قارئ الوثائق)** are documented here.

## [1.0.0] - 2026-12-28

### Added
- **Zero-permission offline architecture:** zero `INTERNET` permission, zero storage permissions (SAF only), zero ads/analytics/accounts/Firebase, `largeHeap="false"`.
- **Arabic-first (RTL) experience:** automatic direction detection + manual RTL/LTR override, Arabic-Indic (`٠-٩`) / Western (`0-9`) digit toggle, diacritic/Alef/presentation-form search normalization, BiDi punctuation isolation, full Arabic & English string resources.
- **Library screen:** instant cold start from Room cache, Continue Reading row, Recents / Folders / Favorites / Collections tabs, filename search, SAF file & folder pickers (never copies or moves user files).
- **External intents:** `ACTION_VIEW` and `ACTION_SEND` share-sheet support for PDF, Markdown (`.md`, `.markdown`), and TXT.
- **PDF Reader:** platform `PdfRenderer` (0 KB APK cost) with bounded `RGB_565` LRU cache (`min(32 MB, maxHeap/8)`), continuous vertical scroll & single-page `HorizontalPager`, pinch zoom up to 500% + double-tap zoom + fit-width/fit-page, image-safe night inversion `ColorMatrix`, lazy `PdfBox-Android` outline (TOC) & Arabic-normalized search with graceful render-only degradation on huge PDFs, bookmarks, exact restore, page jump, thumbnail slider, and extract/copy/share text dialog.
- **Markdown Reader:** CommonMark + GFM (`commonmark-java 0.33.0`) with tables, strikethrough, task lists, horizontal-scroll monospace fenced code + copy button, block quotes, downsampled local images (remote URLs blocked offline), tap-only external browser links, Rendered / Raw / Split modes, Raw line wrap toggle, heading TOC, search, and bookmarks.
- **Plain Text Reader:** pure-Kotlin `EncodingDetector` (UTF-8/16/32 BOM, strict UTF-8, Windows-1256, ISO-8859-6, Windows-1252) + manual override + broken-encoding banner, `ChunkedTextIndex` sparse line-offset reader for 20 MB+ files, font family/size/line spacing/margins/justification, 4 themes (Paper, Sepia, Night, True Black), search, Jump to Line, and bookmarks.
- **Shared controls & accessibility:** edge vertical-drag brightness gesture, Keep Screen On, page-turn animation toggle, native `SelectionContainer` copy/share, TalkBack labels, 48 dp touch targets, system font scale up to 200%.
- **Testing & CI:** 7 deterministic test fixtures, `:core` unit tests, multi-API Robolectric tests (API 26/30/33/35, Arabic locale, 200% font scale, < 256 MB memory ceiling), instrumented UI test suite, and GitHub Actions CI/CD workflow with permission/size gates and emulator matrix.
