package com.nanote.app.learning

/**
 * Core data models of the NaNote Learning Engine — an offline, rule-based
 * MCQ & flashcard generation system. Every phase of the pipeline is
 * representable with these types; no phase talks to Android or the network.
 */

/** The 19 categories of information the analyzer can extract. */
enum class FactType {
    DEFINITION, CAUSE, RISK_FACTOR, SYMPTOM, SIGN, COMPLICATION, DIAGNOSIS,
    INVESTIGATION, TREATMENT, MECHANISM, CLASSIFICATION, TYPE, COMPARISON,
    CHARACTERISTIC, NUMERIC, STAGE, STEP, EXCEPTION, CONTRAINDICATION
}

/** Mental-operation based difficulty (NOT based on question length). */
enum class Difficulty { EASY, MEDIUM, HARD }

/** Kinds of generated study material. */
enum class QuestionKind { MCQ, EXCEPT, TRUE_FALSE, FILL_BLANK, SHORT_ANSWER, MATCHING, SCENARIO }

/** Source document kinds the engine can read. */
object SourceKind {
    const val NOTE = "NOTE"
    const val PDF = "PDF"
    const val DOCX = "DOCX"
    const val PPTX = "PPTX"
    const val TXT = "TXT"
    const val TEXT = "TEXT"
    const val SELECTION = "SELECTION"
}

/** Where a fact / question came from (traceability is mandatory). */
data class SourceRef(
    val fileName: String,
    val page: Int,            // 1-based page number, -1 = unknown (pasted text)
    val text: String,         // the original sentence / row
    val heading: String       // nearest heading above the sentence
)

/**
 * One piece of information extracted from the source text, e.g.
 * "hypertension is defined as persistent elevation of arterial blood pressure".
 */
data class Fact(
    val type: FactType,
    val concept: String,              // main concept (as written in the source)
    val conceptLang: String,          // "en" | "ar"
    val statement: String,            // answer text (definition, cause, value ...)
    val items: List<String>,          // list members (classifications, symptom lists)
    val source: SourceRef,
    val confidence: Float,            // 0..1 pattern confidence
    val hash: String                 // normalized identity for dedup
) {
    /** Sentence-level language of this fact ("en" / "ar" / "mixed"). */
    val lang: String get() = conceptLang
}

/** A full analysis of one document. */
data class AnalysisResult(
    val pages: Int,
    val sentences: Int,
    val facts: List<Fact>,
    val concepts: List<ConceptScore>,
    val language: String,            // "en" | "ar" | "mixed"
    val isScanned: Boolean,          // PDF had no text layer
    val sourceName: String,
    val sourceKind: String
) {
    val factsByType: Map<FactType, List<Fact>> get() = facts.groupBy { it.type }
}

/** A concept with its importance score (drives ordering and focus modes). */
data class ConceptScore(
    val concept: String,
    val score: Float,               // TF-IDF-ish importance
    val frequency: Int,
    val inHeading: Boolean,
    val factCount: Int
)

/** One generated question, before the user accepts it into a deck. */
data class GeneratedQuestion(
    val kind: QuestionKind,
    val stem: String,                // question text
    val options: List<String>,       // exactly 4 for MCQ/EXCEPT/TF/FILL (2 for TF)
    val correctIndex: Int,          // -1 for SHORT_ANSWER / MATCHING
    val explanation: String,         // original source sentence (why it is correct)
    val fact: Fact,
    val difficulty: Difficulty,
    val quality: Int,                // 0..100
    val needsReview: Boolean,       // quality below auto-accept threshold
    val pairs: List<Pair<String, String>> = emptyList(),   // MATCHING: term → definition
    /** v2.3.0: scientific verification result (null = not verified / offline mode). */
    val verification: VerificationResult? = null
)

/** One generated flashcard, before the user accepts it into a deck. */
data class GeneratedCard(
    val front: String,
    val back: String,
    val fact: Fact,
    val quality: Int,
    val needsReview: Boolean,
    /** v2.3.0: scientific verification result (null = not verified / offline mode). */
    val verification: VerificationResult? = null
)

// ---- v2.3.0: scientific verification (hybrid online/offline) ----

/** Authoritative source that supports (or contradicts) a statement. */
data class Citation(
    val source: String,      // "PubMed" | "MeSH" | "Wikidata" | "Wikipedia"
    val url: String,
    val retrievedAt: Long,   // epoch millis
    val snippet: String      // supporting text returned by the source
)

/** The five verification states of the Scientific Verification Engine. */
enum class VerificationStatus { VERIFIED, PARTIALLY_VERIFIED, UNVERIFIED, CONTRADICTED, NEEDS_REVIEW }

/** Result of verifying one statement against authoritative sources. */
data class VerificationResult(
    val status: VerificationStatus,
    val citations: List<Citation> = emptyList(),
    val note: String = ""
)

/** Language selection for generation. */
enum class LanguageMode { AUTO, EN, AR }

/** What part of the analyzed content to focus generation on. */
enum class FocusMode { ENTIRE, IMPORTANT, UNREVIEWED }

/** Full option set of the "Generate Study Materials" screen. */
data class GenerationOptions(
    val maxQuestions: Int = 20,
    val maxFlashcards: Int = 30,
    val questionKinds: Set<QuestionKind> = setOf(QuestionKind.MCQ),
    val difficulties: Set<Difficulty> = setOf(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD),
    val language: LanguageMode = LanguageMode.AUTO,
    val focus: FocusMode = FocusMode.ENTIRE,
    val selectedPages: Set<Int> = emptySet(),
    val requireQuality: Int = 60,
    val includeNeedsReview: Boolean = false,
    val avoidDuplicatesOf: Set<String> = emptySet()   // fact hashes already in decks
)

/** Progress reported while analyzing / generating (all on background threads). */
data class EngineProgress(
    val phase: String,               // stable phase key for localization
    val percent: Int                 // 0..100, -1 = indeterminate
)

/** In-app engine diagnostics (section: quality tests) — one check result. */
data class SelfTestCheck(
    val id: String,
    val passed: Boolean,
    val detail: String
)

/** In-app engine diagnostics for one corpus case. */
data class SelfTestCaseResult(
    val caseId: String,
    val title: String,
    val milliseconds: Long,
    val factsFound: Int,
    val questionsGenerated: Int,
    val cardsGenerated: Int,
    val checks: List<SelfTestCheck>
) {
    val passed: Boolean get() = checks.all { it.passed }
}

/** Whole self-test run. */
data class SelfTestReport(
    val results: List<SelfTestCaseResult>,
    val totalMillis: Long,
    val usedHeapMb: Long
) {
    val passedCount: Int get() = results.count { it.passed }
    val totalChecks: Int get() = results.sumOf { it.checks.size }
    val passedChecks: Int get() = results.sumOf { r -> r.checks.count { it.passed } }
    val allPassed: Boolean get() = results.all { it.passed }
}
