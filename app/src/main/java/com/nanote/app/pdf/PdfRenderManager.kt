package com.nanote.app.pdf

import android.content.Context
import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.nanote.app.diagnostics.CrashReporter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

/**
 * Renders PDF pages on a two-engine plan:
 *
 *  1. The PLATFORM engine (android.graphics.pdf.PdfRenderer — pdfium): fast,
 *     but it is NATIVE code. A malformed scanned lecture can make pdfium take
 *     a SIGSEGV and NO try/catch on Earth can stop that — the process dies
 *     instantly, every time that same file/page is touched (open, paging, or
 *     even its thumbnail on the library screen). Every pdfium call is
 *     therefore bracketed with a persistent "render ledger"
 *     (see [CrashReporter]): if the app dies inside native code, the next
 *     launch learns the exact file and permanently quarantines it.
 *
 *  2. The FALLBACK engine (PDFBox, pure Java): cannot kill the process —
 *     every failure mode is a catchable Java exception. Quarantined files
 *     (and files that failed pdfium twice in Java) are rendered here, slower
 *     but unkillable.
 *
 * All calls are serialized through a mutex because a PdfRenderer instance
 * allows only one open page at a time and is not thread-safe.
 */
@Singleton
class PdfRenderManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val diagnostics: CrashReporter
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

    /** Java-level failure counts per file path (native deaths are handled by
     *  the ledger; these are ordinary exceptions like a corrupt page object). */
    private val javaFailures = HashMap<String, Int>()

    private fun isUnsafe(file: File): Boolean =
        diagnostics.isPdfiumUnsafe(file.absolutePath)

    private fun noteJavaFailure(file: File) {
        val n = (javaFailures[file.absolutePath] ?: 0) + 1
        javaFailures[file.absolutePath] = n
        if (n >= 2) diagnostics.quarantineFromPdfium(file.absolutePath)
    }

    /**
     * Opens (or reuses) a renderer bound to [file]. Never throws: a corrupt or
     * password-protected PDF degrades to blank pages instead of crashing the
     * editor. Files already quarantined never touch the platform engine at
     * all — there is nothing to pre-open for the fallback path.
     */
    suspend fun open(file: File) {
        // v2.3.8: hop to IO before taking the lock — open() is often called
        // from the main thread and the renderer open does disk/native work.
        withContext(Dispatchers.IO) {
            if (isUnsafe(file)) return@withContext
            mutex.withLock {
                diagnostics.markRenderStart(file, -1, "open")
                try {
                    runCatching { ensureOpenLocked(file) }
                } finally {
                    diagnostics.markRenderEnd()
                }
            }
        }
    }

    /**
     * Closes the renderer — WITHOUT EVER BLOCKING ON A BUSY RENDER. The
     * editor's onCleared runs this on the MAIN thread; behind up to 8 queued
     * renders the old blocking close() froze the main thread for seconds →
     * ANR → the system killed the app right after the user left a document.
     * If a render is in flight we simply skip: the next open() rebinds the
     * renderer, and onTrimMemory closes it in the background when the app hides.
     */
    suspend fun close() {
        if (!mutex.tryLock()) return
        try {
            // v2.3.8: do the actual close off the main thread — closing the
            // renderer/pfd is blocking native work and onCleared still calls
            // this from Main.
            withContext(Dispatchers.IO) { closeLocked() }
        } finally {
            mutex.unlock()
        }
    }

    /** Page count. Never throws — a file pdfium cannot even open in Java is
     *  counted through the fallback engine (worst case: 0 = "not a PDF"). */
    suspend fun pageCount(file: File): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isUnsafe(file)) return@withLock pdfboxPageCount(file)
            val temporary = openPath != file.absolutePath
            diagnostics.markRenderStart(file, -1, "count")
            try {
                val opened = runCatching { ensureOpenLocked(file) }.isSuccess
                if (opened) renderer?.pageCount ?: pdfboxPageCount(file)
                else pdfboxPageCount(file)
            } finally {
                diagnostics.markRenderEnd()
                if (temporary) closeLocked()
            }
        }
    }

    /** Returns (width, height) in PDF points for the given page index. Never throws. */
    suspend fun pageSize(file: File, index: Int): Pair<Int, Int> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isUnsafe(file)) return@withLock pdfboxPageSize(file, index)
            val temporary = openPath != file.absolutePath
            diagnostics.markRenderStart(file, index, "size")
            try {
                val opened = runCatching { ensureOpenLocked(file) }.isSuccess
                if (!opened) return@withLock pdfboxPageSize(file, index)
                val r = renderer ?: return@withLock 0 to 0
                r.openPage(index).use { page -> page.width to page.height }
            } finally {
                diagnostics.markRenderEnd()
                if (temporary) closeLocked()
            }
        }
    }

    /**
     * Renders a page into a bitmap of [targetWidthPx] pixels wide
     * (area-capped). Quarantined files render through the pure-Java fallback
     * engine; everything else through the fast platform engine, with an
     * immediate one-shot fallback if pdfium fails the file in Java.
     */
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
                if (isUnsafe(file)) {
                    renderPdfboxLocked(file, index, targetWidthPx)?.let { bmp ->
                        cache.put(key, bmp)
                        bmp
                    }
                } else {
                    renderPlatformLocked(file, index, targetWidthPx, key)
                }
            }
        }

    /** Frees every cached page bitmap and closes the renderer (memory pressure / UI hidden). */
    suspend fun trim() {
        cache.evictAll()
        close()
    }

    // ---- platform engine (pdfium, native) ------------------------------------

    private fun renderPlatformLocked(
        file: File,
        index: Int,
        targetWidthPx: Int,
        key: String
    ): Bitmap? {
        val temporary = openPath != file.absolutePath
        diagnostics.markRenderStart(file, index, "render")
        // try/catch/finally is the RETURN expression here — a block-bodied
        // function has no implicit last-expression return (only lambdas do),
        // and v2.3.2's first push shipped exactly that mistake, killing CI.
        return try {
            // Bind the renderer to the requested file (thumbnails are
            // rendered without a prior open() call).
            ensureOpenLocked(file)
            val r = renderer ?: return null
            r.openPage(index).use { page ->
                val pageW = page.width.coerceAtLeast(1)
                val pageH = page.height.coerceAtLeast(1)
                // Safety net for every caller: shrink the scale until the
                // ALLOCATED area fits the device budget, whatever the page's
                // declared size or the requested width.
                // v2.3.8: only guard against division by zero — the old
                // [0.2, 8] clamp silently mis-sized exotic page geometries;
                // the hard area ceiling below is the real bound.
                val aspect = (pageH.toFloat() / pageW).coerceAtLeast(0.001f)
                val maxWByArea = sqrt(maxAreaPx / aspect).toInt().coerceAtLeast(320)
                val scale = targetWidthPx.coerceAtMost(maxWByArea).toFloat() / pageW
                val w = (pageW * scale).toInt().coerceAtLeast(1)
                var h = (pageH * scale).toInt().coerceAtLeast(1)
                // v2.3.8: hard ceiling — never allocate more than maxAreaPx
                // pixels no matter what the declared page geometry is.
                if (w.toLong() * h.toLong() > maxAreaPx) {
                    h = (maxAreaPx / w.coerceAtLeast(1)).coerceAtLeast(1)
                }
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
            // The platform engine refused this file in JAVA (corrupt object,
            // unsupported feature…). Clear the ledger marker first, then let
            // the pure-Java engine try — and remember the failure so two Java
            // strikes permanently move this file off pdfium.
            diagnostics.markRenderEnd()
            diagnostics.crumb(
                "platform render failed (${t.javaClass.simpleName}): ${file.name}#$index"
            )
            noteJavaFailure(file)
            renderPdfboxLocked(file, index, targetWidthPx)?.let { bmp ->
                cache.put(key, bmp)
                bmp
            }
        } finally {
            diagnostics.markRenderEnd()
            if (temporary) closeLocked()
        }
    }

    // ---- fallback engine (PDFBox, pure Java — unkillable) ---------------------

    private fun renderPdfboxLocked(file: File, index: Int, targetWidthPx: Int): Bitmap? =
        runCatching {
            PDDocument.load(file).use { doc ->
                if (index < 0 || index >= doc.numberOfPages) return@runCatching null
                val box = doc.getPage(index).cropBox
                val wPt = box.width.coerceIn(1f, 20000f)
                val hPt = box.height.coerceIn(1f, 20000f)
                // v2.3.8: only guard against division by zero (see renderPlatformLocked).
                val aspect = (hPt / wPt).coerceAtLeast(0.001f)
                val maxWByArea = sqrt(maxAreaPx / aspect).toInt().coerceAtLeast(320)
                val targetW = targetWidthPx.coerceIn(320, maxWByArea)
                val scale = (targetW / wPt).coerceIn(0.05f, 8f)
                com.tom_roush.pdfbox.rendering.PDFRenderer(doc).renderImage(index, scale)
            }
        }.onFailure {
            diagnostics.crumb(
                "fallback render failed (${it.javaClass.simpleName}): ${file.name}#$index"
            )
        }.getOrNull()

    private fun pdfboxPageCount(file: File): Int = runCatching {
        PDDocument.load(file).use { it.numberOfPages }
    }.getOrDefault(0)

    private fun pdfboxPageSize(file: File, index: Int): Pair<Int, Int> = runCatching {
        PDDocument.load(file).use { doc ->
            if (index < 0 || index >= doc.numberOfPages) return@runCatching 0 to 0
            val b = doc.getPage(index).cropBox
            b.width.toInt().coerceAtLeast(1) to b.height.toInt().coerceAtLeast(1)
        }
    }.getOrDefault(0 to 0)

    // ---- shared plumbing -------------------------------------------------------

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
