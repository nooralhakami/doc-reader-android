# قارئ الوثائق (DocReader Android) — v1.0.0

تطبيق أندرويد مجاني وخفيف لقراءة ملفات **PDF وMarkdown وTXT**، مصمّم للعربية (**RTL أولًا**) والأجهزة الضعيفة (**2 GB RAM** فأكثر)، **دون إعلانات، دون حسابات، ودون إذن إنترنت افتراضيًا**.

- **موقع التحميل العربي (GitHub Pages):** <https://nooralhakami.github.io/doc-reader-android/> (من مجلد [`docs/`](docs/))
- **صفحة الإصدار (Release):** <https://github.com/nooralhakami/doc-reader-android/releases/tag/v1.0.0>
- **ملف التحديثات:** [`update.json`](update.json) و [`docs/update.json`](docs/update.json)

> **توضيح شفاف حول بنية المستودع:**  
> التطبيق الرسمي المنشور (`v1.0.0`) هو تطبيق **Gradle / Kotlin / Jetpack Compose** في وحدتي [`:app`](app/) و [`:core`](core/) بصفر إذن `INTERNET` وصفر إذن `REQUEST_INSTALL_PACKAGES` وحجم **`3.94 MB`**.  
> توجد أيضًا في جذر المستودع ملفات نموذج أولي منفصل بلغة Java (`src/`, `build.sh`, `fetch-libs.sh`, `AndroidManifest.xml`) أُضيفت في مساهمات سابقة ولم تُحذف؛ تلك الملفات تستخدم أذونات شبكة/تثبيت ولا تدخل في بناء الإصدار الرسمي `:app`.

---

## المزايا الأساسية (`v1.0.0`)

- **خصوصية مطلقة افتراضيًا:** صفر `INTERNET`، صفر `ACCESS_NETWORK_STATE`، صفر `REQUEST_INSTALL_PACKAGES`، وصفر أذونات تخزين شاملة (يعتمد على منتقي النظام SAF فقط).
- **عربي RTL أولًا:** كشف اتجاه تلقائي + تبديل يدوي RTL/LTR، أرقام عربية هندية (`٠-٩`) أو غربية (`0-9`)، تطبيع بحث عربي (تشكيل وهمزات)، ودعم خط النظام حتى `200%` وTalkBack.
- **المكتبة:** بداية سريعة من Room، «متابعة القراءة»، تبويبات الأخيرة / المجلدات / المفضلة / المجموعات، بحث باسم الملف، ودعم `ACTION_VIEW` / `ACTION_SEND`.
- **قارئ PDF:** `PdfRenderer` مدمج بالنظام (0 KB تكلفة) مع ذاكرة صفحات `RGB_565` محدودة (`<= 32 MB`)، تمرير متصل أو صفحة واحدة، تكبير حتى `500%`، وضع ليلي يحافظ على الصور، فهرس وبحث كسول عبر `PdfBox-Android`، وإشارات مرجعية.
- **قارئ Markdown:** CommonMark + GFM (`commonmark-java 0.33.0`)، جداول، مهام، كود مع زر نسخ، عرض منسّق / خام / منقسم، فهرس عناوين، وحجب الصور الخارجية تلقائيًا.
- **قارئ TXT:** كشف ترميز تلقائي (`UTF-8/16/32`, `Windows-1256`, `ISO-8859-6`, `Windows-1252`)، فهرسة أسطر `ChunkedTextIndex` لملفات `20 MB+`، 4 مظاهر (ورقي، سيبيا، ليلي، أسود حقيقي).
- **تحسينات Material 3 Expressive (2027):** `PrimaryTabRow` / `PrimaryScrollableTabRow` بدل `TabRow` المتقادم، ألوان ديناميكية اختيارية على أندرويد 12+ (`false` افتراضيًا)، انتقالات خفيفة قابلة للإيقاف، عناوين وصفوف محسّنة لـ TalkBack (راجع [`docs/UI_2027_AUDIT.md`](docs/UI_2027_AUDIT.md)).
- **تحديث اختياري/إجباري آمن:** منطق مقارنة كامل في `:core` وواجهة معطّلة افتراضيًا تعمل بالمتصفح وملف `update.json` محلي دون كسر وعد صفر إذن إنترنت (راجع [`docs/UPDATE_MECHANISM.md`](docs/UPDATE_MECHANISM.md)).

## بيانات البناء الموقّع (`v1.0.0`)

| العنصر | القيمة |
|---|---|
| الحزمة (`applicationId`) | `com.nooralhakami.docreader` |
| الإصدار | `1.0.0` (`versionCode = 1`) |
| متطلبات النظام | Android 8.0 (`API 26`) – Android 16 (`API 36`) |
| حجم `release` الموقّع | **`4,129,167 bytes` (`3.94 MB`)** |
| SHA-256 (`release`) | `ec49f935f325c0739eeedc52eecd970828825f6e0c74799a48f546885dcc243a` |
| ملف المفتاح / الـ Alias | `docreader-release.jks` (خارج المستودع) · Alias: **`docreader-release`** |
| DN للشهادة الرسمية | `CN=DocReader, OU=Mobile, O=NoorAlhakami, L=Riyadh, ST=Riyadh, C=SA` |
| Certificate SHA-256 | **`923f847516b08b38874e8379007df4e89bf9688e64a60667894d9ff5e5adffb6`** |
| Certificate SHA-1 | `0566015d697e6e388ce764937f5217d8ab9e4e68` |
| التوقيع | APK Signature Scheme v2 + v3 (RSA-2048) |
| الأذونات الشبكية/التخزينية | **لا يوجد** |

