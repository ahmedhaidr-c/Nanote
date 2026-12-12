package com.nanote.app.learning

import java.util.Locale

/**
 * Question Generation engine — builds MCQs (definition / cause / clinical
 * features / complications / investigation / treatment / classification /
 * comparison / numeric / mechanism) plus the advanced kinds: EXCEPT,
 * True/False, Fill-in-the-blank, Short answer, Matching and source-grounded
 * Clinical scenarios.
 *
 * Every question carries its fact, difficulty, quality score and source
 * reference; when three trustworthy distractors cannot be built the fact is
 * skipped — the engine never invents a wrong question.
 */
class QuestionGenerator(private val dictionary: MedicalDictionary) {

    private val distractors = DistractorGenerator(dictionary)

    /** [links] maps a classification member to its definition (for matching). */
    fun generate(
        facts: List<Fact>,
        options: GenerationOptions,
        concepts: List<ConceptScore>,
        links: Map<String, String>
    ): List<GeneratedQuestion> {
        val usable = filterFacts(facts, options, concepts)
        if (usable.isEmpty()) return emptyList()
        val accepted = ArrayList<GeneratedQuestion>()

        // ---- Phase 1: multi-fact questions (scenario / matching / except) ----
        val specialsBudget = (options.maxQuestions / 3).coerceAtLeast(0)
        var specialsCount = 0
        if (QuestionKind.MATCHING in options.questionKinds) {
            for (q in buildMatching(usable, links, options)) {
                if (specialsCount >= specialsBudget) break
                if (options.difficulties.contains(q.difficulty) && !QualityEngine.isDuplicateStem(q.stem, q.fact, accepted)) {
                    accepted.add(q); specialsCount++
                }
            }
        }
        if (QuestionKind.SCENARIO in options.questionKinds) {
            for (q in buildScenarios(usable, options)) {
                if (specialsCount >= specialsBudget) break
                if (options.difficulties.contains(q.difficulty) && !QualityEngine.isDuplicateStem(q.stem, q.fact, accepted)) {
                    accepted.add(q); specialsCount++
                }
            }
        }
        if (QuestionKind.EXCEPT in options.questionKinds) {
            for (q in buildExcept(usable, options)) {
                if (specialsCount >= specialsBudget) break
                if (options.difficulties.contains(q.difficulty) && !QualityEngine.isDuplicateStem(q.stem, q.fact, accepted)) {
                    accepted.add(q); specialsCount++
                }
            }
        }
        val usedFacts = accepted.map { it.fact.hash }.toHashSet()

        // ---- Phase 2: per-fact questions, concept-interleaved ----
        val byConcept = LinkedHashMap<String, MutableList<Fact>>()
        for (f in usable) {
            if (f.hash in usedFacts) continue
            byConcept.getOrPut(f.concept.lowercase()) { ArrayList() }.add(f)
        }
        val kindOrder = options.questionKinds.sortedBy { kindPriority(it) }
        val kindCount = HashMap<QuestionKind, Int>()
        val perKindBudget = kindOrder.associateWith { k ->
            when {
                k == QuestionKind.MCQ && options.questionKinds.size > 1 -> (options.maxQuestions * 2) / 3
                else -> options.maxQuestions
            }
        }

        var produced = accepted.size
        var round = 0
        while (produced < options.maxQuestions && round < 12) {
            var anyLeft = false
            for ((_, groupFacts) in byConcept) {
                if (produced >= options.maxQuestions) break
                if (groupFacts.isEmpty()) continue
                val fact = groupFacts.removeAt(0)
                anyLeft = true
                for (kind in kindOrder) {
                    if ((kindCount[kind] ?: 0) >= (perKindBudget[kind] ?: 0)) continue
                    val q = tryBuild(kind, fact, usable, links, options) ?: continue
                    if (q.difficulty !in options.difficulties) continue
                    if (q.quality < QualityEngine.REVIEW_FLOOR) continue
                    if (QualityEngine.isDuplicateStem(q.stem, q.fact, accepted)) continue
                    if (q.needsReview && !options.includeNeedsReview && q.quality < QualityEngine.AUTO_ACCEPT) {
                        // low-quality items are excluded from automatic results
                        continue
                    }
                    accepted.add(q)
                    kindCount[kind] = (kindCount[kind] ?: 0) + 1
                    produced++
                    break
                }
            }
            if (!anyLeft) break
            round++
        }
        return accepted
    }

