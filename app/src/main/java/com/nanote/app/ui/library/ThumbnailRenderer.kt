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
 * through the platform PdfRenderer. Results are LRU-cached by notebook id.
 */
@Singleton
class ThumbnailRenderer @Inject constructor(
    private val repo: LibraryRepository,
    private val noteStore: NoteStore,
    private val pdfRender: PdfRenderManager
) {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun cached(id: String): Bitmap? = cache.get(id)

    suspend fun thumbnail(nb: NotebookEntity, targetWidthPx: Int = 320): Bitmap? {
        cache.get(nb.id)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val bmp: Bitmap? = if (nb.kind == "PDF") {
                    val file = repo.pdfFileFor(nb) ?: return@runCatching null
                    pdfRender.renderPage(file, 0, targetWidthPx)
                } else {
                    val pages = repo.pages(nb.id)
                    val page = pages.firstOrNull() ?: return@runCatching null
                    val contents = noteStore.loadAll(nb.id, pages.map { it.id })
                    val content = contents[page.id] ?: PageContentDto.EMPTY
                    val scale = targetWidthPx / page.width.coerceAtLeast(1f)
                    val w = targetWidthPx
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val picture = PagePainter.recordPagePicture(page, content, null) { null }
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawPicture(picture, RectF(0f, 0f, w.toFloat(), h.toFloat()))
                    bitmap
                }
                bmp?.let { cache.put(nb.id, it) }
                bmp
            }.getOrNull()
        }
    }
}
