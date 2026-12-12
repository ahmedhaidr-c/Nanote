package com.nanote.app.pdf

import android.content.Context
import com.nanote.app.util.runCatchingCancellable
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** One selectable word on a page, in page-local PDF points (origin = top-left). */
data class WordBox(
    val text: String,
    val x0: Float,
    val y0: Float,      // top of the glyphs
    val x1: Float,
    val y1: Float,     // bottom of the glyphs
    val lineTop: Float,
    val lineBottom: Float,
    val lineIndex: Int
) {
    val midY: Float get() = (lineTop + lineBottom) / 2f
    val midX: Float get() = (x0 + x1) / 2f
}

/**
 * Vertical glyph extents of a text run, derived from the embedded font's
 * ascent / descent so that selection bands hug the visible glyphs instead of
 * the nominal em box (which is visibly taller than the text). Falls back to
 * typical proportions when the font has no descriptor.
 */
internal fun glyphExtents(baselineY: Float, fontSize: Float, ascent: Float?, descent: Float?): Pair<Float, Float> {
    val fs = fontSize.coerceAtLeast(1f)
    val asc = (ascent ?: fs * 0.78f).coerceIn(fs * 0.55f, fs * 1.05f)
    val desc = (descent ?: -fs * 0.22f).coerceIn(-fs * 0.45f, -fs * 0.08f)
    return (baselineY - asc) to (baselineY - desc)
}

/**
 * Extracts the real text layer of a PDF page (not the rendered image) with the
 * exact position of every word, so the editor can build a true text-selection
 * system on top of imported documents.
 *
 * Results are cached per (file, page) — extraction happens once, selection
 * afterwards is pure in-memory geometry.
 */