    // ------------------------------------------------------------------
    // Fact filtering & ordering
    // ------------------------------------------------------------------

    private fun filterFacts(
        facts: List<Fact>,
        options: GenerationOptions,
        concepts: List<ConceptScore>
    ): List<Fact> {
        var out = facts.asSequence()
        if (options.selectedPages.isNotEmpty()) {
            out = out.filter { it.source.page in options.selectedPages }
        }
        when (options.language) {
            LanguageMode.EN -> out = out.filter { it.conceptLang == "en" }
            LanguageMode.AR -> out = out.filter { it.conceptLang == "ar" }
            else -> {}
        }
        val score = concepts.associate { it.concept to it.score }
        val seen = options.avoidDuplicatesOf
        val list = out.toList()
        return when (options.focus) {
            FocusMode.IMPORTANT ->
                list.sortedByDescending { score[TextPipeline.normalizeKey(it.concept)] ?: 0f }
            FocusMode.UNREVIEWED ->
                list.sortedByDescending { if (it.hash in seen) -1000f else (score[TextPipeline.normalizeKey(it.concept)] ?: 0f) }
            else -> list
        }
    }

    private fun kindPriority(k: QuestionKind): Int = when (k) {
        QuestionKind.MCQ -> 0
        QuestionKind.TRUE_FALSE -> 1
        QuestionKind.FILL_BLANK -> 2
        QuestionKind.SHORT_ANSWER -> 3
        else -> 4
    }

    // ------------------------------------------------------------------
    // Per-fact builders
    // ------------------------------------------------------------------

    private fun tryBuild(
        kind: QuestionKind,
        fact: Fact,
        all: List<Fact>,
        links: Map<String, String>,
        options: GenerationOptions
    ): GeneratedQuestion? = when (kind) {
        QuestionKind.MCQ -> buildMcq(fact, all)
        QuestionKind.TRUE_FALSE -> buildTrueFalse(fact, all)
        QuestionKind.FILL_BLANK -> buildFillBlank(fact, all)
        QuestionKind.SHORT_ANSWER -> buildShortAnswer(fact)
        else -> null
    }

    /** The answer text of a fact: first item for list facts, else the statement. */
    private fun answerOf(fact: Fact): String =
        fact.items.firstOrNull()?.takeIf { fact.items.size == 1 } ?: fact.items.firstOrNull() ?: fact.statement

    private fun ar(fact: Fact) = fact.conceptLang == "ar"

    private fun buildMcq(fact: Fact, all: List<Fact>): GeneratedQuestion? {
        val arabic = ar(fact)
        val stem = mcqStem(fact, arabic) ?: return null
        val answer = answerOf(fact)
        val d = distractors.build(answer, fact, all, stem)
        if (d.options.size < 3) return null
        val shuffled = (d.options + answer).shuffled()
        val idx = shuffled.indexOf(answer)
        val quality = QualityEngine.scoreQuestion(stem, shuffled, idx, fact.source.text, fact, d.affinity)
        return GeneratedQuestion(
            kind = QuestionKind.MCQ,
            stem = stem,
            options = shuffled,
            correctIndex = idx,
            explanation = fact.source.text,
            fact = fact,
            difficulty = QualityEngine.difficultyFor(fact, QuestionKind.MCQ),
            quality = quality,
            needsReview = QualityEngine.needsReview(quality)
        )
    }

