# Nanote v2.3.6 — إصلاح جذري لتوقف الكتابة عند وميض السحابة

## المشكلة | The problem

رغم إصلاح v2.3.5 لأولوية القلم، ظل التقرير قائماً: عند الكتابة لمدة قصيرة (نحو ثانية) **يتوقف الحبر** حتى يُرفع القلم، وفي تلك اللحظة بالضبط **تتحدث أيقونة الحفظ (السحابة) بجانب اسم الملف** — ثم يمكن الكتابة مجدداً لفترة قصيرة جداً ويتكرر الأمر، مع كل الأدوات (الممحاة وأنواع الأقلام).

القرينة الحاسمة: تزامن التوقف مع تحديث السحابة. التوقف ليس في منطق الإدخال — بل في **خط أنابيب الحفظ التلقائي نفسه**.

## السبب الجذري | Root cause

حلقة الحفظ التلقائي كانت تدور كل 700 مللي ثانية **دون أي إدراك لما إذا كان المستخدم يكتب في تلك اللحظة**:

```
while (true) { delay(700); flushDirty() }
```

مع أول جرة حبر تصبح الصفحة «متسخة» (dirty)، فتطلق الدورة التالية — في منتصف الكتابة — سلسلة ثقيلة:

1. **ترميز JSON كامل للصفحة** (قد تبلغ ميجابايتات مع صفحة ممتلئة) — إنشاء سلاسل ضخمة كل 700ms يُغرق مجمع الذاكنة (GC) ويُوقّف الخيط الرئيسي بفواصل جامعة.
2. **كتابة قاعدة البيانات** (`touchNotebook` تحدّث `updatedAt` وصفحة القراءة في كل مرة) — والكتابة تعيد إطلاق تدفق `observeNotebook`.
3. **إعادة انبعاث التدفق → تحديث الحالة → إعادة تركيب كاملة لشاشة المحرر بأكملها** (الشاشة تجمع كائن الحالة الكلي) بينما القلم يرسم على لوحة الرسم — على الأجهزة المتوسطة يسرق ذلك إطارات الخيط الرئيسي فيتوقف تتبع الحبر للأحداث حتى يفرغ الطابور عند رفع القلم — وهي اللحظة التي تنقلب فيها السحابة إلى «محفوظ».

لهذا لم يُصلح v2.3.5 المشكلة: القلم لم يكن أسير وضع التحريك أصلاً — بل كان الخيط الرئيسي يُجوَّع دورياً أثناء الإيماءة نفسها. والسبب يسري على كل الأدوات لأن كل أداة تُعلّم الصفحة «متسخة».

## الإصلاح | The fix

1. **حفظ واعٍ بالإدخال (input-aware autosave)**: لوحة الرسم ترسل «نبضة قلب» إلى الـ ViewModel مع كل حدث مؤشر (هبوط/حركة أثناء أي إيماءة: كتابة، مسح، لاسو، تحريك، تقريب). الحفظ لا يعمل إطلاقاً ما دامت النبضات تتدفق، ولا يبدأ إلا بعد **هدوء حقيقي 1200ms** دون أي حدث لمس. اختيار «طابع زمني» بدل «عدّاد إيماءات» مقصود: إلغاء كوروتين الإيماءة لا يمكن أن يترك عدّاداً معلقاً يعطّل الحفظ للأبد.
2. **خنق كتابة قاعدة البيانات**: `touchNotebook` صارت تعمل فقط عند تغير الصفحة الحالية أو كل 5 ثوانٍ كحد أقصى — فلا مزيد من «عاصفة إعادة التركيب» أثناء العمل.
3. **حماية مراقب الدفتر**: إعادة انبعاث صفوف متطابقة من قاعدة البيانات لم تعد تعيد تركيب شاشة المحرر أصلاً (مقارنة كيان قبل التحديث).
4. **حفظ متسلسل لا يتراكب**: الحلقة تنتظر اكتمال كل عملية حفظ قبل التالية، والحفظ اليدوي (الخروج/التصدير) يعمل فوراً عبر مسار منفصل.
5. **حد أقصى لعمر البيانات غير المحفوظة**: الكتابة المتواصلة قد تمضي دقائق دون توقف 1200ms كامل (رفع القلم بين الكلمات أقصر من ذلك) — لذلك بعد 10 ثوانٍ من التغييرات غير المحفوظة يسمح بالحفظ عند أول توقف قصير (250ms — القلم مرفوع حتماً) — **وليس أبداً في منتصف الجرة**.

## لا تغييرات في الميزات

كل شيء كما هو: الحفظ التلقائي يعمل (وأكثر أماناً)، كل الأدوات، الأقلام والضغط، الممحاة بأنماطها، اللاسو، PDF، الترجمة، محرك الدراسة. التغيير في *توقيت* الحفظ فقط: أثناء الكتابة النشطة تظهر علامة «جارٍ الحفظ»، وبعد أول توقف قصير تتحول إلى السحابة — دون أي تجميد.

## التحقق | Verification

بُني محلياً بنفس سلسلة أدوات CI (SDK 35 / AGP 8.7.3 / Kotlin 2.0.21) — `assembleRelease` نجح بلا أخطاء (APK 54,303,548 بايت). ثم يُبنى APK موقّع عبر GitHub Actions.

---

# English summary

## Fixed: writing froze for ~1s at a time, recovering exactly when the cloud save icon flipped

- **Root cause:** the autosave loop ticked blindly every 700 ms — DURING active writing. Each tick JSON-encoded the whole dirty page (MB-scale allocations → GC pauses), wrote the notebook row to Room, and the Room write re-emitted the observed notebook flow, which recomposed the ENTIRE editor screen while the pen was mid-stroke. On mid-range tablets that starved the main thread of input frames: the ink stopped following the pen until it was lifted — the exact moment the cloud icon flipped to "saved". Every tool was affected because every tool marks pages dirty.
- **Fix (input-aware autosave):** the canvas sends an input heartbeat on every pointer event; the flush never runs while events are flowing and waits for 1.2 s of genuine quiet. DB "touch" writes are throttled (page change or every 5 s), identical notebook rows no longer recompose the screen, saves are serialized (never overlap), and after 10 s of unflushed edits a flush needs only a brief 250 ms pen-up pause — never mid-stroke.
- No feature changes: autosave still works (and is safer — data is never lost on exit thanks to lifecycle + exit flushes).
