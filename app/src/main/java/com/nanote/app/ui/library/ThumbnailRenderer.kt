package com.nanote.app.ui.library

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.util.LruCache
import com.nanote.app.data.LibraryRepository
import com.nanote.app.data.NoteStore
import com.nanote.app.data.db.NotebookEntity
import com.nanote.app.domain.PageContentDto
import com.nanote.app.ink.PagePainter
import com.nanote.app.pdf.PdfRenderManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Renders small first-page previews (real thumbnails) for notebook cards.
 * NOTE pages render their template + ink via PagePainter; PDF pages render
 * through the platform PdfRenderer with the annotations drawn on top.
 * Results are LRU-cached by notebook id + update time so a notebook that was
 * edited gets a fresh thumbnail.
 */
@Singleton
class ThumbnailRenderer @Inject constructor(
    private val repo: LibraryRepository,
    private val noteStore: NoteStore,
    private val pdfRender: PdfRenderManager
) {
    private val cache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun key(nb: NotebookEntity) = "${nb.id}@${nb.updatedAt}"

    fun cached(nb: NotebookEntity): Bitmap? = cache.get(key(nb))

    suspend fun thumbnail(nb: NotebookEntity, targetWidthPx: Int = 480): Bitmap? {
        cache.get(key(nb))?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val pages = repo.pages(nb.id)
                val first = pages.firstOrNull()
                val bmp: Bitmap? = if (nb.kind == "PDF") {
                    val file = repo.pdfFileFor(nb) ?: return@runCatching null
                    val rendered = pdfRender.renderPage(file, 0, targetWidthPx) ?: return@runCatching null
                    // Stamp the annotations of the first PDF page on top — on a
                    // COPY: the rendered bitmap belongs to the shared PDF render
                    // cache and must stay clean for the editor.
                    val page = first?.takeIf { it.pdfPageIndex == 0 }
                        ?: pages.firstOrNull { it.pdfPageIndex == 0 }
                    if (page != null) {
                        val content = contentOf(nb.id, pages, page.id)
                        if (!content.isEmptyContent) {
                            val stamped = rendered.copy(rendered.config ?: Bitmap.Config.ARGB_8888, false)
                            val scale = stamped.width / page.width.coerceAtLeast(1f)
                            val c = Canvas(stamped)
                            c.save()
                            c.scale(scale, scale)
                            PagePainter.drawInkOnly(c, content, { null })
                            c.restore()
                            stamped
                        } else rendered
                    } else rendered
                } else {
                    val page = first ?: return@runCatching null
                    val content = contentOf(nb.id, pages, page.id)
                    val scale = targetWidthPx / page.width.coerceAtLeast(1f)
                    val w = targetWidthPx
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val picture = PagePainter.recordPagePicture(page, content, null) { null }
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawPicture(picture, RectF(0f, 0f, w.toFloat(), h.toFloat()))
                    bitmap
                }
                bmp?.let { cache.put(key(nb), it) }
                bmp
            }.getOrNull()
        }
    }

    private suspend fun contentOf(
        notebookId: String,
        pages: List<com.nanote.app.data.db.PageEntity>,
        pageId: String
    ): PageContentDto =
        noteStore.loadAll(notebookId, pages.map { it.id })[pageId] ?: PageContentDto.EMPTY
}
