# قارئ الوثائق — DocReader Android

تطبيق أندرويد مجاني، **دون إنترنت 100%**، بلا إعلانات ولا حسابات ولا تتبّع، لقراءة ملفات **PDF وMarkdown وTXT** بجودة عالية وأولوية كاملة للغة العربية (**RTL**)، ومصمّم ليعمل بسلاسة على أغلب الهواتف بما فيها الأجهزة الضعيفة (**2 GB RAM**، **Android 8.0 / API 26** فأعلى، شاشات 720p).

A free, 100% offline, ad-free, account-free, zero-`INTERNET` Android document reader for **PDF, Markdown (`.md`, `.markdown`), and Plain Text (`.txt`)**, built Arabic-first (RTL) for everyday reading including weak devices (**2 GB RAM**, **Android 8.0 / API 26+**).

---

## المزايا الرئيسية / Key Features

- **خصوصية مطلقة (Zero Permissions):**
  - لا يوجد إذن `INTERNET` ولا `ACCESS_NETWORK_STATE` ولا أذونات تخزين شاملة (`READ/WRITE/MANAGE_EXTERNAL_STORAGE`) داخل `AndroidManifest.xml`.
  - يعتمد فقط على **Storage Access Framework (SAF)** دون نسخ الملفات أو نقلها.
- **عربي RTL أولاً:** كشف تلقائي لاتجاه المستند + تبديل يدوي RTL/LTR، أرقام عربية هندية (`١٢٣`) أو غربية (`123`)، تطبيع البحث العربي (التشكيل، الهمزات، التاء المربوطة، الألف المقصورة، وPresentation Forms في PDF).
- **مكتبة نظيفة وسريعة:** متابعة القراءة، الأخيرة، المجلدات المربوطة، المفضلة، المجموعات/الوسوم، والبحث باسم الملف.
- **قارئ PDF:** محرك النظام `PdfRenderer` (تكلفة 0 KB في حجم APK) + تمرير متصل وصفحة واحدة (`HorizontalPager`) + تكبير حتى **500%** + ملاءمة العرض/الصفحة + **وضع ليلي يحافظ على ألوان الصور** + فهرس (Outline) وبحث عبر `PdfBox-Android` (مع تراجع سلس لوضع العرض فقط في الملفات الضخمة) + إشارات مرجعية + شريط تمرير مع مصغّرات + استخراج النص للنسخ والمشاركة.
- **قارئ Markdown:** دعم CommonMark + GFM (جداول بتمرير أفقي، شطب، قوائم مهام، كود أحادي العرض بتمرير أفقي وزر نسخ، اقتباسات، صور محلية مصغّرة، وروابط تُفتح بالمتصفح عند النقر فقط)، وثلاثة أوضاع: **منسّق / خام / منقسم** مع خيار التفاف الأسطر الخام.
- **قارئ TXT:** كاشف ترميز تلقائي نقي بـ Kotlin يدعم **UTF-8 / UTF-16 / UTF-32 / Windows-1256 / ISO-8859-6 / Windows-1252** + اختيار يدوي + تنبيه عند الترميز التالف + فهرس أسطر متقطّع يفتح ملفات **20 MB** دون تجميد + 4 مظاهر (ورقي، بني دافئ، ليلي، أسود حقيقي) + ضبط الخط والهوامش والتباعد والمحاذاة + الانتقال إلى سطر.
- **إتاحة الاستخدام:** تسميات TalkBack، احترام تكبير خط النظام حتى **200%**، وأهداف لمس بحد أدنى **48 dp**.

---

## البنية المعمارية / Architecture

