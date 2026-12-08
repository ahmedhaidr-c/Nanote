package com.nanote.app.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Renders PDF pages using the platform engine (android.graphics.pdf.PdfRenderer).
 *
 * PdfRenderer is the most stable rendering engine available on Android:
 * it is maintained by Google as part of the platform, handles all
 * spec-compliant PDFs and never adds a native dependency to the APK.
 *
 * All calls are serialized through a mutex because a PdfRenderer instance
 * allows only one open page at a time and is not thread-safe.
 */
@Singleton
class PdfRenderManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var renderer: PdfRenderer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var openPath: String? = null
    private val mutex = Mutex()

    private val cache = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** Opens (or reuses) a renderer bound to [file]. */
    suspend fun open(file: File) {
        mutex.withLock { ensureOpenLocked(file) }
    }

    suspend fun close() {
        mutex.withLock { closeLocked() }
    }

    suspend fun pageCount(file: File): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            val temporary = openPath != file.absolutePath
            try {
                ensureOpenLocked(file)
                renderer?.pageCount ?: 0
            } finally {
                if (temporary) closeLocked()
            }
        }
    }

    /** Returns (width, height) in PDF points for the given page index. */
    suspend fun pageSize(file: File, index: Int): Pair<Int, Int> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val temporary = openPath != file.absolutePath
            try {
                ensureOpenLocked(file)
                val r = renderer ?: return@withLock 0 to 0
                r.openPage(index).use { page -> page.width to page.height }
            } finally {
                if (temporary) closeLocked()
            }
        }
    }

    /** Renders a page into a bitmap of [targetWidthPx] pixels wide. */
    suspend fun renderPage(file: File, index: Int, targetWidthPx: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val key = "${file.absolutePath}#$index@$targetWidthPx"
                // The cached bitmap is SHARED with every caller — never recycle
                // it outside this class. Skip (and evict) entries that some
                // caller recycled anyway.
                cache.get(key)?.let { hit ->
                    if (!hit.isRecycled) return@withLock hit else cache.remove(key)
                }
                val temporary = openPath != file.absolutePath
                try {
                    // Bind the renderer to the requested file (thumbnails are
                    // rendered without a prior open() call).
                    ensureOpenLocked(file)
                    val r = renderer ?: return@withLock null
                    r.openPage(index).use { page ->
                        val scale = targetWidthPx.toFloat() / page.width.coerceAtLeast(1)
                        val w = (page.width * scale).toInt().coerceAtLeast(1)
                        val h = (page.height * scale).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            bmp.eraseColor(Color.WHITE)
                            page.render(
                                bmp,
                                null,
                                Matrix().apply { setScale(scale, scale) },
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                            )
                            cache.put(key, bmp)
                            bmp
                        } catch (t: Throwable) {
                            bmp.recycle()
                            throw t
                        }
                    }
                } catch (c: kotlinx.coroutines.CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    null
                } finally {
                    if (temporary) closeLocked()
                }
            }
        }

    private fun ensureOpenLocked(file: File) {
        if (renderer != null && openPath == file.absolutePath) return
        closeLocked()
        val descriptor = ParcelFileDescriptor.open(
            file, ParcelFileDescriptor.MODE_READ_ONLY
        )
        pfd = descriptor
        renderer = PdfRenderer(descriptor)
        openPath = file.absolutePath
    }

    private fun closeLocked() {
        runCatching { renderer?.close() }
        runCatching { pfd?.close() }
        renderer = null
        pfd = null
        openPath = null
        // The bitmap cache is keyed by file path + page + width, so it stays
        // valid across renderer re-opens (no eviction needed).
    }
}
