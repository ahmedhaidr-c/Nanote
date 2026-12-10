# Nanote v2.3.2 — التشخيص الكامل والدرع النهائي ضد توقف التطبيق

## لماذا لم يكن v2.3.1 كافياً | Why v2.3.1 wasn't enough

أصلح v2.3.1 كل مشاكل **الذاكرة** (ميزانيات البكسل، المصغّرات، ANR الخروج). لكن تحقيق v2.3.2 كشف الفئة الثانية من الانهيارات — وهي فئة **لا يمكن لأي `try/catch` في العالم إيقافها**:

## السبب الحقيقي المتبقي | The remaining root cause

**محرك العرض الأساسي في أندرويد (pdfium) هو كود Native.** بعض ملفات PDF الممسوحة ضوئياً (خاصة ملفات المحاضرات العربية المولدة من برامج مسح/OCR) تجعل pdfium ينهار بـ **SIGSEGV داخلي** — فيموت التطبيق فوراً وبصمت:

- عند فتح المحاضرة: أول عملية رسم للصفحة الأولى تقتل العملية.
- أثناء التقليب: الوصول لصفحة معطوبة يقتل العملية.
- **حتى في الشاشة الرئيسية**: بطاقة الملف نفسها تعرض مصغّرتها عبر pdfium — لذلك "يغلق التطبيق وحده بعد فترة" حتى دون فتح أي ملف.
- نفس الملف يكرر الانهيار دائماً، وكل إصلاحات الذاكرة لا تمسه — لأنه انهيار أصلي لا استثناء Java.

## الإصلاح | The fix

1. **محرك عرض مزدوج مع عزل تلقائي**: كل ملف يُرسم افتراضياً بالمحرك السريع (pdfium). الملف الذي يُسقط التطبيق يُنقل **دائماً وبشكل دائم** إلى محرك PDFBox النقي بجافا — أبطأ قليلاً لكنه **مستحيل الانهيار** (كل أخطائه استثناءات قابلة للالتقاط). الملف السيئ يُعرض بدلاً من أن يقتل التطبيق.
2. **سجل جنائي للانهيارات الأصلية (render ledger)**: قبل كل عملية pdfium يُكتب علامة على القرص (الملف + الصفحة). إذا مات التطبيق داخل الكود الأصلي، تعرف التشغيلة التالية **بالضبط أي ملف وأي صفحة قتلته** وتعزله فوراً — الملف نفسه لا يمكنه قتل التطبيق مرتين أبداً.
3. **نظام تقارير الانهيار**: كل استثناء Java غير معالج يُسجل كاملاً (المسار + الجهاز + الذاكرة + آخر 40 خطوة نشاط). بعد أي توقف تظهر نافذة صغيرة فيها ملخص السبب وزر **مشاركة التقرير** — أرسله لي إن ظهر أي توقف متبقٍ وسيكون السبب مكتوباً فيه حرفياً.
4. فشل pdfium مرتين في Java لأي ملف → يُنقل تلقائياً للمحرك الآمن دون انتظار انهيار أصلي.
5. تحصين إضافي: تحميل المحرر لم يعد يسمح لأي خطأ قرص/قاعدة بيانات بقتل التطبيق عند فتح أي دفتر.

## لا تغييرات في التصميم أو الميزات
كل شيء كما هو: القلم، Undo/Redo، الكانفس اللانهائي، الترجمة، محرك الدراسة — بدون أي قيود جديدة على عدد الصفحات أو الجودة.

---

# English summary

## What v2.3.1 couldn't fix
v2.3.1 fixed every memory problem (pixel budgets, thumbnails, exit ANR). The remaining crash class is **native**: the platform PDF engine (pdfium) runs native code, and certain scanned lecture PDFs make it SIGSEGV — the process dies instantly, uncatchable by any try/catch. That explains every symptom: crash on opening the lecture, crash while paging, and crash while idle on the home screen (the file's thumbnail card also renders through pdfium). The same file kills the app every time; memory fixes never touch it.

## What v2.3.2 does
1. **Dual-engine rendering with auto-quarantine**: files render through the fast platform engine by default; any file that kills (or twice fails) it is permanently moved to the pure-Java PDFBox engine — slower, but impossible to crash. A bad file now displays instead of killing the app.
2. **Render ledger forensics**: a disk marker (file + page) precedes every pdfium call; if the process dies inside native code, the next launch identifies the exact culprit and quarantines it — the same file can never kill the app twice.
3. **Crash reporter**: every uncaught Java exception is logged (stack + device + memory + last 40 breadcrumbs); after any stop, a small dialog offers a one-tap **share report** button.
4. Editor open no longer lets a disk/DB error kill the app.

No feature, design, or quality changes — same pen, canvas, undo/redo, translation and study engines.

> يوقّع هذا الإصدار بنفس مفتاح الإصدارات السابقة (v1.2.0+) — ثبّته فوق النسخة الحالية واحتفظ بكل ملاحظاتك.
