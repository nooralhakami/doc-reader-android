# مراجعة الواجهات الحديثة (Material 3 Expressive / 2027) — DocReader

تاريخ المراجعة: 29 ديسمبر 2026  
الإصدار المستخدم فعليًا في المشروع: `compose-bom:2026.05.01` ← `androidx.compose.material3:material3:1.4.0` و `androidx.compose.animation:animation:1.11.2`.

## ما طُبّق فعليًا وبأمان

1. **استبدال `TabRow` المتقادم:**
   - تم استبدال `TabRow` في [`LibraryScreen.kt`](../app/src/main/java/com/nooralhakami/docreader/ui/library/LibraryScreen.kt) بـ `PrimaryTabRow` (عند مقياس الخط الطبيعي) و `PrimaryScrollableTabRow` (تلقائيًا عند `fontScale >= 1.4f` وحتى `200%`) مع مؤشر `TabRowDefaults.PrimaryIndicator` ذي الزوايا المدوّرة.
2. **أشكال وخطوط معبّرة خفيفة (Expressive Shapes & Arabic Typography):**
   - تمت إضافة `DocReaderExpressiveShapes` و `DocReaderTypography` في [`ReaderTheme.kt`](../app/src/main/java/com/nooralhakami/docreader/ui/theme/ReaderTheme.kt) بزوايا أوضح ومسافات أسطر مريحة للحروف العربية وتشكيلها، دون تحميل خطوط خارجية تضخّم الـ APK.
3. **ألوان ديناميكية اختيارية (Dynamic Color — Android 12+):**
   - أُضيف مفتاح `useDynamicColor` (معطّل افتراضيًا `false` للحفاظ على تناسق أوضاع القراءة الأربعة: ورقي، بني دافئ، ليلي، أسود حقيقي).
   - عند تفعيله على أندرويد 12+ (`Build.VERSION.SDK_INT >= S`) تُستخدم `dynamicLightColorScheme` / `dynamicDarkColorScheme` مع الحفاظ على خلفية الأسود الحقيقي (`TRUE_BLACK`) ومظهر السيبيا (`SEPIA`).
4. **انتقالات خفيفة اختيارية (Expressive Motion):**
   - أُضيف مفتاح `useExpressiveMotion` (مفعّل افتراضيًا، مع خيار إيقافه من إعدادات القراءة) يتحكم بـ `AnimatedContent` خفيف (`180ms` fade + إزاحة أفقية قصيرة) عند التنقّل بين تبويبات المكتبة دون shaders أو ضبابية ثقيلة على الأجهزة الضعيفة (2 GB RAM).
5. **تحسينات الوصولية (TalkBack) وRTL:**
   - أُضيف `semantics { heading() }` على عنوان التطبيق وعناوين الأقسام («متابعة القراءة» واسم المجموعة النشطة).
   - أُضيف `semantics(mergeDescendants = true)` على بطاقات «متابعة القراءة» ومنطقة فتح الملف في صفوف القائمة، مع إبقاء أزرار المفضلة/المجموعات/الإزالة مستقلة وقابلة للتركيز بمساحة لمس `48dp`.
   - أُضيفت شارة tonal pill خفيفة للوضع دون إنترنت (`دون إنترنت 100%`) وزر `ic_info` لفتح نافذة «التحديثات وحول التطبيق».

## ما اُقترح ولم يُطبّق الآن (ولماذا)

| الاقتراح في Material 3 Expressive | القرار | السبب |
|---|---|---|
| `MaterialExpressiveTheme` (API تجريبي) | مؤجّل | يتطلب `material3` ألفا غير مستقر (`@ExperimentalMaterial3ExpressiveApi`) ويزيد مخاطرة كسر البناء مع Rea وCI. |
| مؤشرات متموجة مستمرة (`WavyProgressIndicator`) | مستبعد | تحريك مستمر على CPU/GPU يستنزف البطارية ويسبب تقطيعًا على أجهزة 2 GB RAM وAndroid 8. |
| ضبابية الخلفية الحية (`RenderEffect` blur / glassmorphism) | مستبعد | مكلفة على الأجهزة الاقتصادية ومدعومة فعليًا فقط على أندرويد 12+؛ استعضنا عنها بأسطح `tonalElevation` خفيفة. |
| شريط أدوات عائم (`FloatingToolbar`) | مؤجّل لنسخة v1.1 | يتطلب إعادة اختبار تخطيط شاشات القراءة الثلاث مع خط 200% والتأكد من عدم حجب النص. |
| تحميل خطوط عربية مخصصة داخل APK (مثل Amiri/Noto Naskh) | مستبعد افتراضيًا | يزيد حجم APK بعدة ميغابايت؛ نعتمد على خطوط النظام مع ضبط `lineHeight` المريح. |

## التوافق مع القيود

- **صفر مكتبات إضافية:** كل التحسينات من حزمة `material3:1.4.0` و `animation:1.11.2` الموجودة مسبقًا.
- **عربي RTL أولًا:** تم استخدام `start`/`end` وحواف ديناميكية وتنسيق مناسب لـ `ar-rSA-ldrtl`.
- **حجم لمس أدنى:** جميع الأزرار والرقائق والتبويبات `>= 48dp`.