    private fun mcqStem(fact: Fact, arabic: Boolean): String? {
        val c = fact.concept.ifBlank { return null }
        return if (arabic) when (fact.type) {
            FactType.DEFINITION -> "ما هو $c حسب المصدر؟"
            FactType.CAUSE -> "ما سبب $c حسب المصدر؟"
            FactType.RISK_FACTOR -> "أي مما يلي يُعد من عوامل الخطر لـ $c؟"
            FactType.SYMPTOM -> "أي مما يلي من أعراض $c؟"
            FactType.SIGN -> "أي مما يلي من علامات $c؟"
            FactType.COMPLICATION -> "أي مما يلي من مضاعفات $c؟"
            FactType.DIAGNOSIS -> "كيف يُشخَّص $c حسب المصدر؟"
            FactType.INVESTIGATION -> "ما الفحص الأنسب لـ $c حسب المصدر؟"
            FactType.TREATMENT -> "ما العلاج المذكور لـ $c في المصدر؟"
            FactType.MECHANISM -> "أي العبارات تصف آلية $c بشكل صحيح؟"
            FactType.CLASSIFICATION -> "أي مما يلي يدخل ضمن تصنيف $c؟"
            FactType.TYPE -> "أي مما يلي من أنواع $c؟"
            FactType.STAGE -> "أي مما يلي من مراحل $c؟"
            FactType.CHARACTERISTIC -> "أي مما يلي من خصائص $c؟"
            FactType.CONTRAINDICATION -> "أي مما يلي من موانع استعمال $c؟"
            FactType.NUMERIC -> "ما القيمة المذكورة لـ $c في المصدر؟"
            FactType.STEP -> "أي الخطوات الآتية تخص $c حسب المصدر؟"
            FactType.EXCEPTION -> "ما الاستثناء المذكور في $c؟"
            else -> null
        } else when (fact.type) {
            FactType.DEFINITION -> "What is $c according to the source?"
            FactType.CAUSE -> "According to the source, what causes $c?"
            FactType.RISK_FACTOR -> "Which of the following is a risk factor for $c?"
            FactType.SYMPTOM -> "Which of the following is a symptom of $c?"
            FactType.SIGN -> "Which of the following is a sign of $c?"
            FactType.COMPLICATION -> "Which of the following is a complication of $c?"
            FactType.DIAGNOSIS -> "How is $c diagnosed according to the source?"
            FactType.INVESTIGATION -> "Which investigation is most useful for $c?"
            FactType.TREATMENT -> "Which treatment is mentioned for $c in the source?"
            FactType.MECHANISM -> "Which statement best describes the mechanism of $c?"
            FactType.CLASSIFICATION -> "Which of the following belongs to the classification of $c?"
            FactType.TYPE -> "Which of the following is a type of $c?"
            FactType.STAGE -> "Which of the following is a stage of $c?"
            FactType.CHARACTERISTIC -> "Which of the following is a characteristic of $c?"
            FactType.CONTRAINDICATION -> "Which of the following is a contraindication for $c?"
            FactType.NUMERIC -> "According to the source, what is the value of $c?"
            FactType.STEP -> "Which of the following steps belongs to $c according to the source?"
            FactType.EXCEPTION -> "What exception is stated for $c in the source?"
            else -> null
        }
    }

    // ------------------------------------------------------------------
    // True / False
    // ------------------------------------------------------------------

    private fun buildTrueFalse(fact: Fact, all: List<Fact>): GeneratedQuestion? {
        val answer = answerOf(fact)
        if (answer.length > 120) return null
        val arabic = ar(fact)
        val c = fact.concept.ifBlank { return null }
        val (relEn, relAr) = when (fact.type) {
            FactType.DEFINITION -> "The definition of %s is: %s" to "تعريف %s هو: %s"
            FactType.CAUSE -> "%s is caused by %s" to "ينجم %s عن %s"
            FactType.TREATMENT -> "%s is treated with %s" to "يُعالج %s بـ %s"
            FactType.MECHANISM -> "%s works by %s" to "تعمل %s عن طريق %s"
            FactType.NUMERIC -> "The stated value of %s is %s" to "القيمة المذكورة لـ %s هي %s"
            FactType.RISK_FACTOR -> "A risk factor for %s is %s" to "من عوامل الخطر لـ %s: %s"
            else -> return null
        }
        // ~40% of the items are the false variant; the false statement swaps
        // the answer for a never-co-mentioned term, so it is definitely wrong
        // according to the source.
        val d = distractors.build(answer, fact, all, "")
        val useFalse = d.options.isNotEmpty() && (Math.abs(fact.statement.hashCode()) % 5 >= 3)
        val statement = if (useFalse) {
            if (arabic) relAr.format(c, d.options[0]) else relEn.format(c, d.options[0])
        } else {
            if (arabic) relAr.format(c, answer) else relEn.format(c, answer)
        }
        return assembleTrueFalse(fact, statement, !useFalse, if (useFalse) d.affinity else 1.0, arabic)
    }

