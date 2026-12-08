package com.nanote.app.ui.editor

import android.text.StaticLayout
import com.nanote.app.domain.TextDto
import com.nanote.app.ink.PagePainter
import com.nanote.app.pdf.WordBox

/** What the words of the active selection come from. */
enum class SelectionSource { PDF_LAYER, TEXT_ELEMENT, OCR }

/**
 * A live text selection over one page:
 *  - PDF pages: real words extracted from the PDF text layer (or OCR).
 *  - Text elements: words measured from the element's StaticLayout.
 * Handles drag both ends, select-all, line-grouped highlight rects.
 */
data class TextSelection(
    val pageId: String,
    val source: SelectionSource,
    /** null when the source is the PDF/OCR layer. */
    val textElementId: String? = null,
    val words: List<WordBox>,
    val startIndex: Int,
    val endIndex: Int
) {
    val lo: Int get() = minOf(startIndex, endIndex).coerceIn(0, words.size - 1)
    val hi: Int get() = maxOf(startIndex, endIndex).coerceIn(0, words.size - 1)

    val selectedWords: List<WordBox>
        get() = if (words.isEmpty()) emptyList() else words.subList(lo, hi + 1)

    val selectedText: String
        get() = selectedWords.joinToString(" ") { it.text }

    /** Bounding box of everything selected (page-local coords). */
    val bounds: FloatArray
        get() {
            val sel = selectedWords
            if (sel.isEmpty()) return floatArrayOf(0f, 0f, 0f, 0f)
            var x0 = Float.MAX_VALUE
            var y0 = Float.MAX_VALUE
            var x1 = -Float.MAX_VALUE
            var y1 = -Float.MAX_VALUE
            sel.forEach { w ->
                if (w.x0 < x0) x0 = w.x0
                if (w.y0 < y0) y0 = w.y0
                if (w.x1 > x1) x1 = w.x1
                if (w.y1 > y1) y1 = w.y1
            }
            return floatArrayOf(x0, y0, x1, y1)
        }

    /**
     * Per-line highlight rectangles: one rounded band per selected line,
     * spanning the full horizontal extent of the selected words on that line.
     */
    val lineRects: List<FloatArray>
        get() {
            val byLine = selectedWords.groupBy { it.lineIndex }
            return byLine.values.map { wordsInLine ->
                var top = Float.MAX_VALUE
                var bottom = -Float.MAX_VALUE
                var left = Float.MAX_VALUE
                var right = -Float.MAX_VALUE
                wordsInLine.forEach { w ->
                    if (w.lineTop < top) top = w.lineTop
                    if (w.lineBottom > bottom) bottom = w.lineBottom
                    if (w.x0 < left) left = w.x0
                    if (w.x1 > right) right = w.x1
                }
                floatArrayOf(left, top, right, bottom)
            }
        }

    fun withStart(idx: Int): TextSelection = copy(startIndex = idx.coerceIn(0, words.size - 1))
    fun withEnd(idx: Int): TextSelection = copy(endIndex = idx.coerceIn(0, words.size - 1))

    /**
     * True when the selected words are (mostly) Arabic/Hebrew — i.e. the line
     * reads right-to-left, so word 0 is the RIGHT-most word. The selection
     * handles anchor on the reading-order edges: for RTL the start handle sits
     * on the right, the end handle on the left.
     */
    val isRtl: Boolean
        get() {
            val sel = if (words.isEmpty()) words else selectedWords
            if (sel.isEmpty()) return false
            var rtl = 0
            sel.forEach { w ->
                for (c in w.text) {
                    if (c in '\u0590'..'\u08FF' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF') rtl++
                }
            }
            val chars = sel.sumOf { it.text.length }.coerceAtLeast(1)
            return rtl * 2 >= chars
        }
}

/** Geometry helpers for word lists. */
object TextSel {

    /** Index of the word under (x, y) with a vertical tolerance, or -1. */
    fun wordAt(words: List<WordBox>, x: Float, y: Float): Int {
        var best = -1
        var bestDist = Float.MAX_VALUE
        words.forEachIndexed { i, w ->
            val inLine = y >= w.lineTop - 4f && y <= w.lineBottom + 4f
            if (inLine) {
                if (x >= w.x0 - 3f && x <= w.x1 + 3f) return i
                // distance to nearest edge of the word on this line
                val dx = if (x < w.x0) w.x0 - x else x - w.x1
                if (dx < bestDist) {
                    bestDist = dx
                    best = i
                }
            }
        }
        return best
    }

    /** Nearest word index for handle drags (picks the closest word on the closest line). */
    fun nearestWord(words: List<WordBox>, x: Float, y: Float): Int {
        if (words.isEmpty()) return -1
        var best = 0
        var bestDist = Float.MAX_VALUE
        words.forEachIndexed { i, w ->
            val dx = if (x < w.x0) w.x0 - x else if (x > w.x1) x - w.x1 else 0f
            val dy = if (y < w.lineTop) w.lineTop - y else if (y > w.lineBottom) y - w.lineBottom else 0f
            val d = dx * dx + dy * dy
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    /** Word boxes of a text element, measured with its real StaticLayout. */
    fun textElementWords(t: TextDto): List<WordBox> {
        if (t.text.isBlank()) return emptyList()
        val layout: StaticLayout = PagePainter.buildTextLayout(t)
        val words = ArrayList<WordBox>()
        val text = t.text
        var idx = 0
        var lineIdx = 0
        while (idx < text.length) {
            // skip whitespace
            while (idx < text.length && text[idx].isWhitespace()) idx++
            if (idx >= text.length) break
            val start = idx
            while (idx < text.length && !text[idx].isWhitespace()) idx++
            val end = idx
            val line = layout.getLineForOffset(start)
            lineIdx = line
            // Boxes are PAGE-local (like x, which already includes t.x): the
            // element's own y offset must be added or taps / highlights only
            // ever hit text sitting at the very top of the page.
            val lineTop = t.y + layout.getLineTop(line).toFloat()
            val lineBottom = t.y + layout.getLineBottom(line).toFloat()
            val x0 = t.x + layout.getPrimaryHorizontal(start)
            val x1 = t.x + layout.getPrimaryHorizontal(end)
            words.add(
                WordBox(
                    text = text.substring(start, end),
                    x0 = minOf(x0, x1),
                    y0 = lineTop,
                    x1 = maxOf(x0, x1),
                    y1 = lineBottom,
                    lineTop = lineTop,
                    lineBottom = lineBottom,
                    lineIndex = lineIdx
                )
            )
        }
        return words
    }

    /** Selects the whole sentence/paragraph around a word (double-tap / expand). */
    fun paragraphRange(words: List<WordBox>, index: Int): Pair<Int, Int> {
        if (words.isEmpty()) return 0 to 0
        val idx = index.coerceIn(0, words.size - 1)
        val line = words[idx].lineIndex
        var lo = idx
        var hi = idx
        while (lo > 0 && words[lo - 1].lineIndex == line) lo--
        while (hi < words.size - 1 && words[hi + 1].lineIndex == line) hi++
        return lo to hi
    }
}
