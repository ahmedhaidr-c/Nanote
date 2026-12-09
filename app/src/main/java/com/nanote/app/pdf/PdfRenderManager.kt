package com.nanote.app.pdf

import android.content.Context
import android.app.ActivityManager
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

    private val cache = object : LruCache<String, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /**
     * Hard ceiling on ONE rendered page's pixel area. A fixed width cap alone
     * was not enough: scanned lectures commonly declare huge page sizes in
     * POINTS, so a "2400 px wide" render still meant 2400×3400 ≈ 32 MB per
     * page — eight of those (the visible set) OOM-killed the app on open.
     * The ceiling scales with the device's per-app heap (memoryClass).
     */
    private val maxAreaPx: Int

    init {
        val am = context.getSystemService(ActivityManager::class.java)
        val memClassMb = am?.memoryClass ?: 128
        val large = am?.isLowRamDevice == false && memClassMb >= 256
        maxAreaPx = when {
            large -> 8_000_000    // ≈ 32 MB ARGB_8888 per page
            memClassMb >= 160 -> 5_000_000    // ≈ 20 MB
            else -> 3_000_000    // ≈ 12 MB — low-RAM devices
        }
    }

    /** Bitmap cache size also scales with the heap instead of a flat 64 MB. */
    private fun cacheBytes(): Int {
        val am = context.getSystemService(ActivityManager::class.java)
        val memClassMb = am?.memoryClass ?: 128
        return when {
            memClassMb >= 256 -> 64 * 1024 * 1024
            memClassMb >= 160 -> 48 * 1024 * 1024
            else -> 24 * 1024 * 1024
        }
    }

    /** The per-page pixel-area ceiling callers should plan around. */
    val pageAreaBudgetPx: Int get() = maxAreaPx

    /**
     * Opens (or reuses) a renderer bound to [file]. Never throws: a corrupt or
     * password-protected PDF degrades to blank pages instead of crashing the
     * editor, which calls this unguarded inside its notebook collector (an
     * escaping IOException/SecurityException used to kill the whole app on
     * open — every file, every time, until v2.3.1).
     */
    suspend fun open(file: File) {
        mutex.withLock { runCatching { ensureOpenLocked(file) } }
    }

    /**
     * Closes the renderer — WITHOUT EVER WAITING. The editor's onCleared runs
     * this synchronously on the MAIN thread; behind up to 8 queued renders the
     * old blocking close() froze the main thread for seconds → ANR → the
     * system killed the app right after the user left a document. If a render
     * is in flight we simply skip: the next open() rebinds the renderer, and
     * onTrimMemory closes it in the background when the app hides.
     */
    suspend fun close() {
        if (!mutex.tryLock()) return
        try {
            closeLocked()
        } finally {
            mutex.unlock()
        }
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

    /** Renders a page into a bitmap of [targetWidthPx] pixels wide (area-capped). */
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
                        val pageW = page.width.coerceAtLeast(1)
                        val pageH = page.height.coerceAtLeast(1)
                        // Safety net for every caller: shrink the scale until the
                        // ALLOCATED area fits the device budget, whatever the
                        // page's declared size or the requested width.
                        val aspect = (pageH.toFloat() / pageW).coerceIn(0.2f, 8f)
                        val maxWByArea = kotlin.math.sqrt(maxAreaPx / aspect).toInt().coerceAtLeast(320)
                        val scale = targetWidthPx.coerceAtMost(maxWByArea).toFloat() / pageW
                        val w = (pageW * scale).toInt().coerceAtLeast(1)
                        val h = (pageH * scale).toInt().coerceAtLeast(1)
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

    /** Frees every cached page bitmap and closes the renderer (memory pressure / UI hidden). */
    suspend fun trim() {
        cache.evictAll()
        close()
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
