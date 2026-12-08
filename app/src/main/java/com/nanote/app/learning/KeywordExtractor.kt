package com.nanote.app.learning

/**
 * Keyword & Concept Extraction engine.
 *
 * Scores every candidate concept with a TF-IDF-style formula enriched with:
 *  - frequency (term frequency across the document)
 *  - dictionary recognition (medical term = strong concept)
 *  - heading presence (a concept in a heading is lecture-organizing)
 *  - definition presence (definitional subjects are exam favourites)
 *  - multi-word bonus (specific beats generic)
 *
 * Frequency alone never decides the ranking — a common filler word that is
 * not a concept can never win because it is not recognized as one.
 */
class KeywordExtractor(private val dictionary: MedicalDictionary) {

    // English stop words (kept small — we do not want to drop medical payload).
    private val STOP = hashSetOf(
        "the", "a", "an", "of", "in", "to", "and", "or", "is", "are", "was",
        "were", "be", "been", "by", "for", "with", "as", "at", "on", "it",
        "this", "that", "these", "those", "from", "which", "who", "whom",
        "their", "its", "also", "than", "then", "there", "can", "may", "will",
        "should", "must", "has", "have", "had", "not", "no", "yes", "but",
        "into", "about", "over", "under", "between", "such", "each", "any",
        "all", "most", "more", "less", "very", "some", "other", "during",
        "both", "when", "while", "however", "therefore", "thus", "via",
        "per", "one", "two", "three", "four", "five", "first", "second",
        "third", "final", "type", "types", "note", "notes", "lecture",
        "chapter", "summary", "introduction", "conclusion", "definition",
        "هو", "هي", "من", "في", "على", "إلى", "الى", "عن", "مع", "أو", "او",
        "كل", "بين", "ثم", "أي", "اي", "هذا", "هذه", "ذلك", "التي", "الذي",
        "حيث", "عند", "بعد", "قبل", "قد", "لا", "ما", "لم", "لن", "كان",
        "كانت", "يكون", "تكون", "هناك", "كما", "أيضا", "ايضا", "مثل"
    )

    /** Extracts and ranks the concepts of an analysis set of sentences. */
    fun rank(sentences: List<TextPipeline.Sentence>, facts: List<Fact>): List<ConceptScore> {
        // ---- document frequency per "virtual document" (block) ----
        val blocks = sentences.map { it.text }
        val tf = HashMap<String, Int>()            // term frequency overall
        val df = HashMap<String, Int>()            // blocks containing term
        val headingHits = HashSet<String>()
        val dictionaryHits = HashSet<String>()

        // Single pass: tokens + dictionary phrases per block.
        sentences.forEachIndexed { blockIndex, s ->
            val seenHere = HashSet<String>()
            for (tok in tokens(s.text)) {
                val key = TextPipeline.normalizeKey(tok)
                if (key.length < 3 || STOP.contains(key)) continue
                seenHere.add(key)
                tf[key] = (tf[key] ?: 0) + 1
            }
            for (entry in dictionary.termsIn(s.text)) {
                val key = MedicalDictionary.normalizeTerm(entry.canonical)
                dictionaryHits.add(key)
                seenHere.add(key)
                tf[key] = (tf[key] ?: 0) + 1
            }
            for (k in seenHere) df[k] = (df[k] ?: 0) + 1
            if (s.heading.isNotBlank()) {
                for (h in dictionary.termsIn(s.heading)) {
                    headingHits.add(MedicalDictionary.normalizeTerm(h.canonical))
                }
                for (t in tokens(s.heading)) {
                    val key = TextPipeline.normalizeKey(t)
                    if (key.length > 3 && !STOP.contains(key)) headingHits.add(key)
                }
            }
        }

        val n = blocks.size.coerceAtLeast(1)
        val definedConcepts = HashSet<String>()
        for (f in facts) {
            definedConcepts.add(TextPipeline.normalizeKey(f.concept))
            definedConcepts.add(MedicalDictionary.normalizeTerm(f.concept))
        }
        val factCounts = HashMap<String, Int>()
        for (f in facts) {
            val k = MedicalDictionary.normalizeTerm(f.concept)
            factCounts[k] = (factCounts[k] ?: 0) + 1
        }

        val scored = ArrayList<ConceptScore>()
        for ((term, frequency) in tf) {
            if (frequency < 1) continue
            var score = 0f
            // TF: dampened so a term repeated 30 times cannot dominate.
            score += 1.6f * (1f - 1f / (1f + frequency * 0.35f))
            // IDF: rare-ish terms (present in few blocks) rank higher than
            // boiler-plate repeated everywhere.
            val docFreq = df[term] ?: 1
            score += 2.2f * (Math.log((n + 1.0) / (docFreq + 0.5)) + 0.3).toFloat().coerceIn(0f, 3f)
            if (dictionaryHits.contains(term)) score += 1.5f
            if (headingHits.contains(term)) score += 1.2f
            if (definedConcepts.contains(term)) score += 1.4f
            val fc = factCounts[term] ?: 0
            if (fc > 0) score += 0.8f * fc.coerceAtMost(4)
            if (term.contains(' ')) score += 0.5f      // multi-word = specific
            scored.add(
                ConceptScore(
                    concept = term,
                    score = score,
                    frequency = frequency,
                    inHeading = headingHits.contains(term),
                    factCount = fc
                )
            )
        }
        scored.sortByDescending { it.score }
        return scored.take(60)
    }

    private fun tokens(text: String): List<String> =
        text.split(Regex("[^\\p{L}\\p{N}'-]+")).filter { it.isNotBlank() }
}
