package com.nanote.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.nanote.app.data.NoteStore
import com.nanote.app.data.db.PageEntity
import com.nanote.app.domain.PageContentDto
import com.nanote.app.ink.PagePainter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * High-level PDF operations for Nanote.
 *
 * Export strategy (chosen for maximum stability and quality):
 *  1. Imported PDFs keep their original vector content untouched; the ink
 *     layer is stamped on top as a transparent lossless image using PDFBox.
 *  2. Note notebooks are written as true vector PDFs using the platform
 *     PdfDocument engine.
 *  3. Rotated PDF pages fall back to a raster flatten (rare case).
 */
@Singleton
class PdfOps @Inject constructor(
    @ApplicationContext private val context: Context,
    private val noteStore: NoteStore,
    private val renderManager: PdfRenderManager
) {
    /**
     * v2.3.8: serializes every export — two overlapping exports (e.g. sharing
     * a multi-selection while another export is still running) used to
     * interleave their writes and could corrupt the output PDF.
     */
    private val exportMutex = Mutex()

    /** Returns page count and the point-size of every page of [file]. */
    suspend fun inspectPdf(file: File): Pair<Int, List<Pair<Float, Float>>> =
        withContext(Dispatchers.IO) {
            val count = renderManager.pageCount(file)
            val sizes = (0 until count).map { i -> renderManager.pageSize(file, i) }
                .map { (w, h) -> w.toFloat() to h.toFloat() }
            count to sizes
        }

    suspend fun exportNotebookPdf(
        notebookId: String,
        title: String,
        pages: List<PageEntity>,
        contents: Map<String, PageContentDto>,
        pdfPath: File?,
        outDir: File
    ): File = withContext(Dispatchers.IO) {
        exportMutex.withLock {
            outDir.mkdirs()
            val safe = title.replace(Regex("[^A-Za-z0-9 ._\\-\\u0600-\\u06FF]"), "_").ifBlank { "notebook" }
            // v2.3.8: never overwrite an existing export — pick a free name
            // (name.pdf, name-2.pdf, …) instead of clobbering the old file.
            var out = File(outDir, "$safe.pdf")
            var n = 2
            while (out.exists() && n < 99) {
                out = File(outDir, "$safe-$n.pdf")
                n++
            }
            // v2.3.8: write to a unique temp file and rename it into place at
            // the very end — a crash or cancel mid-export can never leave a
            // truncated PDF under the final name.
            val tmp = File(outDir, "tmp-export-${System.nanoTime()}.pdf")
            try {
                if (pdfPath != null && pdfPath.exists()) {
                    exportAnnotatedPdf(notebookId, pdfPath, pages, contents, tmp)
                } else {
                    val doc = PdfDocument()
                    try {
                        pages.forEachIndexed { i, page ->
                            val content = contents[page.id] ?: PageContentDto.EMPTY
                            val info = PdfDocument.PageInfo.Builder(
                                page.width.toInt().coerceAtLeast(50),
                                page.height.toInt().coerceAtLeast(50),
                                i + 1
                            ).create()
                            val p = doc.startPage(info)
                            // The platform PDF canvas is a software recorder: highlighters are
                            // flattened as a flat translucent region (no page base to tint).
                            PagePainter.drawPageContent(
                                p.canvas, page, content,
                                imageLoader = { rel -> noteStore.decodeImage(notebookId, rel) },
                                base = null
                            )
                            doc.finishPage(p)
                        }
                        // v2.3.8: fsync before the rename so the published file
                        // is fully flushed to disk.
                        FileOutputStream(tmp).use { os ->
                            doc.writeTo(os)
                            os.fd.sync()
                        }
                    } finally {
                        doc.close()
                    }
                }
                // v2.3.8: atomic publish — rename, falling back to a copy when
                // the two paths sit on different filesystems.
                if (!tmp.renameTo(out)) {
                    tmp.copyTo(out, overwrite = true)
                    tmp.delete()
                }
                out
            } catch (t: Throwable) {
                // v2.3.8: never leave temp garbage behind on a failed export.
                tmp.delete()
                throw t
            }
        }
    }

    suspend fun exportPagePng(
        notebookId: String,
        page: PageEntity,
        content: PageContentDto,
        pdfPath: File?,
        outDir: File,
        pageNumber: Int
    ): File = withContext(Dispatchers.IO) {
        outDir.mkdirs()
        val scale = 2f
        val w = (page.width * scale).toInt().coerceAtLeast(1)
        val h = (page.height * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        canvas.scale(scale, scale)

        if (page.pdfPageIndex >= 0 && pdfPath != null && pdfPath.exists()) {
            val pbmp = renderManager.renderPage(pdfPath, page.pdfPageIndex, w)
            if (pbmp != null) {
                val paint = Paint().apply { isFilterBitmap = true }
                canvas.drawBitmap(pbmp, null, RectF(0f, 0f, page.width, page.height), paint)
            }
            PagePainter.drawInkOnly(
                canvas, content,
                imageLoader = { rel -> noteStore.decodeImage(notebookId, rel) },
                base = PagePainter.pageBase(page, pbmp, content.images) { rel ->
                    noteStore.decodeImage(notebookId, rel)
                }
            )
        } else {
            PagePainter.drawPageContent(
                canvas, page, content,
                imageLoader = { rel -> noteStore.decodeImage(notebookId, rel) }
            )
        }

        val out = File(outDir, "page_$pageNumber.png")
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        out
    }

    // ---- annotated export ----

    private suspend fun exportAnnotatedPdf(
        notebookId: String,
        pdfFile: File,
        pages: List<PageEntity>,
        contents: Map<String, PageContentDto>,
        out: File
    ) {
        PDDocument.load(pdfFile).use { doc ->
            val validIdx = pages.map { it.pdfPageIndex }.filter { it >= 0 }
            val hasRotation = validIdx.any { idx ->
                runCatching { doc.getPage(idx).rotation != 0 }.getOrDefault(true)
            }
            // Pages appended after the import (pdfPageIndex < 0) can't be stamped
            // onto the original document — fall back to the raster path which
            // renders them as fresh pages with the ink layer.
            val hasAppended = pages.any { it.pdfPageIndex < 0 }
            if (hasRotation || hasAppended) {
                exportAnnotatedPdfRaster(notebookId, pdfFile, pages, contents, out)
                return
            }
            pages.forEach { pg ->
                val idx = pg.pdfPageIndex
                if (idx < 0 || idx >= doc.numberOfPages) return@forEach
                val content = contents[pg.id] ?: PageContentDto.EMPTY
                if (content.isEmptyContent) return@forEach
                val page = doc.getPage(idx)
                val media = page.mediaBox
                val crop = page.cropBox
                // The ink layer was captured against the crop box (what the user
                // saw), so stamp inside it — not stretched over the media box.
                val wPt = crop.width
                val hPt = crop.height
                val offX = crop.lowerLeftX - media.lowerLeftX
                val offY = crop.lowerLeftY - media.lowerLeftY

                val scale = 2f
                val w = (wPt * scale).toInt().coerceAtLeast(1)
                val h = (hPt * scale).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.scale(scale, scale)
                PagePainter.drawInkOnly(
                    canvas, content, imageLoader = { rel -> noteStore.decodeImage(notebookId, rel) }
                )

                val img = LosslessFactory.createFromImage(doc, bmp)
                PDPageContentStream(
                    doc, doc.getPage(idx),
                    PDPageContentStream.AppendMode.APPEND, true, true
                ).use { cs ->
                    cs.drawImage(img, offX, offY, wPt, hPt)
                }
                bmp.recycle()
            }
            out.outputStream().use { os -> doc.save(os) }
        }
    }

    private suspend fun exportAnnotatedPdfRaster(
        notebookId: String,
        pdfFile: File,
        pages: List<PageEntity>,
        contents: Map<String, PageContentDto>,
        out: File
    ) {
        val doc = PdfDocument()
        try {
            pages.forEachIndexed { i, pg ->
                val idx = pg.pdfPageIndex
                val scale = 2f
                val widthPt = pg.width.toInt().coerceAtLeast(50)
                val heightPt = pg.height.toInt().coerceAtLeast(50)
                val info = PdfDocument.PageInfo.Builder(widthPt, heightPt, i + 1).create()
                val p = doc.startPage(info)
                if (idx >= 0) {
                    val targetW = (widthPt * scale).toInt()
                    val bmp = renderManager.renderPage(pdfFile, idx, targetW)
                    if (bmp != null) {
                        val paint = Paint().apply { isFilterBitmap = true }
                        p.canvas.drawBitmap(bmp, null, RectF(0f, 0f, widthPt.toFloat(), heightPt.toFloat()), paint)
                    }
                }
                PagePainter.drawInkOnly(
                    p.canvas,
                    contents[pg.id] ?: PageContentDto.EMPTY,
                    imageLoader = { rel -> noteStore.decodeImage(notebookId, rel) },
                    base = null
                )
                doc.finishPage(p)
            }
            out.outputStream().use { os -> doc.writeTo(os) }
        } finally {
            doc.close()
        }
    }
}
