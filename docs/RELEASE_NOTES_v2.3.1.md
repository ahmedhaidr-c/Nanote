# Nanote v2.3.1 — إصلاح شامل لتوقف التطبيق وخروجه التلقائي

## المشكلة | The problem
- التطبيق **يتوقف ويخرج تلقائياً عند فتح أي محاضرة أو ملف**.
- ويخرج أيضاً **بعد فترة حتى بدون فتح أي محاضرة أو ملف**.

## الأسباب الجذرية | Root causes
1. **صفحات PDF ضخمة → صور نقطية عملاقة عند الفتح**: المحاضرات الممسوحة ضوئياً تعلّن أبعاد صفحات ضخمة، وكان سقف العرض يعتمد على العرض فقط (2400px)، فكانت الصفحة الواحدة تستهلك حتى ~32MB — والصفحات المرئية الثمانية معاً تعني انهيار OOM فوري عند فتح أي ملف.
2. **تسريب ذاكرة في شاشة المكتبة (انحدار v2.3.0)**: إصلاح الصور في v2.3.0 أضاف «تسخيناً» يفك ترميز حتى 16 صورة عند قراءة أي دفتر — وكان مسار **المصغّرات** في المكتبة يمر بنفس الدالة لكل بطاقة، فأصبحت الشاشة الهادئة تفك ترميز عشرات الصور العملاقة دفعة واحدة → ضغط الذاكرة → قتل التطبيق «بعد فترة».
3. **تجمّد وخروج عند مغادرة الملف (ANR)**: عند الخروج من المحرر كان التطبيق يغلق محرك PDF بشكل متزامن **على الخيط الرئيسي** بانتظار عمليات إصدار الصفحات الجارية — فيتجمّد الخيط الرئيسي ثوانٍ → ANR → النظام يقتل التطبيق.
4. **ملف PDF تالف أو محمي بكلمة مرور**: فتح المحرك كان يرمي استثناءً يهرب من مُجمّع حالة المحرر فيقتل العملية كلها فوراً.

## الإصلاحات | Fixes
- **حدّ مساحة لكل صفحة PDF يتبع ذاكرة الجهاز** (memoryClass: 3/5/8 ميغابكسل حسب الجهاز): الصفحة الواحدة لا تتجاوز أبداً ميزانية مساحة محسوبة داخل محرك الإصدار نفسه — مهما كانت أبعاد الصفحة المعلنة أو مستوى التكبير. ذاكرة التخزين المؤقتة للصفحات صارت تتبع حجم كومة الجهاز (24/48/64MB) بدل 64MB ثابتة.
- **إزالة تسخين الصور من مسار المصغّرات نهائياً**: المكتبة الآن تقرأ صفحة واحدة فقط لكل مصغّر (كانت تقرأ الدفتر كاملاً)، ولا يفك أي صورة إطلاقاً — انتهى استهلاك الذاكرة الهائل في شاشة المكتبة.
- **حد فك ترميز الصور للعرض 1600px** بدل 2048 (صغر 38% لكل صورة، بنفس الحدة البصرية عملياً) — والصور المستوردة تبقى محدودة عند الاستيراد.
- **فتح ملف PDF تالف/محمي لم يعد يقتل التطبيق**: يتحول إلى مستند فارغ بدل الانهيار الفوري.
- **الخروج من الملف لم يعد يسدّ الخيط الرئيسي**: إغلاق محرك PDF صار فورياً (لا ينتظر عمليات الإصدار أبداً) — لا ANR عند مغادرة أي محاضرة، والمحرك يُغلق في الخلفية عند إخفاء التطبيق.
- **استجابة لضغط الذاكرة (onTrimMemory/onLowMemory)**: عند اختفاء التطبيق في الخلفية أو نفاد ذاكرة النظام تُفرَّج كل ذاكرة التخزين المؤقت فوراً — لم يعد التطبيق هدفاً مفضلاً لقتل النظام وهو في الخلفية.
- **largeHeap**: التطبيق رسومي بطبيعته (حبر + PDF + صور) — رفع سقف الكومة يمنح هامش أمان إضافياً على الأجهزة المتوسطة.

> يوقّع هذا الإصدار بنفس مفتاح الإصدارات السابقة (v1.2.0+)، لذلك يمكن تثبيته **فوق النسخة السابقة مباشرة** مع الاحتفاظ بكل ملاحظاتك.

---

# English summary

## What was wrong
The app froze and exited on opening any lecture/file, and also exited after a while even when idle.

## Root causes
1. Scanned PDFs declare huge page sizes; renders were capped by width only, so one page could allocate ~32 MB — the visible set OOM-killed the app on open.
2. v2.3.0 regression: the image warm-up ran on the library thumbnail path (per card), decoding dozens of near-full-res images on an idle screen → memory pressure kill.
3. Leaving the editor closed the PDF renderer synchronously on the main thread behind queued renders → exit ANR → system kill.
4. A corrupt/password-protected PDF threw from inside the editor's collector → instant process death.

## What v2.3.1 does
- **Device-aware per-page area budget** enforced inside the render engine itself (3/5/8 MP by memoryClass) — no page can ever become a 30 MB bitmap; the page cache scales with the heap.
- Thumbnail path reads **one page** per card and decodes **no images at all**.
- Display decode capped at **1600 px** (38% smaller bitmaps).
- Corrupt/protected PDFs **degrade to blank documents** instead of crashing.
- Renderer close is **instant and non-blocking** (never waits behind renders) — exit ANR gone.
- **onTrimMemory/onLowMemory** free every bitmap cache when the app hides or memory runs low.
- `largeHeap` headroom for the ink/PDF/image workload.
