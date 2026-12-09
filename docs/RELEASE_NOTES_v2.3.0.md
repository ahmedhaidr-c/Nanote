# Nanote v2.3.0 — Release Notes | ملاحظات الإصدار

## What's new | الجديد

### v2.3.0 — إصلاح انهيار الصور + تجربة اختبار جديدة + المحرك الهجين

**إصلاح انهيار الصور (حرج)** | Image crash fix (critical):
- الصور المستوردة (كاميرا/معرض/حافظة) تُعاد الآن بترميز مضغوط بحد أقصى 2048 بكسل — لم يعد التطبيق يتجمد أو يخرج عند إضافة صورة أو عند إعادة فتح ملف يحتوي صوراً.
- فك ترميز الصور للعرض أصبح محدود الذاكرة مع تسخين ذاكرة الصور في الخلفية عند فتح الدفتر.
- Imported photos (camera/gallery/clipboard) are re-encoded to a bounded 2048 px JPEG and display decoding is memory-capped — the app no longer freezes or crashes when adding images or reopening notes that contain images; the image cache is warmed in the background on open.

**تجربة الأسئلة والاختبار الجديدة** | New quiz experience:
- لا تُعرض الإجابة الصحيحة قبل الإجابة؛ بعد اختيارك يحكم التطبيق فوراً، وعند الخطأ يعرض الإجابة الصحيحة مع الشرح بخط صغير وموقع الإجابة من الملف الأصلي (الملف والصفحة والجملة الأصلية).
- تحرير أي سؤال أثناء الاختبار نفسه (النص والخيارات والإجابة الصحيحة) — والبطاقات أيضاً أثناء المراجعة.
- بطاقات المراجعة تعرض مصدر البطاقة (الملف والصفحة) على ظهر البطاقة.
- Correct answers are hidden until you pick; the pick is judged instantly; a wrong pick reveals the correct answer, the source sentence in small print and the file · page it came from. Every question is editable during practice and every card during review (NotebookLM-style).

**محرك التعلم الهجين (جديد — اختياري)** | Hybrid learning engine (new, optional):
- وضع «التحقق المعزز عبر الإنترنت»: يتحقق من المفاهيم الطبية عبر مصادر موثوقة (PubMed، MeSH، Wikidata، Wikipedia) على مستوى المصطلح فقط — لا يغادر مستندك الجهاز أبداً ولا تُستخدم أي مفاتيح API.
- خمس حالات تحقق: موثّق / موثّق جزئياً / غير موثّق / متعارض / بحاجة لمراجعة، مع تسجيل المصادر وروابطها وتاريخ الاسترجاع والنص الداعم.
- عند انقطاع الإنترنت يعود المحرك تلقائياً للوضع المحلي بالكامل دون أي توقف — والتوليد يعمل دائماً.
- تخزين مؤقت للنتائج على الجهاز (7 أيام) لتقليل الطلبات وحماية الخصوصية.
- Enhanced Online mode verifies medical concepts against PubMed, MeSH, Wikidata and Wikipedia with term-level queries only — your document never leaves the device, no API keys. Five verification states with recorded citations (source, link, retrieval date, supporting text). Automatic offline fallback keeps generation working without a connection; lookups are cached on-device for 7 days.

## Install | التثبيت
**Nanote-v2.3.0.apk** (Android 8.0+)

1. حمّل ملف APK من صفحة الإصدار
2. فعّل "التثبيت من مصادر غير معروفة" عند الطلب
3. ثبّت وافتح التطبيق

> يوقّع هذا الإصدار بنفس مفتاح الإصدارات السابقة (v1.2.0+)، لذلك يمكن تثبيته **فوق النسخة السابقة مباشرة** مع الاحتفاظ بملاحظاتك.
>
> This release is signed with the same key as previous versions (v1.2.0+), so you can install it **directly over the previous version** and keep all your notes.