```text
doc-reader-android/
├── core/                         # وحدة Kotlin نقية (بلا اعتماد على أندرويد)
│   └── src/main/kotlin/.../core/
│       ├── encoding/             # EncodingDetector (Windows-1256, UTF-8/16/32, REPLACE)
│       ├── markdown/             # MarkdownBlockParser (commonmark 0.33.0 + GFM)
│       ├── reading/              # ReadingPositionMath (clamping, progress %)
│       └── text/                 # ArabicTextUtils & ChunkedTextIndex (64 KB streaming)
├── app/                          # تطبيق Android (Jetpack Compose Material 3)
│   └── src/main/java/.../
│       ├── data/                 # Room, DataStore, SAF helper, AppContainer (manual DI)
│       ├── reader/pdf/           # PdfRenderEngine (PdfRenderer + LRU) & PdfTextSearchEngine
│       └── ui/
│           ├── library/          # LibraryScreen + LibraryViewModel
│           ├── pdf/              # PdfReaderScreen + PdfReaderViewModel
│           ├── markdown/         # MarkdownReaderScreen + MarkdownReaderViewModel
│           ├── text/             # TextReaderScreen + TextReaderViewModel
│           ├── components/       # Shared overlays (Brightness, Settings, TOC, Bookmarks)
│           └── theme/            # Paper, Sepia, Night, True Black + image-safe matrix
├── scripts/generate_test_fixtures.py
├── test-fixtures/                # 7 ملفات اختبار (200p PDF، 5 MB MD، 20 MB TXT، Win-1256...)
├── docs/
│   ├── PHASE1_RESEARCH.md        # بحث المنافسين (12 تطبيقاً) والميزات والرخص
│   ├── PHASE2_PLAN_AND_SCOPE.md  # النطاق والمعمارية وإصدارات المكتبات والمخاطر
│   ├── SIGNING_AND_RELEASE.md    # دليل التوقيع وأسرار GitHub والتثبيت المباشر
│   ├── TEST_REPORT.md            # نتائج الاختبارات وقياسات الأداء والحجم الفعلية
│   └── FINAL_REPORT.md           # التقرير النهائي وخارطة الخطوات القادمة
└── .github/workflows/android-ci.yml
```

---

## أوامر البناء والاختبار / Build & Test Commands

```bash
# 1. متطلبات التشغيل / Prerequisites
#    JDK 17 or 21, Android SDK (compileSdk 36 / minSdk 26)

# 2. توليد ملفات الاختبار السبعة (موجودة مسبقاً في test-fixtures/)
python3 scripts/generate_test_fixtures.py

# 3. اختبارات الوحدة وRobolectric متعددة الإصدارات (API 26/30/33/35)
./gradlew :core:test :app:testDebugUnitTest

# 4. بناء APK تجريبي (Debug-signed وجاهز للتثبيت المباشر)
./gradlew :app:assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk

# 5. بناء APK إصدار موقّع (Signed Release — R8 + Resource Shrinking)
export KEYSTORE_FILE=/path/to/docreader-release.jks
export KEYSTORE_PASSWORD=...
export KEY_ALIAS=docreader-release
export KEY_PASSWORD=...
./gradlew :app:assembleRelease
# Output: app/build/outputs/apk/release/app-release.apk
```

راجع [`docs/SIGNING_AND_RELEASE.md`](docs/SIGNING_AND_RELEASE.md) لتوليد مفتاح توقيع أو ضبط أسرار GitHub Actions.

---

## دليل المتابعة عبر أداة Rea على اللابتوب / Rea Continuation Guide

عند استكمال تطوير المشروع الأسبوع المقبل عبر **Rea**:
1. اسحب المستودع: `git clone https://github.com/nooralhakami/doc-reader-android.git`
2. لا توجد أي مفاتيح أو خدمات سحابية مطلوبة — كل شيء يُبنى محلياً عبر `./gradlew`.
3. ابدأ بقراءة:
   - `docs/PHASE2_PLAN_AND_SCOPE.md` لفهم الحدود المعمارية وما تم تأجيله عمداً.
   - `app/src/main/java/com/nooralhakami/docreader/data/AppContainer.kt` لتعديل التبعيات (حقن يدوي بسيط وواضح بدون Hilt).
   - `core/src/main/kotlin/` لأي تعديل في تحليل Markdown أو كشف الترميز أو تطبيع البحث العربي — الوحدة نقية ولا تحتاج محاكي أندرويد لاختبارها (`./gradlew :core:test`).
4. للتعديلات على واجهات Compose، كل شاشة معزولة مع `ViewModel` مستقل وحالة `StateFlow` أحادية الاتجاه.
5. لا تضف أبداً `android.permission.INTERNET` أو أذونات التخزين الشاملة أو مكتبة `material-icons-extended` للحفاظ على الخصوصية والحجم (`< 15 MB`).

---

## الترخيص / Notices
تُراجع جميع تراخيص المكتبات (جميعها متساهلة: Apache-2.0 / BSD-2-Clause / MIT) في [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