    private fun assembleTrueFalse(
        fact: Fact,
        statement: String,
        truth: Boolean,
        affinity: Double,
        arabic: Boolean
    ): GeneratedQuestion? {
        if (statement.length > 200) return null
        val opts = if (arabic) listOf("صحيح", "خطأ") else listOf("True", "False")
        val idx = if (truth) 0 else 1
        val quality = QualityEngine.scoreQuestion(statement, opts, idx, fact.source.text, fact, affinity)
        return GeneratedQuestion(
            kind = QuestionKind.TRUE_FALSE,
            stem = statement,
            options = opts,
            correctIndex = idx,
            explanation = fact.source.text,
            fact = fact,
            difficulty = QualityEngine.difficultyFor(fact, QuestionKind.TRUE_FALSE),
            quality = quality,
            needsReview = QualityEngine.needsReview(quality)
        )
    }

    // ------------------------------------------------------------------
    // Fill in the blank
    // ------------------------------------------------------------------

    private fun buildFillBlank(fact: Fact, all: List<Fact>): GeneratedQuestion? {
        val arabic = ar(fact)
        if (fact.type == FactType.NUMERIC) {
            val src = fact.source.text
            // v2.3.8: blank the fact's own value when it appears verbatim in the
            // sentence — NUM_UNIT used to blank the first (possibly unrelated)
            // number in the sentence, so the "answer" wasn't even clozed out.
            val ansIdx = src.indexOf(fact.statement)
            val blanked =
                if (ansIdx >= 0) src.replaceRange(ansIdx, ansIdx + fact.statement.length, "______").toString()
                else {
                    val numMatch = SentenceAnalyzer.NumericPatterns.NUM_UNIT.find(src) ?: return null
                    src.replaceRange(numMatch.range, "______").toString()
                }
            if (blanked.length > 220) return null
            val d = distractors.build(fact.statement, fact, all, blanked)
            if (d.options.size < 3) return null
            val opts = (d.options + fact.statement).shuffled()
            val idx = opts.indexOf(fact.statement)
            val quality = QualityEngine.scoreQuestion(blanked, opts, idx, fact.source.text, fact, d.affinity)
            return GeneratedQuestion(QuestionKind.FILL_BLANK, blanked, opts, idx, fact.source.text, fact,
                QualityEngine.difficultyFor(fact, QuestionKind.FILL_BLANK), quality, QualityEngine.needsReview(quality))
        }
        // Definition fill-blank: blank the concept term.
        if (fact.type == FactType.DEFINITION && fact.statement.split(' ').size <= 12) {
            val c = fact.concept.ifBlank { return null }
            val entry = dictionary.find(c) ?: return null
            val stem = if (arabic) "______ يُعرَّف بأنه ${fact.statement}؟"
            else "______ is defined as: ${fact.statement}?"
            val d = distractors.build(c, fact, all, fact.statement)
            if (d.options.size < 3) return null
            val opts = (d.options + c).shuffled()
            val idx = opts.indexOf(c)
            val quality = QualityEngine.scoreQuestion(stem, opts, idx, fact.source.text, fact, d.affinity)
            return GeneratedQuestion(QuestionKind.FILL_BLANK, stem, opts, idx, fact.source.text, fact,
                QualityEngine.difficultyFor(fact, QuestionKind.FILL_BLANK), quality, QualityEngine.needsReview(quality))
        }
        return null
    }

    // ------------------------------------------------------------------
    // Short answer (self-graded)
    // ------------------------------------------------------------------

