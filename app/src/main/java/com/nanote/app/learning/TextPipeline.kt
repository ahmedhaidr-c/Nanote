package com.nanote.app.learning

/**
 * Text Cleaning + Language Detection + Text Segmentation engine.
 *
 * Turns raw extracted text into structured blocks (headings, paragraphs,
 * list rows, table rows) and sentences, while preserving the scientific
 * payload of the document: numbers, percentages, units, medical
 * abbreviations and Arabic/English mixed terminology.
 */
object TextPipeline {

    // ------------------------------------------------------------------
    // Language detection
    // ------------------------------------------------------------------

    /** True for Arabic / Hebrew / Persian presentation blocks. */
    private fun isRtlChar(c: Char): Boolean =
        c in '\u0590'..'\u08FF' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF'

    private fun isArabicLetter(c: Char): Boolean =
        c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F' || isRtlChar(c)

    /** "ar" when Arabic letters dominate, "en" when Latin dominates, "mixed" otherwise. */
    fun detectLanguage(text: String): String {
        var ar = 0
        var en = 0
        for (c in text) {
            if (isArabicLetter(c)) ar++
            else if (c.isLetter()) en++
        }
        val total = ar + en
        if (total == 0) return "en"
        return when {
            ar * 100 >= total * 70 -> "ar"
            en * 100 >= total * 70 -> "en"
            else -> "mixed"
        }
    }

    fun sentenceLanguage(text: String): String {
        var ar = 0
        var en = 0
        for (c in text) {
            if (isArabicLetter(c)) ar++
            else if (c.isLetter()) en++
        }
        return when {
            ar > en * 2 -> "ar"
            en > ar * 2 -> "en"
            else -> "mixed"
        }
    }

    // ------------------------------------------------------------------
    // Cleaning
    // ------------------------------------------------------------------

    /** Abbreviations whose final period must never end a sentence. */
    private val ABBREVIATIONS = listOf(
        "e.g", "i.e", "etc", "vs", "approx", "Dr", "Mr", "Mrs", "Ms", "St",
        "Fig", "No", "Eq", "cf", "ca", "min", "max", "ref"
    )

    /**
     * Cleans one raw line: strips bullet decorations, collapses spaces,
     * removes junk symbols that carry no meaning, and repairs common
     * extraction artifacts. Numbers, units, %, / and - are always kept.
     */
    fun cleanLine(raw: String): String {
        var s = raw
            .replace('\u00A0', ' ')          // nbsp
            .replace('\u200F', ' ')          // RLM marker
            .replace('\u200E', ' ')          // LRM marker
            .replace('\uFEFF', ' ')          // BOM
        // Strip markdown-ish / OCR junk symbols at word boundaries but keep
        // the content. '#' bullet markers, '>' quotes, '*' decorations.
        s = s.replace(Regex("^[#*>•▪◦‣·–—]+\\s*"), "")
        s = s.replace(Regex("\\*+"), "")
        s = s.replace(Regex("https?://\\S+"), " ")   // URLs carry no facts
        s = s.replace(Regex("\\s{2,}"), " ")
        return s.trim()
    }

    /**
     * Joins words that were hyphen-split across a line break:
     * "hyper-\ntension" → "hypertension". Only when the fragment after the
     * break starts with a lowercase letter (the classic PDF re-flow case).
     */
    private fun joinHyphenated(lines: List<String>): List<String> {
        val out = ArrayList<String>()
        for (line in lines) {
            val trimmed = line.trim()
            val prev = out.lastOrNull()
            if (trimmed.isNotEmpty() && trimmed[0].isLowerCase() && prev != null && prev.endsWith("-")) {
                out[out.size - 1] = prev.dropLast(1) + trimmed
            } else {
                out.add(trimmed)
            }
        }
        return out
    }

    /** Removes paragraphs that are (near-)duplicates of an earlier paragraph. */
    fun removeDuplicateParagraphs(paragraphs: List<String>): List<String> {
        val seen = ArrayList<String>()
        val out = ArrayList<String>()
        for (p in paragraphs) {
            val key = normalizeKey(p)
            if (key.isEmpty()) continue
            val dup = seen.any { s -> similarity(s, key) >= 0.9 }
            if (!dup) {
                seen.add(key)
                out.add(p)
            }
        }
        return out
    }

    // ------------------------------------------------------------------
    // Normalization & similarity (shared with the duplicate detector)
    // ------------------------------------------------------------------

    private val ARABIC_DIACRITICS = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")

    /** Lower-cases, removes diacritics / punctuation and collapses whitespace. */
    fun normalizeKey(text: String): String {
        var s = text.lowercase()
        s = ARABIC_DIACRITICS.replace(s, "")
        s = s.replace(Regex("[\\p{Punct}\\u060C\\u061B\\u061F؟،؛]"), " ")
        s = s.replace(Regex("\\s+"), " ").trim()
        return s
    }

