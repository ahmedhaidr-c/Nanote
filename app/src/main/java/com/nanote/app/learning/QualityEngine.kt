package com.nanote.app.learning

/**
 * Question Quality Evaluation + Duplicate Detection + Difficulty
 * Classification. Scores every generated item BEFORE it can enter a deck;
 * weak items are either excluded or flagged "needs review" — they are never
 * presented as confirmed material.
 */
object QualityEngine {

    const val AUTO_ACCEPT = 60      // quality at or above this = auto-accepted
    const val REVIEW_FLOOR = 40    // below this = silently excluded

    // ------------------------------------------------------------------
    // Difficulty (mental operations, not length)
    // ------------------------------------------------------------------

    fun difficultyFor(fact: Fact, kind: QuestionKind): Difficulty = when (kind) {
        QuestionKind.SCENARIO, QuestionKind.MATCHING, QuestionKind.EXCEPT -> Difficulty.HARD
        QuestionKind.SHORT_ANSWER ->
            if (fact.type in listOf(FactType.DEFINITION, FactType.NUMERIC, FactType.TYPE)) Difficulty.EASY else Difficulty.MEDIUM
        QuestionKind.FILL_BLANK ->
            if (fact.type == FactType.NUMERIC) Difficulty.EASY else Difficulty.MEDIUM
        QuestionKind.TRUE_FALSE -> Difficulty.MEDIUM
        else -> when (fact.type) {
            FactType.MECHANISM, FactType.COMPARISON, FactType.DIAGNOSIS -> Difficulty.HARD
            FactType.DEFINITION, FactType.NUMERIC, FactType.TYPE, FactType.STAGE -> Difficulty.EASY
            else -> Difficulty.MEDIUM
        }
    }

    // ------------------------------------------------------------------
    // Quality scoring
    // ------------------------------------------------------------------

    /**
     * Scores a question 0..100. [distractorAffinity] comes from the
     * distractor generator (how trustworthy the wrong options are).
     */
    fun scoreQuestion(
        stem: String,
        options: List<String>,
        correctIndex: Int,
        explanation: String,
        fact: Fact,
        distractorAffinity: Double
    ): Int {
        var q = 30
        // 1) exactly one verifiable answer
        val expected = if (options.size == 2) 2 else 4
        val distinct = options.map { TextPipeline.normalizeKey(it) }.distinct().size == options.size
        if (options.size == expected && distinct && correctIndex in options.indices) q += 25
        // 2) explanation anchored in the source
        if (explanation.isNotBlank()) q += 15
        // 3) distractor strength
        q += (15 * distractorAffinity).toInt()
        // 4) clarity of the stem
        if (stem.length in 10..200 && !stem.contains(Regex("\\s{2,}"))) q += 8
        if (stem.contains("؟") || stem.contains("?")) q += 2
        // 5) fact confidence
        q += when {
            fact.confidence >= 0.9f -> 5
            fact.confidence >= 0.75f -> 3
            else -> 1
        }
        // penalties
        if (options.any { it.length < 3 || it.length > 200 }) q -= 20
        val minLen = options.minOfOrNull { it.length } ?: 1
        val maxLen = options.maxOfOrNull { it.length } ?: 1
        if (options.size > 1 && maxLen > minLen * 5) q -= 12
        return q.coerceIn(0, 100)
    }

    /** Scores a flashcard 0..100. */
    fun scoreCard(front: String, back: String, fact: Fact): Int {
        var q = 35
        if (front.isNotBlank() && front.length in 5..160) q += 15
        if (back.isNotBlank() && back.length in 3..400) q += 20
        if (back.length <= 220) q += 8                       // quick-review sized
        q += (12 * fact.confidence).toInt()
        if (fact.source.text.isNotBlank()) q += 5
        if (front.contains("؟") || front.contains("?")) q += 2
        return q.coerceIn(0, 100)
    }

    // ------------------------------------------------------------------
    // Duplicate detection (against already accepted items)
    // ------------------------------------------------------------------

    /** True when [stem] is (near-)identical to an accepted stem or repeats its fact. */
    fun isDuplicateStem(stem: String, fact: Fact, accepted: List<GeneratedQuestion>): Boolean {
        for (a in accepted) {
            if (a.fact.hash == fact.hash && a.kind != QuestionKind.SHORT_ANSWER) return true
            if (TextPipeline.similarity(a.stem, stem) >= 0.8) return true
            if (TextPipeline.levenshteinRatio(a.stem, stem) >= 0.9) return true
        }
        return false
    }

    /** Same for flashcards (compares fronts). */
    fun isDuplicateCard(front: String, fact: Fact, accepted: List<GeneratedCard>): Boolean {
        for (a in accepted) {
            if (a.fact.hash == fact.hash) return true
            if (TextPipeline.similarity(a.front, front) >= 0.8) return true
        }
        return false
    }

    /** Questions about the same topic with different facts are NOT duplicates. */
    fun needsReview(quality: Int): Boolean = quality < AUTO_ACCEPT
}