    private fun buildShortAnswer(fact: Fact): GeneratedQuestion? {
        val c = fact.concept.ifBlank { return null }
        val arabic = ar(fact)
        val stem = if (arabic) when (fact.type) {
            FactType.DEFINITION -> "ما هو $c؟"
            FactType.MECHANISM -> "ما آلية $c؟"
            FactType.TREATMENT -> "ما علاج $c؟"
            FactType.NUMERIC -> "ما القيمة المذكورة لـ $c؟"
            else -> "اذكر المعلومة المذكورة حول $c في المصدر."
        } else when (fact.type) {
            FactType.DEFINITION -> "What is $c?"
            FactType.MECHANISM -> "What is the mechanism of $c?"
            FactType.TREATMENT -> "What is the treatment of $c?"
            FactType.NUMERIC -> "What is the stated value of $c?"
            else -> "State the information the source gives about $c."
        }
        val quality = QualityEngine.scoreCard(stem, fact.statement, fact)
        return GeneratedQuestion(
            kind = QuestionKind.SHORT_ANSWER,
            stem = stem,
            options = emptyList(),
            correctIndex = -1,
            explanation = fact.source.text,
            fact = fact,
            difficulty = QualityEngine.difficultyFor(fact, QuestionKind.SHORT_ANSWER),
            quality = quality,
            needsReview = QualityEngine.needsReview(quality)
        )
    }

    // ------------------------------------------------------------------
    // Matching (classification members ↔ their definitions)
    // ------------------------------------------------------------------

    private fun buildMatching(
        facts: List<Fact>,
        links: Map<String, String>,
        options: GenerationOptions
    ): List<GeneratedQuestion> {
        val out = ArrayList<GeneratedQuestion>()
        for (fact in facts) {
            if (fact.type !in listOf(FactType.CLASSIFICATION, FactType.TYPE, FactType.STAGE)) continue
            if (fact.items.size < 4) continue
            val pairs = ArrayList<Pair<String, String>>()
            for (member in fact.items) {
                val def = links[TextPipeline.normalizeKey(member)]
                if (def != null) pairs.add(member to def)
                if (pairs.size == 4) break
            }
            if (pairs.size < 3) continue
            val arabic = ar(fact)
            val stem = if (arabic) "طابق كل عنصر مع وصفه الصحيح: (${fact.concept})"
            else "Match each item with its correct description: (${fact.concept})"
            val quality = (55 + 8 * pairs.size).coerceAtMost(95)
            out.add(
                GeneratedQuestion(
                    kind = QuestionKind.MATCHING,
                    stem = stem,
                    options = pairs.map { it.second },
                    correctIndex = -1,
                    explanation = fact.source.text,
                    fact = fact,
                    difficulty = Difficulty.HARD,
                    quality = quality,
                    needsReview = quality < QualityEngine.AUTO_ACCEPT,
                    pairs = pairs
                )
            )
            if (out.size >= (options.maxQuestions / 3).coerceAtLeast(1)) break
        }
        return out
    }

    // ------------------------------------------------------------------
    // Clinical scenario — assembled ONLY from source facts
    // ------------------------------------------------------------------

