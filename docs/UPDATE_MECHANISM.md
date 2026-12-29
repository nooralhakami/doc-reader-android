# آلية التحديث الاختياري والإجباري — DocReader (بلا إذن إنترنت افتراضيًا)

## المبدأ الحاكم للخصوصية

النسخة الافتراضية من تطبيق DocReader (وحدة `:app` المبنية بـ Kotlin/Compose) **لا تطلب إذن `INTERNET` ولا `ACCESS_NETWORK_STATE` ولا `REQUEST_INSTALL_PACKAGES`**.  
لذلك فإن أي فحص تلقائي صامت في الخلفية سيكسر وعد الخصوصية الأساسي للتطبيق.

## كيف حللنا التوازن بين التحديث والخصوصية؟

نعتمد نموذجًا من **طبقتين**:

### 1. الأساس الآمن المدمج فعليًا في `v1.0.0` (صفر إذن إنترنت)
- **ملف بيانات موحّد [`update.json`](../update.json) و [`docs/update.json`](update.json):**
  يُستضاف مجانًا على GitHub Pages وداخل المستودع بالحقول:
  - `latestVersion` (مثل `"1.0.0"`) و `latestVersionCode` (مثل `1`)
  - `minSupportedVersion` (الحد الأدنى المدعوم قبل فرض التحديث) و `minSupportedVersionCode`
  - `downloadUrl` (و `apkUrl` للتوافق الخلفي مع المسودة الأولى)
  - `downloadPageUrl` (صفحة التحميل العربية)
  - `sha256` (بصمة التحقق من سلامة الـ APK)
  - `releaseNotesAr` / `releaseNotesEn` (و `releaseNotes`)
  - `forceUpdate` (`true`/`false`)
  - `publishedAt`
- **منطق مقارنة نقي في `:core` ([`UpdateEngine.kt`](../core/src/main/kotlin/com/nooralhakami/docreader/core/update/UpdateEngine.kt)):**
  - `SemanticVersion`: مقارنة دقيقة للإصدارات الدلالية (`major.minor.patch`) مع رفض القيم غير الصالحة.
  - `UpdateManifestParser`: محلل JSON نقي (بلا اعتماديات إضافية) يقبل الحقول الأساسية والحقول القديمة تلقائيًا.
  - `UpdatePolicyEvaluator`: يُرجع أحد القرارات الأربعة:
    1. `DisabledByPrivacyDefault`: عندما يكون خيار الفحص اليدوي معطّلًا (`updateCheckOptIn = false` — وهو **الافتراضي**).
    2. `UpToDate`: عندما يكون الإصدار المثبّت أحدث من أو مساويًا لـ `latestVersion`.
    3. `OptionalUpdate`: عندما يوجد إصدار أحدث دون كسر `minSupportedVersion` وبدون `forceUpdate`.
    4. `ForcedUpdate`: **فقط** عندما يكون الإصدار المثبّت أقدم من `minSupportedVersion` (`BELOW_MIN_SUPPORTED_VERSION`) **أو** عند تفعيل `forceUpdate: true` (`PUBLISHER_FORCE_FLAG`) مع وجود إصدار أحدث.
  - اختبارات وحدة كاملة في [`UpdatePolicyEvaluatorTest.kt`](../core/src/test/kotlin/com/nooralhakami/docreader/core/update/UpdatePolicyEvaluatorTest.kt) و [`DocReaderRobolectricTest.kt`](../app/src/test/java/com/nooralhakami/docreader/DocReaderRobolectricTest.kt).
- **واجهة اختيارية معطّلة افتراضيًا ([`UpdateDialogs.kt`](../app/src/main/java/com/nooralhakami/docreader/ui/update/UpdateDialogs.kt)):**
  - مفتاح `تفعيل فحص التحديثات اليدوي` (`updateCheckOptIn`) محفوظ في DataStore وقيمته الافتراضية `false`.
  - يوضح صراحةً أن النسخة لا تملك إذن `INTERNET` ولا تتصل بأي خادم.
  - بعد تفعيل المستخدم يدويًا، يتيح خيارين بلا أي إذن شبكة:
    - **فتح صفحة التحميل في المتصفح** (`Intent.ACTION_VIEW`).
    - **فحص ملف `update.json` محلي** عبر منتقي الملفات الآمن (SAF) لمحاكاة أو التحقق من تحديث اختياري أو إجباري مع عرض البصمة `SHA-256` وزر نسخها.
  - لا يوجد فرض صامت: حتى شاشة التحديث الإجباري تعرض سبب التحديث بوضوح، ورقم الإصدار، وبصمة `SHA-256`، وزر «التحميل عبر المتصفح» (مع زر إغلاق للمعاينة المحلية فقط لأن النسخة لا تمنع العمل دون اتصال).

### 2. الخيار المستقبلي الاختياري (Flavor منفصل لمن يطلب فحصًا داخل التطبيق)
إذا أراد نورالدين لاحقًا فحص `update.json` تلقائيًا من داخل التطبيق عند ضغط زر المستخدم:
- أنشئ `productFlavor` اختياري باسم `onlineUpdate` يضيف `<uses-permission android:name="android.permission.INTERNET" />` في `app/src/onlineUpdate/AndroidManifest.xml` **فقط**، مع إبقاء النسخة الأساسية `offline` بصفر أذونات.
- لا تُضف `REQUEST_INSTALL_PACKAGES` إلا إذا أردت تثبيتًا مباشرًا داخل التطبيق؛ الأفضل والأكثر أمانًا إرسال المستخدم إلى المتصفح أو مدير ملفات النظام.
- اشترط التحقق من `sha256` قبل عرض ملف التحميل أو تشغيله، ومنع أي طلب HTTP تلقائي قبل موافقة المستخدم (opt-in).

> **ملاحظة حول ملفات المساهم الآخر في الجذر:** توجد في المستودع ملفات نموذج أولي منفصل بلغة Java (`src/`, `build.sh`, `AndroidManifest.xml`) تتضمن أذونات `INTERNET` و `REQUEST_INSTALL_PACKAGES`. تلك الملفات **ليست** جزءًا من تطبيق Gradle/Kotlin/Compose الأساسي (`:app` و `:core`) ولم تُحذف احترامًا لتعديلات المساهم، بينما يُبنى الإصدار الرسمي `v1.0.0` من وحدة `:app` النظيفة بصفر أذونات شبكة.
