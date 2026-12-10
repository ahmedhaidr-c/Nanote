# Nanote v2.3.5 — كتابة بالقلم دون انقطاع + بلا نقطة تحويم

## المشكلة | The problem

تقريران من نفس المستخدم على Xiaomi/Android 16 بعد v2.3.4:

1. **الكتابة/المسح ينقطع**: عند الكتابة بالقلم (أو المسح بالممحاة) يتوقف الحبر بعد لحظات — وأحياناً خلال ثانية من بدء الكتابة — ولا يعود إلا برفع القلم والبدء من جديد. ويتكرر مع كل أدوات شريط الأدوات: الممحاة وأنواع الأقلام المختلفة.
2. **نقطة مؤشر التحويم**: نقطة/حلقة تظهر عند تقريب القلم من الشاشة دون ملامستها، تشوّش الكتابة وتعيق الاستخدام السلس — المطلوب إزالتها نهائياً.

## السبب الجذري | Root causes

**أ) راحة اليد تسبق القلم.** عند الكتابة الطبيعية تلمس راحة اليد الزجاج قبل طرف القلم بلحظات. الإيماءة في هذا التطبيق تبدأ بأول لمسة: إذا كانت اللمسة الأولى إصبعاً (الكف)، بدأت الإيماءة كـ«تحريك/تقريب» — وعندما يصل القلم بعد ذلك كانت الإيماءة مستمرة (لا DOWN جديد) فيبقى القلم أسيراً لوضع التحريك: **لا كتابة ولا مسح حتى يُرفع القلم ويبدأ من جديد**. نفس السلوك ينطبق على طرف القلم الخلفي (الممحاة) لأنه لم يكن مشمولاً بمنطق رفض راحة اليد، فهبوط الكف أثناء المسح كان يوقفه ويحوّل الإيماءة لتقريب.

**ب) نقطة التحويم مرسمة في التطبيق** (حلقة زرقاء بنقطة مركزية، مضمّنة افتراضياً) إضافة إلى نقطة التحويم الخاصة بالنظام على Android 14+. كما أن جمع حالة القلم الحية كان يعيد تركيب لوحة الرسم كاملة مع **كل حدث قلم** — حمل عبثي على الخيط الرئيسي أثناء الكتابة.

**ج) كشف «الثبات»** (تقويم القلم الفسفوري / تحويل الحلقة إلى تحديد) كان يعتمد على انقطاع الأحداث فقط: تجمّد الخيط الرئيسي (حفظ تلقائي، رسم ثقيل) ينتج «صمت أحداث» مطابقاً لسكون القلم، فتنطلق الميزة خطأً.

## الإصلاح | The fix

1. **أولوية القلم (Stylus preemption)**: لحظة يلامس القلم الشاشة في أي إيماءة بدأت بإصبع، يستولي القلم على الإيماءة بالكامل — تبقى الكتابة (قلم/قلم فسفوري) أو المسح أو التحديد اللاسو تبدأ من موضع القلم فوراً في منتصف الإيماءة، وتُنهى إيماعة الإصبع نظيفاً. **لا حاجة لرفع القلم أبداً بسبب هبوط الكف أولاً.**
2. **رفض راحة اليد يشمل طرفي القلم**: الشرط كان `isStylus` فقط؛ أصبح `(isStylus || isPenEraser)` — فأصبح المسح بطرف الممحاة محمياً من هبوط الكف مثل طرف الكتابة، وتحويل التقريب بلمستين لم يعد يُطلق عندما تكون الإصبع الثاني هو كفّ راحة اليد أثناء عمل القلم.
3. **إزالة نقطة التحويم كلياً**: حُذف رسم الحلقة من لوحة الرسم، وحُذف قسم إعداداتها من مركز إعدادات القلم، وأخفي **مؤشر التحويم الخاص بالنظام** أثناء تحويم القلم (أيقونة شفافة تُستبدل بالافتراضية عند ابتعاد القلم — سلوك الفأرة وغيرها دون تغيير).
4. **أداء**: لم تعد لوحة الرسم تجمع حالة القلم الحية (كانت تُعيد تركيبها مع كل حدث قلم) — تحديثات مراقب القلم تُقرأ الآن تفاعلياً فقط في شاشات التشخيص وغير تفاعلياً في رفض الكف.
5. **تصلب كشف الثبات**: بعد مهلة الثبات الأساسية يُمنح القلم نافذة سماح قصيرة إضافية؛ إذا وصل حدث خلالها كان الخيط الرئيسي متجمداً لا القلم ساكناً — لا انطلاقات خاطئة لميزات التقويم/التحويل.

## لا تغييرات في الميزات

كل الميزات كما هي: الأقلام والضغط والميل، الأزرار الجانبية، الممحاة، رفض راحة اليد وأوضاعه، اللاسو، الترجمة، PDF، محرك الدراسة. نقطة التحويم أُزيلت بطلب صريح من المستخدم لأنها كانت تشوّش الكتابة.

## التحقق | Verification

بُني محلياً بنفس سلسلة أدوات CI (SDK 35 / AGP 8.7.3 / Kotlin 2.0.21) — `assembleRelease` نجح بلا أخطاء. ثم بُني APK موقّع عبر GitHub Actions.

---

# English summary

## Fixed: pen writing / erasing stopped until the pen was lifted

- **Root cause A — the palm lands before the pen.** The gesture started with the palm as a finger pan; when the pen arrived mid-gesture there was no new DOWN, so the pen stayed trapped in pan mode: no ink, no erasing, until the pen was lifted. **Fix: stylus preemption** — the moment the pen touches in any finger-started gesture it takes the gesture over entirely and writing/erasing/lasso begins mid-gesture at the pen position. The finger gesture is ended cleanly.
- **Root cause B — the eraser end was excluded from palm rejection** (`isStylus`-only check), so the palm landing while erasing ended the erase and converted the gesture to pinch-zoom. Now both pen ends are protected, and the two-pointer-to-zoom conversion ignores a palm arriving while the pen is working.

## Removed: the hover dot

- The in-app hover ring (blue ring + center dot, default-on) is gone — from the canvas drawing and from the stylus settings screen. The **system** stylus hover pointer is hidden as well while the pen floats (a transparent pointer icon replaces it and the platform default is restored when the pen leaves — mouse behavior untouched).

## Hardening & performance

- The canvas no longer collects the live stylus state (it recomposed the whole canvas on every stylus event).
- Hold-still detection (highlighter straighten / circle-to-lasso) gained a grace window: a busy main thread can no longer fake "pen held still" and misfire.