@Singleton
class PdfTextExtractor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val mutex = Mutex()
    private val cache = HashMap<String, List<WordBox>>()
    @Volatile private var resourcesInitialized = false

    /** Words of [pageIndex] (0-based), in reading order (line by line, left to right). */
    suspend fun pageWords(file: File, pageIndex: Int): List<WordBox> =
        withContext(Dispatchers.IO) {
            val key = "${file.absolutePath}#$pageIndex"
            mutex.withLock {
                cache[key]?.let { return@withLock it }
            }
            // v2.3.8: cancellation-safe extraction — plain runCatching swallowed
            // the CancellationException of a cancelled selection, reporting it
            // as an empty page.
            val words = runCatchingCancellable { extractLocked(file, pageIndex) }.getOrDefault(emptyList())
            // v2.3.8: never cache the empty result (failed extraction or blank
            // page) — it used to poison the cache permanently and the page
            // could never recover without a restart.
            if (words.isEmpty()) return@withContext words
            mutex.withLock { cache[key] = words }
            words
        }

    /** Pre-extracts several pages (used by document search). */
    suspend fun pageWordsBulk(file: File, pageIndices: IntRange): Map<Int, List<WordBox>> =
        withContext(Dispatchers.IO) {
            pageIndices.associateWith { idx ->
                val key = "${file.absolutePath}#$idx"
                val cached = mutex.withLock { cache[key] }
                cached ?: runCatching { extractLocked(file, idx) }.getOrDefault(emptyList())
                    .also { w -> mutex.withLock { cache[key] = w } }
            }
        }

    fun cachedWords(file: File, pageIndex: Int): List<WordBox>? =
        cache["${file.absolutePath}#$pageIndex"]

    private fun extractLocked(file: File, pageIndex: Int): List<WordBox> {
        if (!resourcesInitialized) {
            PDFBoxResourceLoader.init(context)
            resourcesInitialized = true
        }
        PDDocument.load(file).use { doc ->
            if (pageIndex < 0 || pageIndex >= doc.numberOfPages) return emptyList()
            val stripper = object : PDFTextStripper() {
                val out = ArrayList<WordBox>()
                override fun writeString(text: String, positions: List<TextPosition>) {
                    if (positions.isEmpty()) return
                    var current = StringBuilder()
                    var startX = -1f
                    var endX = 0f
                    var fontSize = 0f
                    var topY = Float.MAX_VALUE
                    var bottomY = -Float.MAX_VALUE
                    fun flush() {
                        val raw = current.toString().trim()
                        val word = normalizeRtlWord(raw)
                        if (word.isNotEmpty() && startX >= 0f) {
                            // Small horizontal padding so the band visually
                            // covers the glyphs (advance widths exclude side bearings).
                            val pad = 0.8f
                            // RTL glyphs (Arabic) are emitted right-to-left, so
                            // the first glyph can be to the RIGHT of the last
                            // one - normalise so x0 is always the left edge.
                            val left = minOf(startX, endX) - pad
                            val right = maxOf(startX, endX) + pad
                            out.add(
                                WordBox(
                                    text = word,
                                    x0 = left,
                                    y0 = topY,
                                    x1 = right,
                                    y1 = bottomY,
                                    lineTop = topY,
                                    lineBottom = bottomY,
                                    lineIndex = 0
                                )
                            )
                        }
                        current = StringBuilder()
                        startX = -1f
                        fontSize = 0f
                        topY = Float.MAX_VALUE
                        bottomY = -Float.MAX_VALUE
                    }
                    positions.forEach { tp ->
                        val str = tp.unicode ?: return@forEach
                        for (ch in str) {
                            if (ch == ' ' || ch == '\u00A0') {
                                flush()
                            } else {
                                if (current.isEmpty()) {
                                    startX = tp.xDirAdj
                                    fontSize = tp.fontSizeInPt
                                }
                                val desc = runCatching { tp.font?.fontDescriptor }.getOrNull()
                                val (t, b) = glyphExtents(
                                    tp.yDirAdj, tp.fontSizeInPt,
                                    runCatching { desc?.ascent }.getOrNull(),
                                    runCatching { desc?.descent }.getOrNull()
                                )
                                if (t < topY) topY = t
                                if (b > bottomY) bottomY = b
                                endX = tp.xDirAdj + tp.widthDirAdj
                                if (tp.fontSizeInPt > fontSize) fontSize = tp.fontSizeInPt
                                current.append(ch)
                            }
                        }
                    }
                    flush()
                }
            }
            stripper.sortByPosition = true
            stripper.startPage = pageIndex + 1   // 1-based
            stripper.endPage = pageIndex + 1
            stripper.getText(doc)
            return normalize(stripper.out)
        }
    }

    /**
     * Groups words into lines, assigns stable line indexes and line extents.
     * Arabic/RTL lines are ordered right-to-left so the selected text reads
     * naturally (word 0 = rightmost).
     */
    private fun normalize(words: List<WordBox>): List<WordBox> {
        if (words.isEmpty()) return words
        // Group by baseline (rounded).
        data class Line(val top: Float, val bottom: Float, val rtl: Boolean)
        val lines = ArrayList<Line>()
        val lineIndexByWord = IntArray(words.size)
        words.forEachIndexed { i, w ->
            val key = Math.round((w.lineTop + w.lineBottom) / 2f)
            var idx = lines.indexOfFirst {
                Math.abs(Math.round((it.top + it.bottom) / 2f) - key) <= Math.max(2f, (it.bottom - it.top) * 0.4f)
            }
            val rtl = isRtlText(w.text)
            if (idx < 0) {
                lines.add(Line(w.lineTop, w.lineBottom, rtl))
                idx = lines.size - 1
            } else {
                val l = lines[idx]
                lines[idx] = Line(minOf(l.top, w.lineTop), maxOf(l.bottom, w.lineBottom), l.rtl || rtl)
            }
            lineIndexByWord[i] = idx
        }
        // Sort within each line: left-to-right for LTR lines, right-to-left
        // for RTL (Arabic) lines.
        val result = words.mapIndexed { i, w ->
            val l = lines[lineIndexByWord[i]]
            w.copy(lineIndex = lineIndexByWord[i], lineTop = l.top, lineBottom = l.bottom)
        }
        return result.sortedWith(
            compareBy({ it.lineIndex }, { if (lines[it.lineIndex].rtl) -it.x0 else it.x0 })
        )
    }

    /** True when the text is mostly Arabic/Hebrew/Persian glyphs. */
    private fun isRtlText(text: String): Boolean {
        if (text.isEmpty()) return false
        var rtl = 0
        for (c in text) {
            if (c in '\u0590'..'\u08FF' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF') rtl++
        }
        return rtl * 2 >= text.length
    }

    /**
     * Arabic PDFs usually store the shaped presentation forms (U+FB50..U+FDFF,
     * U+FE70..U+FEFF) in VISUAL order — the left-most glyph first — so the raw
     * word text reads backwards. When presentation forms are present:
     *   1. fold them to the standard base letters (NFKC), and
     *   2. reverse the run (keeping combining marks attached to their base) so
     *      the word is in logical reading order.
     * PDFs that already emit base letters in logical order pass through
     * untouched, so this can never break a correct document.
     */
    internal fun normalizeRtlWord(raw: String): String {
        if (raw.isEmpty()) return raw
        val hasPresentation = raw.any {
            it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF'
        }
        if (!hasPresentation) return raw
        val base = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFKC)
        val nonSpace = base.filterNot { it.isWhitespace() }
        val rtlCount = nonSpace.count {
            it in '\u0590'..'\u08FF' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF'
        }
        return if (rtlCount * 2 >= nonSpace.length) reverseKeepingMarks(base) else base
    }

    /** Reverses the string while combining marks stay on their base letter. */
    private fun reverseKeepingMarks(text: String): String {
        val groups = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val chunk = text.substring(i, i + Character.charCount(cp))
            val isMark = Character.getType(cp) == Character.NON_SPACING_MARK.toInt()
            if (isMark && groups.isNotEmpty()) {
                groups[groups.size - 1] += chunk
            } else {
                groups.add(chunk)
            }
            i += Character.charCount(cp)
        }
        return groups.reversed().joinToString("")
    }
}
