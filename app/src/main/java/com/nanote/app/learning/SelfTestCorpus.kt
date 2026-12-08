package com.nanote.app.learning

/**
 * Sample lecture corpus for the in-app engine self-test (and the "try a
 * sample" shortcut on the generate screen). Content mirrors real medical
 * lectures: structured, table-like, bilingual, messy, duplicated and
 * incomplete documents. The counts asserted by [SelfTest] are documented
 * per case.
 */
object SelfTestCorpus {

    class SampleCase(
        val id: String,        // stable id, e.g. "en_lecture"
        val title: String,     // short English title of the case
        val text: String      // the raw document text (multi-line)
    )

    val cases: List<SampleCase> = listOf(
        SampleCase(
            "en_lecture",
            "Structured English medical lecture",
            """
Hypertension — Pathophysiology and Management

Hypertension is defined as a persistent elevation of arterial blood pressure above 140/90 mmHg. Primary hypertension, also called essential hypertension, refers to high blood pressure with no identifiable secondary cause, and it accounts for about 90 percent of all cases. Secondary hypertension is defined as elevated blood pressure caused by an identifiable underlying condition.

Secondary hypertension is commonly caused by renal artery stenosis. Another notable cause is pheochromocytoma, a catecholamine-secreting tumor of the adrenal medulla.

Risk factors include age over 60 years, obesity, high salt intake, family history of hypertension, and physical inactivity.

The symptoms include headache, dizziness, visual blurring, and epistaxis, although many patients remain asymptomatic for years.

Complications include stroke, myocardial infarction, heart failure, chronic kidney disease, and retinopathy.

The gold standard investigation for hypertension diagnosis is ambulatory blood pressure monitoring. Investigations include a complete blood count, serum electrolytes, urinalysis, an electrocardiogram, and an assessment of renal function.

Hypertension is classified into 4 stages: stage 1, stage 2, stage 3, and stage 4 (mild, moderate, severe, and very severe). The normal range of blood pressure is 120/80 mmHg. Stage 2 hypertension is defined as 160/100 mmHg or above.

Beta blockers refer to drugs that block beta-adrenergic receptors. Beta blockers work by blocking beta-adrenergic receptors, which reduces heart rate and cardiac output. Treatment consists of lifestyle modification combined with pharmacological therapy, and thiazide diuretics are considered first-line agents for uncomplicated hypertension. Unlike ACE inhibitors, beta blockers do not cause a dry cough. Beta blockers are contraindicated in patients with severe asthma.

Summary: hypertension is a chronic, controllable condition. Early diagnosis, regular monitoring, and adherence to treatment prevent most complications.
            """.trimIndent()
        ),
        SampleCase(
            "ar_lecture",
            "Structured Arabic medical lecture",
            """
فقر الدم — التعريف والتشخيص والعلاج

يُعرَّف فقر الدم بأنه انخفاض في عدد كريات الدم الحمراء أو مستوى الهيموغلوبين في الدم. فقر الدم بعوز الحديد يعني نقص الحديد اللازم لتصنيع الهيموغلوبين. الهيموغلوبين هو البروتين الحامل للأكسجين داخل كريات الدم الحمراء.

ينجم فقر الدم بعوز الحديد عن نقص الحديد الغذائي أو فقدان الدم المزمن.

تشمل عوامل الخطر كل من الحمل والطمث الغزير وسوء الامتصاص والنظام الغذائي الفقير بالحديد.

تشمل الأعراض التعب والشحوب وضيق النفس وخفقان القلب والدوخة.

من مضاعفات فقر الدم الشديد قصور القلب وتأخر النمو عند الأطفال.

يُشخَّص فقر الدم بعوز الحديد بأفضل طريقة عبر تحليل صورة الدم الكاملة (CBC) ومستوى الفيريتين في المصل.

يتكون العلاج من مكملات الحديد الفموية والنظام الغذائي الغني بالحديد.

يُصنَّف فقر الدم إلى ثلاثة أنواع: فقر دم صغير الكريات، فقر دم طبيعي الكريات، وفقر دم كبير الكريات.

تتراوح القيمة الطبيعية للهيموغلوبين عند الرجال بين 13 و17 غراماً لكل ديسيلتر.

تعمل مكملات الحديد على تعويض النقص في مخازن الحديد في الجسم مما يزيد تصنيع الهيموغلوبين.

على عكس فقر الدم بعوز الفيتامين B12، لا يسبب فقر الدم بعوز الحديد اضطرابات عصبية.
            """.trimIndent()
        ),
        SampleCase(
            "en_tables",
            "Table-like and list content",
            """
Shock — Quick Reference Card

Types of shock: Hypovolemic, Cardiogenic, Distributive, Obstructive.

Risk factor: Smoking
Risk factor: Obesity
Risk factor: Family history of premature heart disease

Definition: Cardiogenic shock is defined as inadequate tissue perfusion due to failure of the heart as a pump.

Normal heart rate: 60 to 100 beats per minute
Normal potassium: 3.5 to 5.0 mmol/L
Normal hemoglobin: 13 to 17 g/dL

Blood transfusion steps. First, confirm the blood group and crossmatch with the laboratory. Then, check the consent and monitor vital signs before starting. Finally, transfuse slowly and observe the patient for the first fifteen minutes.
            """.trimIndent()
        ),
        SampleCase(
            "mixed",
            "Mixed English/Arabic text with abbreviations",
            """
Diabetes Mellitus (DM) — Mixed-Language Lecture Notes

Type 2 diabetes mellitus is defined as a chronic metabolic disorder characterized by hyperglycemia resulting from insulin resistance. يُعرَّف السكري بأنه ارتفاع مزمن في مستوى الغلوكوز في الدم. Metabolic syndrome refers to a cluster of conditions including abdominal obesity, hypertension, and dyslipidemia.

Diabetic nephropathy is caused by chronic hyperglycemia damaging the glomerular microvasculature. Patients often complain of عطش شديد and كثرة التبول (polyuria). MI risk is markedly increased in patients with CHF and uncontrolled HTN.

Metformin is the first-line treatment for type 2 diabetes. Metformin works by reducing hepatic glucose production and improving insulin sensitivity. About 10 percent of patients develop gastrointestinal intolerance.

Metformin is contraindicated in patients with severe renal impairment (eGFR below 30). Monitoring includes annual ECG, CBC, and an HbA1c every three months.
            """.trimIndent()
        ),
        SampleCase(
            "unstructured",
            "Unstructured text with broken lines",
            """
>> LECTURE 7  **  ENDOCRINE ***  (fragments)

Diabetes   mellitus is defined as a group of metabolic
disorders characterized by   chronic hyperglycemia due to
defects in insulin secretion.
hyper-
tension is defined as persistent elevation of arterial  blood
pressure above 140/90 mmHg.   SEE:  https://internalmed
-notes.example/chapter7#endocrine

Type  2  diabetes is caused by insulin resistance combined
with relative insulin   deficiency.

# normal fasting glucose: 70 to 100 mg/dL     (keep this)

RANDOM  NOTES  —  DO NOT DELETE
            """.trimIndent()
        ),
        SampleCase(
            "duplicated",
            "Content with duplicates",
            """
Asthma is defined as a chronic inflammatory disorder of the airways associated with reversible airflow obstruction.

Asthma is defined as a chronic inflammatory disorder of the airways associated with reversible airflow obstruction.

Asthma is defined as a chronic inflammatory disorder of the airways associated with reversible airflow obstruction.

Emphysema is defined as a permanent enlargement of the airspaces distal to the terminal bronchioles with destruction of their walls. Emphysema is defined as a permanent enlargement of the airspaces distal to the terminal bronchioles with wall destruction.

Chronic bronchitis is defined as a productive cough lasting at least three months per year for two consecutive years.

Bronchiectasis is defined as a permanent abnormal dilation of the bronchi due to chronic infection and inflammation.
            """.trimIndent()
        ),
        SampleCase(
            "incomplete",
            "Fragmented and incomplete information",
            """
Pharmacology — Week 12   ???

aspirin tablets
review next week
is metabolized in the liver

3.5

Aspirin is defined as a non-steroidal anti-inflammatory drug that irreversibly inhibits cyclooxygenase enzymes.

Adverse Effects
            """.trimIndent()
        )
    )
}