    /** Token-set Jaccard similarity of two normalized strings (0..1). */
    fun jaccard(a: String, b: String): Float {
        val ta = normalizeKey(a).split(' ').filter { it.isNotBlank() }.toSet()
        val tb = normalizeKey(b).split(' ').filter { it.isNotBlank() }.toSet()
        if (ta.isEmpty() || tb.isEmpty()) return 0f
        val inter = ta.intersect(tb).size
        val union = ta.union(tb).size
        return inter.toFloat() / union.toFloat()
    }

    /** Character 3-gram cosine similarity (0..1) — robust to word order. */
    fun trigramSimilarity(a: String, b: String): Float {
        val ga = trigrams(normalizeKey(a))
        val gb = trigrams(normalizeKey(b))
        if (ga.isEmpty() || gb.isEmpty()) return 0f
        var dot = 0L
        for ((k, v) in ga) {
            val w = gb[k] ?: 0
            dot += v.toLong() * w
        }
        val na = Math.sqrt(ga.values.sumOf { it.toLong() * it }.toDouble())
        val nb = Math.sqrt(gb.values.sumOf { it.toLong() * it }.toDouble())
        return if (na > 0 && nb > 0) (dot / (na * nb)).toFloat() else 0f
    }

    private fun trigrams(s: String): Map<String, Int> {
        if (s.length < 3) return if (s.isEmpty()) emptyMap() else mapOf(s to 1)
        val m = HashMap<String, Int>()
        var i = 0
        while (i + 3 <= s.length) {
            val g = s.substring(i, i + 3)
            m[g] = (m[g] ?: 0) + 1
            i++
        }
        return m
    }

    /** Combined fast similarity used by dedup checks. */
    fun similarity(a: String, b: String): Float =
        maxOf(jaccard(a, b), trigramSimilarity(a, b))

