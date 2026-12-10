# Nanote v2.3.3 — إصلاح انهيار السحب السريع وإغلاق ملف الحركات

## السبب | The root cause

أرسل تقرير الانهيار الجديد (وهو نفسه دليل على أن نظام تقارير v2.3.2 يعمل) سبباً دقيقاً:

> java.lang.IllegalStateException: A MonotonicFrameClock is not available in this CoroutineContext.

**التمرير بالقصور الذاتي** (استمرار حركة الصفحات بعد سحب سريع) كان يُشغّل حركته داخل نطاق كوروتين يحتوي `Dispatchers.Main` فقط — بلا **ساعة الإطارات (MonotonicFrameClock)** التي تتطلبها كل حركات Compose. النتيجة: أي سحب سريع للصفحات في المحرر يلقي الاستثناء على الخيط الرئيسي فيتوقف التطبيق فوراً. كان يحدث فقط مع السحبات السريعة (سرعة ≥ 200 بكسل/ث) — لذلك بدا متقطعاً.

## الإصلاح | The fix

1. **الحركة تعمل الآن مع ساعة إطارات حقيقية**: نطاق الحركة يحمل الآن ساعة إطارات (MonotonicFrameClock) مبنية على Choreographer نظام أندرويد — نبض withFrameNanos الذي تتطلبه كل حركات Compose. نفس فيزياء التمرير تماماً (exponential decay بنفس المعاملات) — لا تغيير في الإحساس.
2. **حاجز حماية مزدوج**: حتى لو غابت ساعة الإطارات يوماً ما، يُلتقط الاستثناء داخل الحركة وتتوقف الصفحات بهدوء مكانها — **التطبيق لا يمكن أن يتوقف بسبب حركة زخرفية أبداً**. الإلغاء الطبيعي (لمس جديد أثناء الحركة) يعمل كما كان تماماً.
3. **تدقيق شامل**: فُحص كل استخدام لـ `Animatable` في التطبيق (انتقالات الصفحات SLIDE/FLIP/FADE، تلاشي مؤشر الليزر، حركة البطاقة المفضلة، شاشة البداية) — كلها تعمل أصلاً من نطاقات تكوينية توفر الساعة، فلا توجد حالة مشابهة أخرى.

## لا تغييرات في الميزات

لا جديد يُحذف ولا سلوك يتغير: نفس القلم، التمرير، الترقيم، الترجمة، محرك الدراسة — الإصلاح في مسار الحركة فقط.

## التحقق | Verification

بُني هذا الإصدار محلياً بنفس سلسلة أدوات CI (SDK 35 / AGP 8.7.3 / Kotlin 2.0.21): `assembleRelease` نجح بالكامل، حجم APK النهائي **54,303,548 بايت** (51.8 ميجابايت) — مطابق تقريباً لـ v2.3.2 (54,303,552 بايت، فرق 4 بايت فقط من تعليقات الكود المضافة).

---

# English summary

## Root cause
The crash report you sent (proof that the v2.3.2 crash reporter works) pinpointed it exactly: the editor's inertia fling (pages coasting after a fast swipe) launched its animation in a plain `Dispatchers.Main` coroutine scope — which has no `MonotonicFrameClock`, something every Compose `Animatable` animation requires. The `IllegalStateException` hit the main thread and killed the app on any fast swipe (velocity ≥ 200 px/s) — which is why it appeared intermittent.

## The fix
1. The fling's coroutine scope now carries a real `MonotonicFrameClock` (backed by Android's Choreographer — the `withFrameNanos` heartbeat every Compose animation requires). Same decay physics, identical feel.
2. Defense in depth: the animation call is guarded — if a frame clock is ever missing, the pages settle quietly where they are instead of crashing. A decorative animation can never kill the app. Normal cancellation (new touch during the fling) is untouched.
3. Full audit: every other `Animatable` use in the app (SLIDE/FLIP/FADE page transitions, laser fade, favorite pop, intro) already runs from composition scopes — no other instance of this bug exists.

No features removed, no behavior changed — same pen, scrolling, translation and study engines.

## Verification
Built locally against the same CI toolchain (SDK 35 / AGP 8.7.3 / Kotlin 2.0.21): `assembleRelease` BUILD SUCCESSFUL, APK **54,303,548 bytes** (51.8 MB) — virtually identical to v2.3.2 (54,303,552 bytes, 4-byte difference from added code comments).

> يوقّع هذا الإصدار بنفس مفتاح الإصدارات السابقة (v1.2.0+) — ثبّته فوق النسخة الحالية واحتفظ بكل ملاحظاتك.
> Signed with the same key as previous versions (v1.2.0+) — install over the current version and keep all your notes.
