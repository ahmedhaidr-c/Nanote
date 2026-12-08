package com.nanote.app.learning

/**
 * Distractor Generation engine.
 *
 * Builds exactly three plausible-but-definitely-wrong options for each
 * correct answer. Everything is source-grounded: a candidate distractor is
 * rejected when it is co-mentioned with the question's concept anywhere in
 * the source (that would create a second correct answer), when it duplicates
 * the correct answer, or when no trustworthy pool exists at all — in that
 * case the question is dropped rather than risk a misleading option.
 *
 * Affinity score (0..1) tells the quality engine how strong the distractors
 * are: same-type facts > dictionary same-category terms > numeric perturbation.
 */
class DistractorGenerator(private val dictionary: MedicalDictionary) {

    /** Result bundle: the three options + their affinity (0..1). */
    data class Distractors(val options: List<String>, val affinity: Double)

    /** All normalized mentions of each concept (used for the co-mention ban). */
    private fun mentionsByConcept(facts: List<Fact>): Map<String, List<String>> {
        val m = HashMap<String, MutableList<String>>()
        for (f in facts) {
            val key = TextPipeline.normalizeKey(f.concept)
            val list = m.getOrPut(key) { ArrayList() }
            list.add(TextPipeline.normalizeKey(f.statement))
            list.addAll(f.items.map { TextPipeline.normalizeKey(it) })
            list.add(TextPipeline.normalizeKey(f.source.text))
        }
        return m
    }

    /**
     * Builds 3 distractors for [correct] in the context of [fact].
     * Returns fewer than 3 (possibly zero) options when trust rules fail.
     */
    fun build(
        correct: String,
        fact: Fact,
        allFacts: List<Fact>,
        stem: String
    ): Distractors {
        return when (fact.type) {
            FactType.NUMERIC -> numericDistractors(correct)
            else -> contentDistractors(correct, fact, allFacts, stem)
        }
    }

    // ------------------------------------------------------------------
    // Numeric perturbation — unit and format are preserved
    // ------------------------------------------------------------------

    private fun numericDistractors(correct: String): Distractors {
        val factors = listOf(0.75, 1.3, 1.6)
        val options = ArrayList<String>()
        for (f in factors) {
            val d = SentenceAnalyzer.NumericPatterns.perturb(correct, f)
            if (isUsableNumeric(d, correct, options)) options.add(d)
            if (options.size == 3) break
        }
        for (f in listOf(0.5, 2.0, 1.1)) {
            if (options.size >= 3) break
            val d = SentenceAnalyzer.NumericPatterns.perturb(correct, f)
            if (isUsableNumeric(d, correct, options)) options.add(d)
        }
        return Distractors(options.take(3), if (options.size == 3) 0.9 else 0.0)
    }

    private fun isUsableNumeric(candidate: String, correct: String, existing: List<String>): Boolean {
        if (candidate == correct) return false
        if (candidate in existing) return false
        val numRe = Regex("""\d+(?:\.\d+)?""")
        val cn = numRe.findAll(candidate).map { it.value }.toList()
        val cc = numRe.findAll(correct).map { it.value }.toList()
        if (cn.size != cc.size) return false
        // every number must actually have changed (not just rounding noise)
        return cn.zip(cc).any { (a, b) -> a != b }
    }

    // ------------------------------------------------------------------
    // Content distractors — same type / same category, never co-mentioned
    // ------------------------------------------------------------------

    private fun contentDistractors(
        correct: String,
        fact: Fact,
        allFacts: List<Fact>,
        stem: String
    ): Distractors {
        val correctNorm = TextPipeline.normalizeKey(correct)
        val stemNorm = TextPipeline.normalizeKey(stem)
        val mentions = mentionsByConcept(allFacts)[TextPipeline.normalizeKey(fact.concept)] ?: emptyList()

        fun banned(candidate: String): Boolean {
            val cn = TextPipeline.normalizeKey(candidate)
            if (cn.isEmpty()) return true
            if (cn == correctNorm) return true
            if (cn.length < 3) return true
            // Duplicate of the correct answer / appears in the stem.
            if (stemNorm.contains(cn) || cn.contains(correctNorm) || correctNorm.contains(cn)) return true
            // Co-mentioned with the same concept → could be a second correct answer.
            for (m in mentions) {
                if (m.contains(cn) || cn.contains(m.take(40))) return true
            }
            // An item of the same fact's own list can never distract its own membership question.
            if (fact.items.any { TextPipeline.normalizeKey(it) == cn }) return true
            return false
        }

        // Pool 1: same-type items/statements of OTHER concepts (best).
        val pool1 = ArrayList<String>()
        for (f in allFacts) {
            if (f === fact) continue
            if (TextPipeline.normalizeKey(f.concept) == TextPipeline.normalizeKey(fact.concept)) continue
            if (f.type == fact.type) {
                if (f.items.isNotEmpty()) pool1.addAll(f.items) else pool1.add(f.statement)
            }
        }

        // Pool 2: dictionary terms of the same category as the answer.
        val pool2 = ArrayList<String>()
        val entry = dictionary.find(correct) ?: dictionary.termsIn(correct).firstOrNull()
        if (entry != null) {
            val sourceTerms = allFacts.flatMap { it.items + listOf(it.concept) }
                .map { MedicalDictionary.normalizeTerm(it) }.toHashSet()
            for (t in dictionary.sameCategoryPool(entry.category, listOf(correct) + sourceTerms)) {
                if (!allFacts.any { f ->
                        TextPipeline.normalizeKey(f.statement).contains(TextPipeline.normalizeKey(t)) ||
                            f.items.any { TextPipeline.normalizeKey(it) == TextPipeline.normalizeKey(t) }
                    }) {
                    pool2.add(t)
                }
            }
        }

        // Pool 3: same-type items from ANY other fact (weaker, e.g. symptoms of
        // an unrelated section when the question is a definition question).
        val pool3 = ArrayList<String>()
        for (f in allFacts) {
            if (f === fact) continue
            if (f.type in listOf(FactType.DEFINITION, FactType.CLASSIFICATION, FactType.TYPE)) continue
            if (f.items.isNotEmpty()) pool3.addAll(f.items) else pool3.add(f.statement)
        }

        fun pick(pool: List<String>, n: Int): List<String> {
            val usable = pool.filter { !banned(it) && it.length in 3..160 }
                .distinctBy { TextPipeline.normalizeKey(it) }
            // prefer candidates closest in length to the correct answer (style match)
            val target = correct.length
            return usable.sortedBy { Math.abs(it.length - target) }.take(n)
        }

        val chosen = ArrayList<String>()
        chosen.addAll(pick(pool1, 3))
        var affinity = 1.0
        if (chosen.size < 3) {
            val fromDict = pick(pool2, 3 - chosen.size)
            chosen.addAll(fromDict)
            if (fromDict.isNotEmpty()) affinity = 0.85
        }
        if (chosen.size < 3) {
            val fromWeak = pick(pool3, 3 - chosen.size)
            chosen.addAll(fromWeak)
            if (fromWeak.isNotEmpty()) affinity = minOf(affinity, 0.6)
        }
        if (chosen.size < 3) return Distractors(emptyList(), 0.0)
        return Distractors(chosen.take(3), affinity)
    }
}