    /** Classic Levenshtein distance ratio (0..1, 1 = identical). */
    fun levenshteinRatio(a: String, b: String): Float {
        val x = normalizeKey(a)
        val y = normalizeKey(b)
        if (x == y) return 1f
        if (x.isEmpty() || y.isEmpty()) return 0f
        val dp = IntArray(y.length + 1)
        for (j in 0..y.length) dp[j] = j
        for (i in 1..x.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..y.length) {
                val tmp = dp[j]
                dp[j] = minOf(
                    dp[j] + 1,
                    dp[j - 1] + 1,
                    prev + if (x[i - 1] == y[j - 1]) 0 else 1
                )
                prev = tmp
            }
        }
        return 1f - dp[y.length].toFloat() / maxOf(x.length, y.length)
    }

    // ------------------------------------------------------------------
    // Segmentation
    // ------------------------------------------------------------------

    enum class BlockKind { HEADING, PARAGRAPH, LIST_ROW, TABLE_ROW }

    data class Block(
        val kind: BlockKind,
        val text: String,
        val page: Int,
        val heading: String,
        val key: String,          // table-row key ("Risk factor", "Types of shock")
        val value: String         // table-row value
    )

    data class Sentence(
        val text: String,
        val page: Int,
        val heading: String,
        val kind: BlockKind
    )

    /** Splits text into sentences, protecting abbreviations and decimals. */
    fun splitSentences(paragraph: String): List<String> {
        val sb = StringBuilder(paragraph.length)
        val words = paragraph.split(' ')
        for ((i, w) in words.withIndex()) {
            val bare = w.trim('.', ',', ';')
            sb.append(w)
            // If the word minus its final period is a known abbreviation,
            // shield the period so it cannot terminate the sentence.
            if (ABBREVIATIONS.any { it.equals(bare, ignoreCase = true) } && w.endsWith(".")) {
                sb.setLength(sb.length - 1)
                sb.append('\u0001')
            }
            if (i < words.size - 1) sb.append(' ')
        }
        val shielded = sb.toString()
        val parts = shielded.split(Regex("(?<=[.!?؟…])\\s+"))
        return parts.map { p ->
            p.replace('\u0001', '.').trim()
        }.filter { it.length >= 3 }
    }

    private fun looksLikeHeading(line: String): Boolean {
        val t = line.trim()
        if (t.isEmpty()) return false
        if (t.length > 90) return false
        if (t.endsWith('.') && !t.endsWith("...")) return false
        if (Regex("^[#]+\\s*").containsMatchIn(t)) return true
        // "Chapter 3 — Pathology", "Shock — Quick Reference Card"
        if (t.contains(" — ") && t.split(" — ").all { it.length <= 50 }) return true
        if (t.endsWith(":") && t.length <= 60) return true
        // Numbered heading "1. Introduction"
        // v2.3.8: require title-ish casing of the text after the number —
        // numbered-list SENTENCES ("3. the dose is...") are not headings.
        val numHeading = Regex("^(\\d{1,2}[.)])\\s+(\\S.*)$").find(t)
        if (numHeading != null && !t.contains(" is ") && !t.contains(" are ")) {
            val headWords = numHeading.groupValues[2].trim().split(Regex("\\s+"))
            val caps = headWords.count { w -> w.isNotEmpty() && w[0].isUpperCase() }
            if (headWords.isNotEmpty() && caps * 100 >= headWords.size * 80) return true
        }
        // ALL CAPS fragments (≤6 words)
        val words = t.split(Regex("\\s+"))
        if (words.size <= 7 && t.length > 3) {
            val letters = t.filter { it.isLetter() }
            if (letters.length >= 4 && letters.all { it.isUpperCase() }) return true
            // Title Case with no final punctuation
            if (!t.endsWith("?") && !t.endsWith("!")) {
                val capWords = words.count { w -> w.isNotEmpty() && w[0].isUpperCase() }
                if (capWords >= 2 && capWords * 100 >= words.size * 80 && !t.endsWith(".")) return true
            }
        }
        return false
    }

    private fun looksLikeListRow(line: String): Boolean =
        Regex("^[-•▪◦‣·*–—]?\\s*[-•▪◦‣]\\s+\\S").containsMatchIn(line) ||
            Regex("^\\(?\\d{1,2}[.)]\\s+\\S").containsMatchIn(line) ||
            Regex("^\\(?[a-h][.)]\\s+\\S").containsMatchIn(line)

    /** "Key: value" table-like rows (e.g. "Normal heart rate: 60 to 100 bpm"). */
    private fun splitTableRow(line: String): Pair<String, String>? {
        val idx = line.indexOf(':')
        if (idx <= 2 || idx >= line.length - 2) return null
        val key = line.substring(0, idx).trim()
        val value = line.substring(idx + 1).trim()
        if (key.isEmpty() || value.isEmpty()) return null
        if (key.length > 60 || value.length > 120) return null
        if (value.contains(":")) return null
        // Require the value to look like short content, not a full sentence pair
        if (key.split(' ').size > 8) return null
        return key to value
    }

    /**
     * Full segmentation: cleaned lines → hyphen repair → paragraph assembly →
     * structural blocks. Headings are attached as context to every following
     * block; duplicated paragraphs are dropped.
     */
    fun structure(pages: List<Pair<Int, String>>): List<Block> {
        val blocks = ArrayList<Block>()
        var currentHeading = ""
        val paragraphBuffer = ArrayList<String>()
        var bufferPage = 1

        fun flushParagraph() {
            if (paragraphBuffer.isEmpty()) return
            val joined = paragraphBuffer.joinToString(" ").trim()
            paragraphBuffer.clear()
            if (joined.isEmpty()) return
            // A colon row inside a flushed paragraph is re-checked below.
            blocks.add(Block(BlockKind.PARAGRAPH, joined, bufferPage, currentHeading, "", ""))
        }

        for ((pageIndex, raw) in pages) {
            val rawLines = raw.split('\n')
            val lines = joinHyphenated(rawLines.map { cleanLine(it) })
            var paragraphStart = true
            for (line in lines) {
                if (line.isEmpty()) {
                    flushParagraph()
                    continue
                }
                val row = splitTableRow(line)
                if (row != null) {
                    flushParagraph()
                    blocks.add(
                        Block(BlockKind.TABLE_ROW, line, pageIndex, currentHeading, row.first, row.second)
                    )
                    continue
                }
                if (looksLikeHeading(line)) {
                    flushParagraph()
                    currentHeading = line.trimEnd(':', ' ')
                    blocks.add(Block(BlockKind.HEADING, line, pageIndex, currentHeading, "", ""))
                    paragraphStart = true
                    continue
                }
                if (looksLikeListRow(line)) {
                    flushParagraph()
                    blocks.add(
                        Block(
                            BlockKind.LIST_ROW,
                            line.replace(Regex("^[-•▪◦‣·*–—]\\s+"), "")
                                .replace(Regex("^\\(?(?:\\d{1,2}|[a-h])[.)]\\s+"), "")
                                .trim(),
                            pageIndex, currentHeading, "", ""
                        )
                    )
                    continue
                }
                if (paragraphStart) {
                    paragraphStart = false
                    bufferPage = pageIndex
                }
                paragraphBuffer.add(line)
            }
            flushParagraph()
        }
        flushParagraph()
        return blocks
    }

    /** All analysis-ready sentences of the structured blocks, in order. */
    fun sentences(blocks: List<Block>): List<Sentence> {
        val out = ArrayList<Sentence>()
        for (b in blocks) {
            when (b.kind) {
                BlockKind.HEADING -> {}
                BlockKind.PARAGRAPH -> for (s in splitSentences(b.text)) {
                    out.add(Sentence(s, b.page, b.heading, b.kind))
                }
                BlockKind.LIST_ROW, BlockKind.TABLE_ROW ->
                    out.add(Sentence(b.text, b.page, b.heading, b.kind))
            }
        }
        return out
    }
}
