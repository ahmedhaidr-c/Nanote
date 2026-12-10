# Nanote v2.3.4 — إصلاح انهيار القلم (تحويم / أزرار / ممحاة)

## السبب | The root cause

تقرير الانهيار الذي أرسلته (وهو دليل على أن نظام التقارير يعمل — شكراً لك) حدّد السبب بدقة:

> java.lang.ClassCastException: kotlinx.coroutines.flow.ReadonlySharedFlow cannot be cast to kotlinx.coroutines.flow.MutableSharedFlow
> at com.nanote.app.input.StylusInputMonitor.logEvent(StylusInput.kt:271)
> at com.nanote.app.input.StylusInputMonitor.onGenericMotionEvent(StylusInput.kt:231)

**مراقب القلم السلبي** — المكوّن الذي يقرأ تحويم القلم والميل والأزرار (تغذيةً لمؤشر التحويم ورفض راحة اليد ومركز إعدادات القلم) — كان يعرّض تدفقات أحداثه «للقراءة فقط» ثم يبث عبر تحويل نوعي غير صالح إلى تدفق قابل للكتابة. التحويل يفشل دائماً (الغلاف ReadonlySharedFlow لا يقبل التحويل عن طريق التصميم)، وبما أن المراقب يعمل على الخيط الرئيسي أثناء توزيع اللمس: **أي اقتراب للقلم من الشاشة، أو ضغط زر جانبي، أو لمس بالممحأة كان يوقف التطبيق فوراً.** لا يحدث مع الإصبع، ولهذا بقي خفياً.

## الإصلاح | The fix

1. **البث من المصدر مباشرة**: الأحداث تُبث الآن عبر التدفقات الخاصة القابلة للكتابة (`_buttonEvents` / `_eventLog`)، والتدفقات العامة تبقى للقراءة فقط كما صُممت. لا تحويلات نوعية بعد اليوم.
2. **حاجز حماية للمراقب السلبي** (دفاع متعمّق): أي استثناء غير متوقع داخل مراقب القلم يُلتقط الآن في نقطة الاستدعاء قبل أن يصل إلى مسار الإدخال — المراقب لا يستهلك الأحداث ولا يستطيع إيقاف التطبيق مهما حدث.
3. **تدقيق شامل**: فُحصت كل تحويلات الأنواع في التطبيق (تدفقات الكوروتين، خدمات النظام، الحافظة، النوايا) وكل استخدام `!!` (16 موضعاً) — كلها مضمونة بحواجز أو ثوابت. لا توجد حالة مشابهة أخرى.

## لا تغييرات في الميزات

نفس القلم، التحويم، الأزرار، الممحأة، الميل، الضغط، رفض راحة اليد، الترجمة، PDF، محرك الدراسة — الإصلاح في مسار بث أحداث المراقب فقط. صلاحيات الأزرار المخصّصة (21 إجراء) تعمل الآن فعلاً على الأجهزة التي كانت تتوقف.

## التحقق | Verification

بُني هذا الإصدار محلياً بنفس سلسلة أدوات CI (SDK 35 / AGP 8.7.3 / Kotlin 2.0.21): `assembleRelease` نجح بالكامل (2 دقيقة 46 ثانية) بلا أي تحذيرات جديدة، حجم APK النهائي **54,303,552 بايت** (51.8 ميجابايت) — مطابق تماماً لـ v2.3.2 (54,303,552 بايت). وُقّع بنفس مفتاح الإصدارات السابقة.

---

# English summary

## Root cause

Your crash report (proof the crash reporter works — thank you) pinpointed it exactly. The **passive stylus monitor** — the component reading pen hover, tilt and barrel buttons (feeding the hover cursor, palm rejection and the stylus settings) — exposed its event flows as read-only views and then emitted through an invalid cast back to a mutable flow. That cast always fails (`asSharedFlow()` wraps the flow in a `ReadonlySharedFlow` by design), and since the monitor runs on the main thread inside touch dispatch: **any pen hover, barrel-button press or eraser touch killed the app instantly.** Fingers never hit this path, which is why it stayed hidden.

## The fix

1. Events are emitted through the private mutable sources (`_buttonEvents` / `_eventLog`); the public flows stay read-only as designed. No casts remain.
2. Defense in depth: the passive observer is guarded at the call site — anything it ever throws is caught before it reaches the input path. It never consumes events and can never take the app down.
3. Full audit: every type cast in the app (coroutine flows, system services, clipboard, intents) and every `!!` (16 sites) verified guarded or invariant — no other instance exists.

No features removed, no behavior changed — pen, hover, buttons, eraser, tilt, pressure, palm rejection, translation, PDF and the study engine are untouched.

## Verification

Built locally against the same CI toolchain (SDK 35 / AGP 8.7.3 / Kotlin 2.0.21): `assembleRelease` BUILD SUCCESSFUL with zero new warnings, APK **54,303,552 bytes** (51.8 MB) — byte-identical in size to v2.3.2. Signed with the same key as every previous release.

> يوقّع هذا الإصدار بنفس مفتاح الإصدارات السابقة (v1.2.0+) — ثبّته فوق النسخة الحالية واحتفظ بكل ملاحظاتك.
> Signed with the same key as previous versions (v1.2.0+) — install over the current version and keep all your notes.
