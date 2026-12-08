package com.nanote.app.learning

/**
 * Lookup layer over [MedicalDictionaryData]: longest-match term recognition
 * in English and Arabic text, plus same-category term pools used by the
 * distractor generator. All data is embedded in the app — no network, no
 * models, no accounts.
 */
class MedicalDictionary {

    private val byTerm = HashMap<String, MedicalDictionaryData.Entry>()
    private val byCategory = HashMap<String, MutableList<String>>()

    init {
        for (e in MedicalDictionaryData.entries) {
            index(e.canonical, e)
            for (a in e.aliases) index(a, e)
            for (a in e.arabic) index(a, e)
        }
    }

    private fun index(term: String, e: MedicalDictionaryData.Entry) {
        val key = MedicalDictionary.normalizeTerm(term)
        if (key.isNotEmpty()) {
            byTerm[key] = e
            byCategory.getOrPut(e.category) { ArrayList() }.add(e.canonical)
        }
    }

    companion object {
        fun normalizeTerm(t: String): String =
            t.lowercase().trim().replace(Regex("\\s+"), " ")

        /** Arabic letters are letters too for word splitting. */
        fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '\'' || c == '-'
    }

    /** Exact (normalized) lookup. */
    fun find(term: String): MedicalDictionaryData.Entry? = byTerm[normalizeTerm(term)]

    /** All dictionary terms found in [text], longest match wins. */
    fun termsIn(text: String): List<MedicalDictionaryData.Entry> {
        if (text.isEmpty()) return emptyList()
        val found = LinkedHashSet<MedicalDictionaryData.Entry>()
        val lower = text.lowercase()
        // Whole-phrase scan: try every dictionary surface form, longest first,
        // and never count overlapping shorter aliases of the same entry.
        val surfaces = ArrayList<Pair<String, MedicalDictionaryData.Entry>>()
        for ((k, e) in byTerm) surfaces.add(k to e)
        surfaces.sortByDescending { it.first.length }
        val taken = IntArray(lower.length)
        for ((surface, entry) in surfaces) {
            var from = 0
            while (true) {
                val i = lower.indexOf(surface, from)
                if (i < 0) break
                val beforeOk = i == 0 || !isWordChar(lower[i - 1])
                val after = i + surface.length
                val afterOk = after >= lower.length || !isWordChar(lower[after])
                if (beforeOk && afterOk && (i until after).all { taken[it] == 0 }) {
                    found.add(entry)
                    for (j in i until after) taken[j] = 1
                }
                from = i + 1
                if (found.size >= 40) break
            }
            if (found.size >= 40) break
        }
        return found.toList()
    }

    /** Category of a single term (lowercased) or null when unknown. */
    fun categoryOf(term: String): String? = find(term)?.category

    /**
     * Same-category distractor pool: canonical terms of the same category as
     * [canonical], excluding [excludeThese] (normalized) and the term itself.
     */
    fun sameCategoryPool(category: String, excludeThese: Collection<String>): List<String> {
        val excluded = excludeThese.map { normalizeTerm(it) }.toHashSet()
        val pool = byCategory[category] ?: return emptyList()
        return pool.filter { normalizeTerm(it) !in excluded }
    }

    val entryCount: Int get() = MedicalDictionaryData.entries.size
}
