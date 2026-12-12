# Nanote v2.3.8 — تحديث الجودة والاستقرار (40 إصلاحاً مدققاً)

مراجعة شاملة بالتدقيق الثابت لكل طبقات التطبيق: البيانات، الإدخال، الأداء، شاشات الإعدادات، محرك الدراسة، والترجمة — **40 إصلاحاً مُدقَّقاً** (versionCode 28).

## طبقة البيانات والثبات | Data & stability
- **كتابات ذرّية متعددة الخطوات** لإنشاء/استيراد/تكرار الدفاتر والصفحات (Room withTransaction) — لا حالات وسيطة تالفة إن انقطعت العملية.
- **تفضيلات لا تنهار أبداً**: ملف DataStore تالف يُعاد ضبطه تلقائياً بدل حلقة الانهيار عند الإقلاع.
- **قراءات الصفحات لا ترمي استثناءات**، والصفحة التالفة تُعرض كعنصر نائب بدل الكتابة فوقها بفراغ.
- **مسح كامل لحالة الصفحات المحذوفة** (المفردة والمتعددة) من الذاكرة — لا أشباح بعد التراجع.
- **تراجع حذف الصفحة يعيد المحتوى فعلاً** من القرص (كان يعيد صفحة فارغة).
- **لصق الصور عبر الدفاتر**: تُنسخ ملفات الصورة إلى الدفتر الجديد تلقائياً.

## الأداء والإدخال | Performance & input
- **حارس 350 مللي ثانية** يمنع الحفظ من التسابق مع الكتابة النشطة حتى عند طلب التصدير.
- **فتح/إغلاق PDF على خيط IO** مع سقف ذاكرة صلب وحماية قسمة الصفر.
- **تصدير PDF ذرّي كلياً**: تسلسل (mutex) + ملف مؤقت فريد + fsync + إعادة تسمية ذرّية + تنظيف عند الفشل.
- **مرشح أجهزة الرقمنة الخارجية** في مراقب القلم.
- **تصادم حبر دقيق على مستوى المقاطع** للاسو والممحاة الدقيقة.

## الشاشات والإعدادات | UI & settings
- **الكاميرا في محرر الصور**: استرجاع آمن من فشل الإطلاق (إشعار بدل انهيار) + حماية القص عند تغير التحديد.
- **منزلقات النسب المئوية**: الشفافية فقط تُعرض كنسبة (نصف القطر والحدود بقيمها الحقيقية).
- **ضغط طويل في شبكة الصفحات** = دخول مباشر للتحديد المتعدد مع اهتزاز تأكيدي.
- **بحث المكتبة يسجل عند الضغط على زر البحث** في لوحة المفاتيح بدل كل ضغطة حرف — وسجل البحث تفاعلي حياً.
- **تصدير عدة دفاتر دفعة واحدة** عبر ViewModel مع مشاركة تلقائية عند الاكتمال.
- **نافذة الترجمة العائمة لا تخرج من الشاشة أبداً** (مقيدة بالحدود).
- **إعدادات ذرّية في كل الشاشات**: قراءة-تعديل-كتابة داخل معاملة DataStore واحدة — لا كتابات متسابقة ولا لقطات قديمة.

## محرك الدراسة | Study engine
- **نتيجة OCR تُستخدم فعلاً** في تحليل الملفات الممسوحة ضوئياً.
- **مستخرج DOCX/PPTX يتعامل مع الملفات المعطوبة** (معالجة namespaces) + تنظيف الملفات المؤقتة عند الفشل.
- **أسئلة الفراغ الرقمي تحجب القيمة الصحيحة** من الجملة نفسها.
- **كشف العناوين المرقمة** لا يصنف الجمل المرقمة كعناوين.
- **جدولة المراجعة isDue مصححة** + حفظ جلسة التدريب عند الخروج + البطاقات تتبع التسمية حياً.

## الترجمة | Translation
- **اللغة المعلقة محفوظة** عند تبديل اللغات أثناء الطلب.
- **إلغاء آمن** لعمليات ML Kit (لا تسريب موارد).

## English
40 audited fixes: atomic multi-statement data writes, corruption-proof DataStore (auto-reset), never-throw page reads, cross-notebook image paste, delete-page state purge with content-restoring undo, 350ms mid-gesture flush guard, IO-thread PDF rendering with hard area ceiling, serialized atomic PDF export, external-digitizer filter, segment-accurate ink hit-testing, camera failure recovery in the image editor, percent-slider formatting, pages-grid long-press multi-select, IME-committed library search with reactive recents, ViewModel batch export, bounds-clamped translation popup, atomic RMW settings writes on every screen, OCR results actually used in study analysis, namespace-safe OOXML extraction, verbatim numeric fill-blank cloze, numbered-heading detection fix, isDue scheduling fix, session-preserving review, pending-language translation snapshot, cancellation-safe ML Kit.

## التثبيت | Install
**Nanote-v2.3.8.apk** (Android 8.0+)

نفس مفتاح التوقيع — يُثبَّت فوق الإصدار السابق مباشرة مع الاحتفاظ بملاحظاتك.

> This release is signed with the same key as previous versions (v1.2.0+), so you can install it directly over the previous version and keep all your notes.