    private fun buildScenarios(facts: List<Fact>, options: GenerationOptions): List<GeneratedQuestion> {
        val out = ArrayList<GeneratedQuestion>()
        val diseaseFacts = HashMap<String, Fact>()
        for (f in facts) {
            if (f.type in listOf(FactType.SYMPTOM, FactType.CHARACTERISTIC) && f.items.size >= 2) {
                val cat = dictionary.categoryOf(f.concept)
                if (cat == null || cat == MedicalDictionaryData.CATEGORY_DISEASE) {
                    diseaseFacts[f.concept.lowercase()] = f
                }
            }
        }
        val otherDiseases = facts.map { it.concept }.distinct()
            .filter { it.lowercase() !in diseaseFacts.keys && it.length in 3..50 }
        for ((_, fact) in diseaseFacts) {
            val s1 = fact.items[0]
            val s2 = fact.items.getOrElse(1) { fact.statement }
            val arabic = ar(fact)
            val stem = if (arabic)
                "مريض يشكو من $s1 و$s2. حسب المصدر، ما هو التشخيص الأرجح؟"
            else
                "A patient presents with $s1 and $s2. According to the source, which condition is most likely?"
            // distractors: other concepts never co-mentioned with this one
            val mentionSet = facts.filter { TextPipeline.normalizeKey(it.concept) == TextPipeline.normalizeKey(fact.concept) }
                .flatMap { listOf(it.statement) + it.items + listOf(it.source.text) }
                .map { TextPipeline.normalizeKey(it) }
            val pool = otherDiseases.filter { d ->
                val dn = TextPipeline.normalizeKey(d)
                dn.isNotEmpty() && dn != TextPipeline.normalizeKey(fact.concept) &&
                    !mentionSet.any { it.contains(dn) } && !stem.contains(d, ignoreCase = true)
            }
            if (pool.size < 3) continue
            val opts = (pool.take(3) + fact.concept).shuffled()
            val idx = opts.indexOf(fact.concept)
            val quality = QualityEngine.scoreQuestion(stem, opts, idx, fact.source.text, fact, 0.8)
            out.add(
                GeneratedQuestion(
                    kind = QuestionKind.SCENARIO,
                    stem = stem, options = opts, correctIndex = idx,
                    explanation = fact.source.text, fact = fact,
                    difficulty = QualityEngine.difficultyFor(fact, QuestionKind.SCENARIO),
                    quality = quality, needsReview = QualityEngine.needsReview(quality)
                )
            )
            if (out.size >= (options.maxQuestions / 3).coerceAtLeast(1)) break
        }
        return out
    }

    // ------------------------------------------------------------------
    // EXCEPT questions (negative items)
    // ------------------------------------------------------------------

    private fun buildExcept(facts: List<Fact>, options: GenerationOptions): List<GeneratedQuestion> {
        val out = ArrayList<GeneratedQuestion>()
        val label = { f: Fact, arabic: Boolean ->
            if (arabic) when (f.type) {
                FactType.RISK_FACTOR -> "عوامل الخطر"
                FactType.SYMPTOM -> "الأعراض"
                FactType.SIGN -> "العلامات"
                FactType.COMPLICATION -> "المضاعفات"
                FactType.INVESTIGATION -> "الفحوصات"
                FactType.TREATMENT -> "العلاج"
                FactType.CLASSIFICATION -> "التصنيف"
                FactType.TYPE -> "الأنواع"
                FactType.STAGE -> "المراحل"
                else -> null
            } else when (f.type) {
                FactType.RISK_FACTOR -> "risk factors"
                FactType.SYMPTOM -> "symptoms"
                FactType.SIGN -> "signs"
                FactType.COMPLICATION -> "complications"
                FactType.INVESTIGATION -> "investigations"
                FactType.TREATMENT -> "treatment options"
                FactType.CLASSIFICATION -> "classifications"
                FactType.TYPE -> "types"
                FactType.STAGE -> "stages"
                else -> null
            }
        }
        for (fact in facts) {
            val l = label(fact, ar(fact)) ?: continue
            if (fact.items.size < 3) continue
            val answer = fact.items[0]
            val d = distractors.build(answer, fact, facts, "")
            if (d.options.size < 3) continue
            val outsider = d.options.first()
            val arabic = ar(fact)
            val stem = if (arabic) "كل مما يلي من $l الخاصة بـ ${fact.concept} ما عدا:"
            else "All of the following are $l of ${fact.concept} EXCEPT:"
            val memberOptions = fact.items.take(3)
            val opts = (memberOptions + outsider).shuffled()
            val idx = opts.indexOf(outsider)
            val quality = QualityEngine.scoreQuestion(stem, opts, idx, fact.source.text, fact, d.affinity)
            out.add(
                GeneratedQuestion(
                    kind = QuestionKind.EXCEPT,
                    stem = stem, options = opts, correctIndex = idx,
                    explanation = fact.source.text, fact = fact,
                    difficulty = Difficulty.HARD,
                    quality = quality, needsReview = QualityEngine.needsReview(quality)
                )
            )
            if (out.size >= (options.maxQuestions / 3).coerceAtLeast(1)) break
        }
        return out
    }
}
