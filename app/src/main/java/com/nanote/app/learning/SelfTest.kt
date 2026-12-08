package com.nanote.app.learning

/**
 * In-app engine self-test (the quality test suite of the Learning Engine,
 * runnable by the user from the Study screen — no test framework needed).
 *
 * Runs the bundled sample corpus (structured / table-like / bilingual /
 * unstructured / duplicated / incomplete documents) through the full
 * pipeline and asserts the acceptance criteria:
 *  - information extraction accuracy per fact type,
 *  - question validity (4 distinct options, one supported answer),
 *  - duplicate prevention,
 *  - junk skipping on incomplete sources,
 *  - every item traceable to its source.
 */
class SelfTest {

    fun run(): SelfTestReport {
        val t0 = System.currentTimeMillis()
        val runtime = Runtime.getRuntime()
        val beforeMem = runtime.totalMemory() - runtime.freeMemory()
        val engine = LearningEngine()
        val results = SelfTestCorpus.cases.map { runCase(engine, it) }
        val usedHeap = ((runtime.totalMemory() - runtime.freeMemory()) - beforeMem).coerceAtLeast(0)
        return SelfTestReport(results, System.currentTimeMillis() - t0, usedHeap / (1024 * 1024))
    }

    private fun runCase(engine: LearningEngine, case: SelfTestCorpus.SampleCase): SelfTestCaseResult {
        val t0 = System.currentTimeMillis()
        val checks = ArrayList<SelfTestCheck>()
        val doc = DocumentExtractorSelfTest.pasted(case.text, case.title)
        val analysis = engine.analyze(doc)
        val facts = analysis.facts
        val byType = analysis.factsByType

        fun check(id: String, passed: Boolean, detail: String) =
            checks.add(SelfTestCheck(id, passed, detail))

        when (case.id) {
            "en_lecture" -> {
                val defs = byType[FactType.DEFINITION].orEmpty()
                check("defs", defs.size >= 3, "definitions extracted: ${defs.size} (expected >= 3)")
                check("causes", byType[FactType.CAUSE].orEmpty().size >= 2, "causes: ${byType[FactType.CAUSE].orEmpty().size}")
                check("risk", byType[FactType.RISK_FACTOR].orEmpty().any { it.items.size >= 4 },
                    "risk factor list with >= 4 members")
                check("symptoms", byType[FactType.SYMPTOM].orEmpty().any { it.items.size >= 3 },
                    "symptom list with >= 3 members")
                check("complications", byType[FactType.COMPLICATION].orEmpty().isNotEmpty(), "complications extracted")
                check("classification", byType[FactType.CLASSIFICATION].orEmpty().any { it.items.size >= 4 },
                    "classification with 4 members")
                check("numeric", byType[FactType.NUMERIC].orEmpty().size >= 2, "numeric facts: ${byType[FactType.NUMERIC].orEmpty().size}")
                check("mechanism", byType[FactType.MECHANISM].orEmpty().isNotEmpty(), "mechanism extracted")
                check("comparison", byType[FactType.COMPARISON].orEmpty().isNotEmpty(), "comparison extracted")
                check("contra", byType[FactType.CONTRAINDICATION].orEmpty().isNotEmpty(), "contraindication extracted")
            }
            "ar_lecture" -> {
                val defs = byType[FactType.DEFINITION].orEmpty()
                check("ar_defs", defs.size >= 3, "Arabic definitions: ${defs.size} (expected >= 3)")
                check("ar_cause", byType[FactType.CAUSE].orEmpty().isNotEmpty(), "Arabic cause (ينجم عن)")
                check("ar_list", byType[FactType.SYMPTOM].orEmpty().any { it.items.size >= 3 },
                    "Arabic symptom list with و-splitting: ${byType[FactType.SYMPTOM].orEmpty().map { it.items.size }}")
                check("ar_class", byType[FactType.CLASSIFICATION].orEmpty().any { it.items.size >= 3 }, "Arabic classification")
                check("ar_numeric", byType[FactType.NUMERIC].orEmpty().isNotEmpty(), "Arabic numeric (تتراوح)")
                check("ar_comparison", byType[FactType.COMPARISON].orEmpty().isNotEmpty(), "Arabic comparison (على عكس)")
                check("ar_lang", defs.all { it.conceptLang == "ar" }, "facts tagged as Arabic")
            }
            "en_tables" -> {
                check("table_type", byType[FactType.TYPE].orEmpty().any { it.items.size >= 4 },
                    "table 'Types of shock' with 4 members")
                check("table_numeric", byType[FactType.NUMERIC].orEmpty().size >= 3,
                    "numeric table rows: ${byType[FactType.NUMERIC].orEmpty().size}")
                check("table_steps", byType[FactType.STEP].orEmpty().any { it.items.size >= 3 },
                    "First/Then/Finally step sequence")
            }
            "mixed" -> {
                check("mixed_defs", byType[FactType.DEFINITION].orEmpty().size >= 2, "mixed definitions")
                check("mixed_cause", byType[FactType.CAUSE].orEmpty().isNotEmpty(), "mixed cause")
                check("mixed_mechanism", byType[FactType.MECHANISM].orEmpty().isNotEmpty(), "metformin mechanism")
                check("mixed_numeric", byType[FactType.NUMERIC].orEmpty().isNotEmpty(), "percentage value")
                check("mixed_contra", byType[FactType.CONTRAINDICATION].orEmpty().isNotEmpty(), "contraindication")
                check("mixed_bilingual", facts.any { it.conceptLang == "ar" } && facts.any { it.conceptLang == "en" },
                    "both languages recognized")
            }
            "unstructured" -> {
                check("hyphen_joined", facts.any { TextPipeline.normalizeKey(it.concept).contains("hypertension") },
                    "hyphen-split 'hypertension' survived cleaning")
                check("junk_kept_low", facts.size >= 3, "real facts survived junk: ${facts.size}")
            }
            "duplicated" -> {
                val defs = byType[FactType.DEFINITION].orEmpty()
                check("dup_removed", facts.size <= 6, "unique facts after dedup: ${facts.size} (expected <= 6)")
                check("dup_def_count", defs.size <= 4, "unique definitions: ${defs.size} (expected 4)")
                check("dup_paraphrase", defs.none { d1 -> defs.any { d2 -> d2 !== d1 && TextPipeline.similarity(d1.statement, d2.statement) >= 0.8 } },
                    "near-duplicate paraphrase merged")
            }
            "incomplete" -> {
                check("junk_skipped", facts.size <= 3, "facts from fragments: ${facts.size} (expected <= 3)")
                check("one_real_def", byType[FactType.DEFINITION].orEmpty().size == 1, "exactly one real definition")
            }
        }

        // ---- global generation checks on every case ----
        val opts = GenerationOptions(
            maxQuestions = 30,
            maxFlashcards = 30,
            questionKinds = setOf(
                QuestionKind.MCQ, QuestionKind.EXCEPT, QuestionKind.TRUE_FALSE,
                QuestionKind.FILL_BLANK, QuestionKind.SHORT_ANSWER, QuestionKind.MATCHING, QuestionKind.SCENARIO
            )
        )
        val questions = try {
            engine.generateQuestions(analysis, opts)
        } catch (t: Throwable) {
            check("gen_no_crash", false, "generation crashed: ${t.message}")
            emptyList()
        }
        val cards = try {
            engine.generateFlashcards(analysis, opts)
        } catch (t: Throwable) {
            check("cards_no_crash", false, "cards crashed: ${t.message}")
            emptyList()
        }

        check("mcq_options_valid", questions.filter { it.kind == QuestionKind.MCQ || it.kind == QuestionKind.EXCEPT || it.kind == QuestionKind.FILL_BLANK }
            .all { q ->
                q.options.size == 4 &&
                    q.correctIndex in q.options.indices &&
                    q.options.map { TextPipeline.normalizeKey(it) }.distinct().size == q.options.size
            }, "every MCQ has 4 distinct options and one valid answer")
        check("quality_floor", questions.all { it.quality >= QualityEngine.REVIEW_FLOOR }, "no question below the quality floor")
        check("source_traceable", questions.all { it.fact.source.text.isNotBlank() } && cards.all { it.fact.source.text.isNotBlank() },
            "every question and card carries its source")
        check("no_duplicate_questions",
            questions.groupBy { TextPipeline.normalizeKey(it.stem) }.values.all { it.size == 1 },
            "no identical question stems")
        check("no_duplicate_cards",
            cards.groupBy { TextPipeline.normalizeKey(it.front) }.values.all { it.size == 1 },
            "no duplicate card fronts")

        return SelfTestCaseResult(
            caseId = case.id,
            title = case.title,
            milliseconds = System.currentTimeMillis() - t0,
            factsFound = facts.size,
            questionsGenerated = questions.size,
            cardsGenerated = cards.size,
            checks = checks
        )
    }
}

/** Bridge so [SelfTest] can reuse the extractor contract without Android. */
private object DocumentExtractorSelfTest {
    fun pasted(text: String, name: String): DocumentExtractor.ExtractedDoc =
        DocumentExtractor.ExtractedDoc(
            pages = chunk(text),
            sourceKind = SourceKind.TEXT,
            sourceName = name,
            isScanned = false,
            pageCount = 1
        )

    private fun chunk(text: String): List<Pair<Int, String>> {
        val paragraphs = text.split(Regex("\\n\\s*\\n"))
        val pages = ArrayList<Pair<Int, String>>()
        val buf = StringBuilder()
        var page = 1
        for (p in paragraphs) {
            val para = p.trim()
            if (para.isEmpty()) continue
            if (buf.isNotEmpty()) buf.append("\n\n")
            buf.append(para)
            if (buf.length > 3200) {
                pages.add(page to buf.toString())
                page++
                buf.setLength(0)
            }
        }
        if (buf.isNotBlank()) pages.add(page to buf.toString())
        return if (pages.isEmpty()) listOf(1 to "") else pages
    }
}
