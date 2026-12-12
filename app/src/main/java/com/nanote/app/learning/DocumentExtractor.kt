package com.nanote.app.learning

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.net.Uri
import android.util.Xml
import com.nanote.app.data.LibraryRepository
import com.nanote.app.data.NoteStore
import com.nanote.app.domain.PageContentDto
import com.nanote.app.ink.PagePainter
import com.nanote.app.pdf.OcrEngine
import com.nanote.app.pdf.PdfRenderManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import org.xmlpull.v1.XmlPullParser

/**
 * Document Text Extraction engine — the single entry point for every study
 * source: stored PDF notebooks, imported PDF/DOCX/PPTX/TXT files (via SAF),
 * NaNote notebooks (text boxes + optional handwriting OCR) and pasted text.
 * Text is always extracted as REAL text (with page numbers); scanned PDFs
 * are detected and routed through the on-device OCR engine when the user
 * opts in. Nothing ever leaves the device.
 */
@Singleton
class DocumentExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pdfRender: PdfRenderManager,
    private val ocr: OcrEngine,
    private val repo: LibraryRepository,
    private val noteStore: NoteStore
) {

    /** Fully extracted document: page text (1-based) + metadata for traceability. */
    data class ExtractedDoc(
        val pages: List<Pair<Int, String>>,
        val sourceKind: String,
        val sourceName: String,
        val isScanned: Boolean,
        val pageCount: Int,
        val notebookId: String? = null,
        /** Local copy of the source PDF (SAF imports) — kept for the OCR pass. */
        val file: File? = null
    ) {
        val allText: String get() = pages.joinToString("\n\n") { it.second }
        val charCount: Int get() = pages.sumOf { it.second.length }
    }

    private var pdfBoxReady = false
    private fun initPdfBox() {
        if (!pdfBoxReady) {
            PDFBoxResourceLoader.init(context)
            pdfBoxReady = true
        }
    }

    // ------------------------------------------------------------------
    // NaNote notebook (text boxes, and handwriting via on-device OCR)
    // ------------------------------------------------------------------

    suspend fun fromNotebook(
        notebookId: String,
        includeHandwriting: Boolean,
        onProgress: suspend (done: Int, total: Int) -> Unit
    ): ExtractedDoc? = withContext(Dispatchers.IO) {
        val notebook = notebookById(notebookId) ?: return@withContext null
        val pages = repo.pages(notebookId).sortedBy { it.pageIndex }
        val contents = noteStore.loadAll(notebookId, pages.map { it.id })
        val out = ArrayList<Pair<Int, String>>()
        pages.forEachIndexed { i, page ->
            coroutineContext.ensureActive()
            val content = contents[page.id] ?: PageContentDto.EMPTY
            val text = buildNotePageText(content)
            val hand = if (includeHandwriting && text.length < 1200) {
                recognizeHandwriting(page, content)
            } else ""
            val combined = listOf(text, hand).filter { it.isNotBlank() }.joinToString("\n\n")
            out.add((page.pdfPageIndex + 1).coerceAtLeast(i + 1) to combined)
            onProgress(i + 1, pages.size)
        }
        ExtractedDoc(
            pages = out,
            sourceKind = SourceKind.NOTE,
            sourceName = notebook.title,
            isScanned = false,
            pageCount = out.size,
            notebookId = notebookId
        )
    }

    private suspend fun notebookById(notebookId: String): com.nanote.app.data.db.NotebookEntity? =
        repo.observeNotebook(notebookId).firstOrNull()

    /** Text boxes of one page, ordered top-to-bottom / right-to-left for RTL. */
    private fun buildNotePageText(content: PageContentDto): String {
        if (content.texts.isEmpty()) return ""
        val sorted = content.texts.sortedWith(
            compareBy({ it.y }, { it.x })
        )
        val lines = ArrayList<String>()
        var lastY = Float.MIN_VALUE
        for (t in sorted) {
            if (lastY != Float.MIN_VALUE && abs(t.y - lastY) > 18f) lines.add("")
            lines.add(t.text.trim())
            lastY = t.y
        }
        return lines.joinToString("\n").trim()
    }

    /** Renders a page's handwriting and OCRs it (on-device, Latin-best). */
    private suspend fun recognizeHandwriting(
        page: com.nanote.app.data.db.PageEntity,
        content: PageContentDto
    ): String {
        if (content.strokes.isEmpty()) return ""
        if (!ocr.isAvailable()) return ""
        return runCatching {
            val targetWidth = 1400
            val scale = targetWidth / page.width.coerceAtLeast(1f)
            val w = targetWidth
            val h = (page.height * scale).toInt().coerceAtLeast(1)
            val picture = PagePainter.recordPagePicture(page, content, null) { null }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.drawPicture(picture, RectF(0f, 0f, w.toFloat(), h.toFloat()))
            val text = ocr.recognizeText(bmp)
            bmp.recycle()
            text ?: ""
        }.getOrDefault("")
    }

    // ------------------------------------------------------------------
    // PDF (stored notebook or imported file)
    // ------------------------------------------------------------------

    suspend fun fromPdfNotebook(
        notebookId: String,
        onProgress: suspend (done: Int, total: Int) -> Unit
    ): ExtractedDoc? = withContext(Dispatchers.IO) {
        val notebook = notebookById(notebookId) ?: return@withContext null
        val file = repo.pdfFileFor(notebook) ?: return@withContext null
        extractPdf(file, notebook.title, notebookId, onProgress)
    }

    suspend fun fromPdfFile(
        file: File,
        sourceName: String,
        onProgress: suspend (done: Int, total: Int) -> Unit = { _, _ -> }
    ): ExtractedDoc = extractPdf(file, sourceName, null, onProgress)

    private suspend fun extractPdf(
        file: File,
        sourceName: String,
        notebookId: String?,
        onProgress: suspend (done: Int, total: Int) -> Unit
    ): ExtractedDoc = withContext(Dispatchers.IO) {
        initPdfBox()
        PDDocument.load(file).use { doc ->
            val count = doc.numberOfPages.coerceAtMost(MAX_PAGES)
            val pages = ArrayList<Pair<Int, String>>()
            val stripper = PDFTextStripper()
            stripper.sortByPosition = true
            var emptyPages = 0
            for (i in 0 until count) {
                coroutineContext.ensureActive()
                stripper.startPage = i + 1
                stripper.endPage = i + 1
                var text = runCatching { stripper.getText(doc) }.getOrDefault("").trim()
                if (text.length < 25) {
                    emptyPages++
                    text = ""
                }
                pages.add((i + 1) to text)
                onProgress(i + 1, count)
            }
            val isScanned = count > 0 && emptyPages * 2 > count
            ExtractedDoc(pages, SourceKind.PDF, sourceName, isScanned, count, notebookId, file = file)
        }
    }

    /**
     * OCR pass for scanned PDFs (page by page, fully on-device). Returns the
     * number of pages that produced text.
     */
    suspend fun ocrScannedPdf(
        doc: ExtractedDoc,
        file: File,
        onProgress: suspend (done: Int, total: Int) -> Unit
    ): ExtractedDoc = withContext(Dispatchers.IO) {
        val out = ArrayList<Pair<Int, String>>()
        var recovered = 0
        doc.pages.forEachIndexed { i, (index, existing) ->
            coroutineContext.ensureActive()
            val text = if (existing.isBlank()) {
                // NOTE: the rendered bitmap belongs to PdfRenderManager's shared
                // LRU cache — never recycle it here.
                val bmp = pdfRender.renderPage(file, index - 1, 1200)
                val t = bmp?.let { b -> runCatching { ocr.recognizeText(b) }.getOrNull() }
                if (!t.isNullOrBlank()) recovered++
                t ?: ""
            } else existing
            out.add(index to text.trim())
            onProgress(i + 1, doc.pages.size)
        }
        doc.copy(pages = out, isScanned = recovered * 2 < out.size)
    }

    // ------------------------------------------------------------------
    // SAF-imported files (PDF / DOCX / PPTX / TXT)
    // ------------------------------------------------------------------

    suspend fun fromUri(
        uri: Uri,
        displayName: String?,
        onProgress: suspend (done: Int, total: Int) -> Unit
    ): ExtractedDoc? = withContext(Dispatchers.IO) {
        val name = displayName ?: noteStore.queryDisplayName(uri) ?: "Document"
        when {
            name.endsWith(".pdf", true) || guessMime(uri) == "application/pdf" -> {
                val tmp = File(context.cacheDir, "study_${System.currentTimeMillis()}.pdf")
                if (!noteStore.copyUriToFile(uri, tmp)) {
                    tmp.delete()
                    return@withContext null
                }
                try {
                    // Keep the local copy around in the doc: the optional OCR pass
                    // re-renders pages from it (the SAF stream can't be re-read
                    // once the picker is closed).
                    extractPdf(tmp, if (name.endsWith(".pdf", true)) name.dropLast(4) else name, null, onProgress)
                } catch (t: Throwable) {
                    tmp.delete()
                    throw t
                }
            }
            name.endsWith(".docx", true) || guessMime(uri)?.contains("wordprocessingml") == true -> {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val pages = extractDocx(input)
                    if (pages.isEmpty()) null else ExtractedDoc(pages, SourceKind.DOCX, name, false, pages.size)
                }
            }
            name.endsWith(".pptx", true) || guessMime(uri)?.contains("presentationml") == true -> {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val pages = extractPptx(input)
                    if (pages.isEmpty()) null else ExtractedDoc(pages, SourceKind.PPTX, name, false, pages.size)
                }
            }
            else -> {
                // Plain text
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText()
                }.getOrNull() ?: return@withContext null
                ExtractedDoc(chunkText(text), SourceKind.TXT, name, false, 1)
            }
        }
    }

    private fun guessMime(uri: Uri): String? = runCatching { context.contentResolver.getType(uri) }.getOrNull()

    // ------------------------------------------------------------------
    // OOXML (DOCX / PPTX) — zip + XML parsing, no extra dependencies
    // ------------------------------------------------------------------

    /** word/document.xml → paragraphs; Word headings are preserved with ":" */
    private fun extractDocx(input: InputStream): List<Pair<Int, String>> {
        val xml = zipEntry(input, "word/document.xml") ?: return emptyList()
        // v2.3.8: shared parser factory — some OEM XmlPull implementations
        // default to namespace processing and then report stripped tag names
        // ("p" instead of "w:p"), which broke the DOCX walker.
        val parser = newOOxmlParser()
        parser.setInput(xml.reader())
        val lines = ArrayList<String>()
        val para = StringBuilder()
        var inHeading = false
        var inCell = false
        var eventType = parser.eventType
        while (eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> when (parser.name) {
                    "w:p" -> { para.setLength(0); inHeading = false }
                    "w:pStyle" -> {
                        val v = parser.getAttributeValue(null, "w:val") ?: ""
                        if (v.startsWith("Heading", true) || v == "Title") inHeading = true
                    }
                    "w:tc" -> inCell = true
                    "w:t" -> para.append(parser.nextText())
                }
                org.xmlpull.v1.XmlPullParser.END_TAG -> when (parser.name) {
                    "w:tc" -> inCell = false
                    "w:p" -> {
                        val text = para.toString().trim()
                        if (text.isNotEmpty()) {
                            lines.add(if (inHeading) "$text:" else if (inCell) "• $text" else text)
                        } else if (!inCell) {
                            lines.add("")
                        }
                        inHeading = false
                    }
                }
            }
            eventType = parser.next()
        }
        return chunkLines(lines)
    }

    /** ppt/slides/slideN.xml → one page per slide (title first). */
    private fun extractPptx(input: InputStream): List<Pair<Int, String>> {
        val slides = HashMap<Int, StringBuilder>()
        ZipInputStream(input.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val m = Regex("^ppt/slides/slide(\\d+)\\.xml$").find(entry.name)
                if (m != null) {
                    val n = m.groupValues[1].toIntOrNull() ?: 0
                    val text = slides.getOrPut(n) { StringBuilder() }
                    // v2.3.8: same namespace-processing fix as the DOCX walker.
                    val parser = newOOxmlParser()
                    parser.setInput(zip.reader())
                    var inTitle = false
                    var para = StringBuilder()
                    var eventType = parser.eventType
                    while (eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                        when (eventType) {
                            org.xmlpull.v1.XmlPullParser.START_TAG -> when (parser.name) {
                                "p:ph" -> {
                                    val type = parser.getAttributeValue(null, "type") ?: ""
                                    if (type == "title" || type == "ctrTitle") inTitle = true
                                }
                                "a:p" -> para.setLength(0)
                                "a:t" -> para.append(parser.nextText())
                            }
                            org.xmlpull.v1.XmlPullParser.END_TAG -> when (parser.name) {
                                "a:p" -> {
                                    val t = para.toString().trim()
                                    if (t.isNotEmpty()) {
                                        if (inTitle) {
                                            text.insert(0, "$t:\n\n")
                                        } else {
                                            if (text.isNotEmpty()) text.append('\n')
                                            text.append(t)
                                        }
                                    }
                                    inTitle = false
                                }
                            }
                        }
                        eventType = parser.next()
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return slides.keys.sorted().mapNotNull { n ->
            val t = slides[n]?.toString()?.trim().orEmpty()
            if (t.isEmpty()) null else n to t
        }.take(MAX_PAGES)
    }

    private fun zipEntry(input: InputStream, name: String): InputStream? {
        // ZipInputStream can only go forward; wrap with re-openable bytes.
        val bytes = input.use { it.readBytes() }
        ZipInputStream(bytes.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == name) {
                    // v2.3.8: read the entry fully BEFORE use{} closes the zip —
                    // returning `zip` itself handed back an already-closed stream,
                    // so DOCX/PPTX parsing failed after the first page.
                    return ByteArrayInputStream(zip.readBytes())
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return null
    }

    /**
     * v2.3.8: XmlPullParser for OOXML parts with namespace processing
     * explicitly disabled — prefixed tags (w:p, a:t) must keep their names.
     * setFeature can throw on parsers that don't know the flag, hence runCatching.
     */
    private fun newOOxmlParser(): XmlPullParser =
        Xml.newPullParser().also {
            runCatching { it.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false) }
        }

    // ------------------------------------------------------------------
    // Pasted / selected text
    // ------------------------------------------------------------------

    fun fromPastedText(text: String, sourceName: String): ExtractedDoc =
        ExtractedDoc(chunkText(text), SourceKind.TEXT, sourceName, false, 1)

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private fun chunkLines(lines: List<String>): List<Pair<Int, String>> {
        val pages = ArrayList<Pair<Int, String>>()
        val buf = StringBuilder()
        var page = 1
        for (l in lines) {
            buf.appendLine(l)
            if (buf.length > PAGE_CHARS) {
                pages.add(page to buf.toString().trim())
                page++
                buf.setLength(0)
            }
        }
        if (buf.isNotBlank()) pages.add(page to buf.toString().trim())
        return pages
    }

    /** Chunks plain text into ~PAGE_CHARS pages on paragraph boundaries. */
    fun chunkText(text: String): List<Pair<Int, String>> {
        val paragraphs = text.split(Regex("\\n\\s*\\n"))
        val pages = ArrayList<Pair<Int, String>>()
        val buf = StringBuilder()
        var page = 1
        for (p in paragraphs) {
            val para = p.trim()
            if (para.isEmpty()) continue
            if (buf.isNotEmpty()) buf.append("\n\n")
            buf.append(para)
            if (buf.length > PAGE_CHARS) {
                pages.add(page to buf.toString())
                page++
                buf.setLength(0)
            }
        }
        if (buf.isNotBlank()) pages.add(page to buf.toString())
        return if (pages.isEmpty()) listOf(1 to "") else pages
    }

    companion object {
        private const val MAX_PAGES = 400
        private const val PAGE_CHARS = 3200
    }
}
