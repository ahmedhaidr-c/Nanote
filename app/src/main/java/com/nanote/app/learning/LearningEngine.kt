package com.nanote.app.learning

import javax.inject.Inject
import javax.inject.Singleton

/**
 * NaNote Learning Engine — orchestrator.
 *
 * Pure algorithmic, fully offline pipeline:
 *   document text → cleaning & segmentation → sentence analysis (facts) →
 *   keyword/concept ranking → question & flashcard generation →
 *   quality evaluation & duplicate filtering.
 *
 * The engine holds no Android dependency beyond DI; it never performs I/O
 * and never touches the network. Heavy work is executed by the caller on a
 * background dispatcher; the progress callback reports each phase.
 */
@Singleton
class LearningEngine @Inject constructor() {

    val dictionary = MedicalDictionary()

    /** Runs text cleaning + segmentation + fact & concept analysis. */
    fun analyze(
        doc: DocumentExtractor.ExtractedDoc,
        onProgress: (EngineProgress) -> Unit = {}
    ): AnalysisResult {
        onProgress(EngineProgress(PHASE_CLEAN, 10))
        val pages = doc.pages
        val blocks = TextPipeline.structure(pages)
        val deduped = dedupeBlocks(blocks)
        val sentences = TextPipeline.sentences(deduped)
        onProgress(EngineProgress(PHASE_ANALYZE, 45))
        val facts = SentenceAnalyzer(dictionary).analyze(sentences, doc.sourceName)
        onProgress(EngineProgress(PHASE_CONCEPTS, 70))
        val concepts = KeywordExtractor(dictionary).rank(sentences, facts)
        return AnalysisResult(
            pages = pages.size,
            sentences = sentences.size,
            facts = facts,
            concepts = concepts,
            language = TextPipeline.detectLanguage(doc.allText),
            isScanned = doc.isScanned,
            sourceName = doc.sourceName,
            sourceKind = doc.sourceKind
        )
    }

    /** Paragraph-level duplicate removal after structuring. */
    private fun dedupeBlocks(blocks: List<TextPipeline.Block>): List<TextPipeline.Block> {
        val seen = ArrayList<String>()
        val out = ArrayList<TextPipeline.Block>()
        for (b in blocks) {
            if (b.kind != TextPipeline.BlockKind.PARAGRAPH) {
                out.add(b)
                continue
            }
            val key = TextPipeline.normalizeKey(b.text)
            if (key.isEmpty()) continue
            if (seen.any { TextPipeline.similarity(it, key) >= 0.9 }) continue
            seen.add(key)
            out.add(b)
        }
        return out
    }

    /** Classification member → definition (used by matching questions). */
    fun classificationLinks(facts: List<Fact>): Map<String, String> {
        val byConcept = HashMap<String, String>()
        for (f in facts) {
            if (f.type == FactType.DEFINITION && f.statement.isNotBlank()) {
                val k = TextPipeline.normalizeKey(f.concept)
                if (!byConcept.containsKey(k)) byConcept[k] = f.statement
                // dictionary aliases also resolve
                dictionary.find(f.concept)?.let { e ->
                    val ck = MedicalDictionary.normalizeTerm(e.canonical)
                    if (!byConcept.containsKey(ck)) byConcept[ck] = f.statement
                }
            }
        }
        val links = HashMap<String, String>()
        for (f in facts) {
            if (f.type !in listOf(FactType.CLASSIFICATION, FactType.TYPE, FactType.STAGE)) continue
            for (m in f.items) {
                val direct = byConcept[TextPipeline.normalizeKey(m)]
                if (direct != null) {
                    links[TextPipeline.normalizeKey(m)] = direct
                    continue
                }
                dictionary.find(m)?.let { e ->
                    val alias = byConcept[MedicalDictionary.normalizeTerm(e.canonical)]
                    if (alias != null) links[TextPipeline.normalizeKey(m)] = alias
                }
            }
        }
        return links
    }

    /** Generates MCQ-style questions (all selected kinds). */
    fun generateQuestions(
        analysis: AnalysisResult,
        options: GenerationOptions,
        onProgress: (EngineProgress) -> Unit = {}
    ): List<GeneratedQuestion> {
        onProgress(EngineProgress(PHASE_QUESTIONS, 20))
        val links = classificationLinks(analysis.facts)
        val generator = QuestionGenerator(dictionary)
        val questions = generator.generate(analysis.facts, options, analysis.concepts, links)
        onProgress(EngineProgress(PHASE_QUESTIONS, 100))
        return questions
    }

    /** Generates flashcards. */
    fun generateFlashcards(
        analysis: AnalysisResult,
        options: GenerationOptions,
        onProgress: (EngineProgress) -> Unit = {}
    ): List<GeneratedCard> {
        onProgress(EngineProgress(PHASE_CARDS, 20))
        val cards = FlashcardGenerator().generate(analysis.facts, options)
        onProgress(EngineProgress(PHASE_CARDS, 100))
        return cards
    }

    companion object {
        const val PHASE_CLEAN = "clean"
        const val PHASE_ANALYZE = "analyze"
        const val PHASE_CONCEPTS = "concepts"
        const val PHASE_QUESTIONS = "questions"
        const val PHASE_CARDS = "cards"
    }
}