> ⚠️ **تحذير مهم — توحيد مفتاح التوقيع:** **لا تثبّت نسخة موقّعة بمفتاح مختلف.**  
> كل مسارات البناء (`:app` Gradle، و`build.sh`، وGitHub Actions CI، و`release-assets.yml`) موحّدة ومقيّدة بفحص [`scripts/verify_release_apk.sh`](scripts/verify_release_apk.sh) للتحقق من بصمة الشهادة الرسمية أعلاه حتى يتثبّت كل تحديث فوق السابق مباشرةً دون حذف أو خطأ «حزمة التثبيت لا تطابق».  
> **النسخ السابقة بمفاتيح مختلفة (وخطوة الانتقال الوحيدة):**  
> 1. نموذج Java/`build.sh` القديم (`816a954` / `9676e2f` — حزمة `com.nooralhakami.docreader`، alias `docreader`، DN `CN=DocReader, O=Noor, C=SA`، بصمة APK `565cfcb9d0726089c59d53ea6a0ef6f77ae7a9eee333cbde0af57b13e0e3b587`).  
> 2. نسخ `debug` العابرة الموقّعة بشهادة `CN=Android Debug` (ملاحظة: نسخة Gradle `:app` debug تحمل معرّف `com.nooralhakami.docreader.debug` فتُثبّت بجانب الرسمية دون تعارض، لكن نسختي `debug` من جهازين مختلفين تتعارضان).  
> 3. نسخة `DocReader-1.0.0-release-unsigned.apk` غير الموقّعة (أُزيلت من أصول Release `v1.0.0`).  
> **خطوة الانتقال الوحيدة:** إلغاء تثبيت أي نسخة قديمة موقّعة بمفتاح مختلف **مرة واحدة فقط**، ثم تثبيت `DocReader-1.0.0-release.apk` الرسمي. ملفاتك (PDF/MD/TXT) لا تُمس لأن التطبيق يقرؤها في مكانها عبر SAF؛ وبعدها ستعمل كل التحديثات القادمة مباشرةً فوق التطبيق.


## البناء والتشغيل (للتطوير عبر أداة Rea أو محليًا)

```bash
# 1. توليد ملفات الاختبار
python3 scripts/generate_test_fixtures.py

# 2. تشغيل اختبارات الوحدة وRobolectric متعددة الإصدارات
./gradlew :core:test :app:testDebugUnitTest

# 3. بناء نسخة Debug للتجربة
./gradlew :app:assembleDebug

# 4. بناء نسخة Release موقّعة (ضع المفاتيح خارج المستودع عبر متغيرات البيئة)
export KEYSTORE_FILE=/path/to/docreader-release.jks
export KEYSTORE_PASSWORD=...
export KEY_ALIAS=...
export KEY_PASSWORD=...
./gradlew :app:assembleRelease
```

---

## English Overview

**DocReader (`قارئ الوثائق`)** is a free, offline-first, Arabic-first (RTL) Android document reader for **PDF, Markdown, and plain text (`.txt`)**, targeting Android 8.0+ (`API 26`) and 2 GB RAM devices.

- **Primary app:** Kotlin + Jetpack Compose + Material 3 (`material3:1.4.0`) across [`:core`](core/) and [`:app`](app/).
- **Zero-permission default:** No `INTERNET`, no `ACCESS_NETWORK_STATE`, no `REQUEST_INSTALL_PACKAGES`, no broad storage permissions (SAF only), zero ads/analytics/accounts.
- **Privacy-safe update foundation:** [`update.json`](update.json) + pure-Kotlin `SemanticVersion`/`UpdatePolicyEvaluator` + opt-in UI disabled by default. See [`docs/UPDATE_MECHANISM.md`](docs/UPDATE_MECHANISM.md).
- **CI & Release automation:** [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml) (using [`scripts/run_instrumented.sh`](scripts/run_instrumented.sh)) and [`.github/workflows/release-assets.yml`](.github/workflows/release-assets.yml) for secret-free APK attachment to GitHub Releases.
- **Docs:** [`docs/UI_2027_AUDIT.md`](docs/UI_2027_AUDIT.md) · [`docs/UPDATE_MECHANISM.md`](docs/UPDATE_MECHANISM.md) · [`docs/TEST_REPORT.md`](docs/TEST_REPORT.md) · [`docs/SIGNING_AND_RELEASE.md`](docs/SIGNING_AND_RELEASE.md) · [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
