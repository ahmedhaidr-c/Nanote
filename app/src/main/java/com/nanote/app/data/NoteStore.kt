package com.nanote.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.core.database.getStringOrNull
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores notebook page content as JSON files on disk:
 *   files/notes/{notebookId}/{pageId}.json
 *   files/notes/{notebookId}/images/{uuid}.{ext}
 *   files/pdfs/{uuid}.pdf
 */
@Singleton
class NoteStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        /** Longest side kept for imported images (larger photos are re-encoded). */
        const val IMPORT_MAX_DIM = 2048
        /** Imported files heavier than this are re-encoded even when small in pixels. */
        const val IMPORT_MAX_BYTES = 1_800_000L
        /** JPEG quality used when re-encoding imported photos. */
        const val IMPORT_JPEG_QUALITY = 85
        /** Images pre-decoded into the LRU when the EDITOR opens a notebook. */
        const val IMAGE_WARM_LIMIT = 12
        /** Display decode never exceeds this on the longest side (a 1600 px
         *  bitmap is 38% smaller than 2048 and still razor-sharp on tablets). */
        const val DISPLAY_MAX_DIM = 1600
    }

    // Defaults are not written to keep page files compact; the decoder fills
    // them back in (and ignores unknown keys from newer versions).
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    private val ioMutex = Mutex()

    private val imageCache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun newId(): String = UUID.randomUUID().toString()

    private val notesRoot: File get() = File(context.filesDir, "notes")
    fun notebookDir(notebookId: String): File = File(notesRoot, notebookId)
    fun pageFile(notebookId: String, pageId: String): File =
        File(notebookDir(notebookId), "$pageId.json")

    fun pdfFile(relativePath: String): File = File(context.filesDir, relativePath)

    // ---- page content ----

    suspend fun loadAll(notebookId: String, pageIds: List<String>): Map<String, com.nanote.app.domain.PageContentDto> =
        withContext(Dispatchers.IO) {
            val map = ioMutex.withLock {
                pageIds.associateWith { pid -> readPageLocked(notebookId, pid) }
            }
            // NOTE (v2.3.1): this used to warm-decode up to 16 images here. But
            // loadAll was ALSO called by the LIBRARY thumbnail for every
            // notebook card — the warm-up made an idle library screen decode
            // dozens of ~12 MB bitmaps in a burst (GC storm → OOM kill "after
            // a while"). The thumbnail path now reads ONE page via loadPage()
            // and never warms; the remaining loadAll callers are one-shot user
            // actions (open editor / export PDF / learning extraction), so
            // warming here is bounded (IMAGE_WARM_LIMIT), off the main thread,
            // and uses the SAME default budget every display path requests —
            // the first canvas frames find cached bitmaps instead of decoding
            // synchronously on the UI thread.
            runCatching {
                val images = map.values.asSequence()
                    .flatMap { c -> c.images.asSequence() }
                    .take(IMAGE_WARM_LIMIT)
                    .toList()
                if (images.isNotEmpty()) warmImages(notebookId, images)
            }
            map
        }

    /** Loads a single page (thumbnail path — no reason to read a whole notebook). */
    suspend fun loadPage(notebookId: String, pageId: String): com.nanote.app.domain.PageContentDto =
        withContext(Dispatchers.IO) {
            ioMutex.withLock { readPageLocked(notebookId, pageId) }
        }

    /**
     * Pre-decodes a page's images into the LRU with the SAME default budget
     * every display path (canvas, thumbnail, PDF overlay) requests later, so
     * the first frame finds the bitmaps in the cache instead of decoding
     * synchronously on the UI thread.
     *
     * IMPORTANT: the decode budget is part of the cache key. All display
     * callers use the default [DISPLAY_MAX_DIM], so warming must too — a
     * differently-budgeted decode would insert an entry the canvas never hits.
     */
    suspend fun warmImages(
        notebookId: String,
        images: List<com.nanote.app.domain.ImageDto>,
        limit: Int = IMAGE_WARM_LIMIT
    ) = withContext(Dispatchers.IO) {
        runCatching {
            images.asSequence().take(limit.coerceAtLeast(0)).forEach { img ->
                decodeImage(notebookId, img.path)
            }
        }
    }

    /**
     * Writes every changed page atomically (temp file + rename) and returns
     * the ids that FAILED to save (disk full / IO error). Callers should keep
     * failed ids marked dirty so the next autosave tick retries them.
     */
    suspend fun saveAll(notebookId: String, contents: Map<String, com.nanote.app.domain.PageContentDto>): Set<String> =
        withContext(Dispatchers.IO) {
            val failed = HashSet<String>()
            ioMutex.withLock {
                contents.forEach { (pid, c) ->
                    val f = pageFile(notebookId, pid)
                    // v2.3.8: a page whose file failed to decode keeps its
                    // (empty) placeholder out of the autosave — the next tick
                    // would otherwise write a fresh EMPTY page over the id and
                    // the ink would only live on in the .corrupt backup. As soon
                    // as the user inks on the page (content != EMPTY) the file
                    // is written again, as a brand-new page.
                    if (c == com.nanote.app.domain.PageContentDto.EMPTY &&
                        corruptPages.contains("$notebookId/$pid")
                    ) {
                        return@forEach
                    }
                    runCatching {
                        f.parentFile?.mkdirs()
                        // Atomic write: never leave a truncated file behind when
                        // the process dies mid-write (autosave runs every ~700ms).
                        val tmp = File(f.parentFile, f.name + ".tmp")
                        tmp.writeText(json.encodeToString(com.nanote.app.domain.PageContentDto.serializer(), c))
                        if (!tmp.renameTo(f)) {
                            f.delete()
                            if (!tmp.renameTo(f)) throw java.io.IOException("rename failed for $pid")
                        }
                    }.onFailure { failed.add(pid) }
                }
            }
            failed
        }

    /** Pages whose stored file failed to decode (v2.3.8 — see saveAll). */
    private val corruptPages: MutableSet<String> =
        java.util.concurrent.ConcurrentHashMap.newKeySet()

    private fun readPageLocked(notebookId: String, pageId: String): com.nanote.app.domain.PageContentDto {
        val f = pageFile(notebookId, pageId)
        if (!f.exists()) return com.nanote.app.domain.PageContentDto.EMPTY
        return runCatching {
            json.decodeFromString(com.nanote.app.domain.PageContentDto.serializer(), f.readText())
        }.getOrElse {
            // Keep the damaged file for recovery instead of silently mapping it
            // to an empty page (the next save would overwrite the ink forever).
            corruptPages.add("$notebookId/$pageId")
            val backup = File(f.parentFile, f.name + ".corrupt")
            runCatching { if (!backup.exists()) f.renameTo(backup) }
            com.nanote.app.domain.PageContentDto.EMPTY
        }
    }

    suspend fun deleteNotebook(notebookId: String) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            notebookDir(notebookId).deleteRecursively()
        }
    }

    suspend fun copyNotebook(srcId: String, dstId: String, pageIdMap: Map<String, String>) =
        withContext(Dispatchers.IO) {
            ioMutex.withLock {
                val src = notebookDir(srcId)
                val dst = notebookDir(dstId)
                if (src.exists()) src.copyRecursively(dst, overwrite = true)
                pageIdMap.forEach { (old, new) ->
                    val of = File(dst, "$old.json")
                    val nf = File(dst, "$new.json")
                    if (of.exists()) of.renameTo(nf)
                }
            }
        }

    // ---- images ----

    fun imageFile(notebookId: String, relativePath: String): File =
        File(notebookDir(notebookId), relativePath)

    /**
     * v2.3.8: copies an image file from one notebook's store into another's
     * and returns the new notebook-relative path (null when the source is
     * missing or the copy fails — the caller keeps the original path then).
     * Used by cross-notebook paste: image paths are notebook-relative, so a
     * pasted image in another notebook could never render without this.
     */
    fun copyImageTo(fromNotebookId: String, toNotebookId: String, relativePath: String): String? =
        runCatching {
            val src = imageFile(fromNotebookId, relativePath)
            if (!src.exists() || !src.isFile) return null
            val ext = src.extension.ifBlank { "png" }
            val name = "${newId()}.$ext"
            val out = imageFile(toNotebookId, "images/$name")
            out.parentFile?.mkdirs()
            src.copyTo(out, overwrite = false)
            "images/$name"
        }.getOrNull()

    /**
     * Largest power-of-two sample size that keeps the decoded longest side
     * at or below [maxDim] (the previous "half is still big enough" loop
     * decoded 4000 px photos at full size — 48 MB each — and OOM-crashed the
     * editor both when the image was added and on every later open).
     */
    private fun sampleSizeFor(longest: Int, maxDim: Int): Int {
        var sample = 1
        var l = longest.coerceAtLeast(1)
        while (l > maxDim) {
            sample *= 2
            l /= 2
        }
        return sample
    }

    /**
     * Decodes an image for display. The decoded bitmap never exceeds [maxDim]
     * pixels on its longest side, so a page full of camera photos can no
     * longer allocate hundreds of megabytes (the original file is kept
     * intact — this only bounds the memory used while drawing).
     */
    fun decodeImage(notebookId: String, relativePath: String, maxDim: Int = DISPLAY_MAX_DIM): Bitmap? {
        // The budget is part of the key: a 1600 px decode and a 512 px decode
        // of the same file are different entries (mixing them silently served
        // oversized bitmaps to small placements).
        val key = "$notebookId/$relativePath@$maxDim"
        imageCache.get(key)?.let { return it }
        val f = imageFile(notebookId, relativePath)
        if (!f.exists()) return null
        val bmp = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            val sample = sampleSizeFor(maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1), maxDim)
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull() ?: return null
        imageCache.put(key, bmp)
        return bmp
    }

    /** Frees every cached display bitmap (called on system memory pressure). */
    fun trim() = imageCache.evictAll()

    /** Downsampled decode for editors (crop dialog), never cached. */
    fun decodeImageSampled(notebookId: String, relativePath: String, maxDim: Int): Bitmap? {
        val f = imageFile(notebookId, relativePath)
        if (!f.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            val sample = sampleSizeFor(maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1), maxDim)
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }

    /**
     * Copies a picked image into the notebook and returns (relativePath, [w, h])
     * of the STORED image. Camera photos are routinely 12–50 MP; stored raw they
     * decoded to 48–200 MB bitmaps and OOM-crashed the editor. Anything larger
     * than [IMPORT_MAX_DIM] on its longest side (or heavier than
     * [IMPORT_MAX_BYTES]) is re-encoded as a bounded JPEG; small images are
     * kept byte-for-byte so PNG transparency survives.
     */
    suspend fun importImage(notebookId: String, uri: Uri): Pair<String, IntArray>? =
        withContext(Dispatchers.IO) {
            runCatching {
                val ext = when (context.contentResolver.getType(uri)) {
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    "image/gif" -> "gif"
                    else -> "jpg"
                }
                val name = "${UUID.randomUUID()}.$ext"
                val out = imageFile(notebookId, "images/$name")
                out.parentFile?.mkdirs()
                context.contentResolver.openInputStream(uri)?.use { input ->
                    out.outputStream().use { input.copyTo(it) }
                } ?: return@withContext null
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(out.absolutePath, opts)
                if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                    out.delete() // not a decodable image — don't leak the copy
                    return@withContext null
                }
                var rel = "images/$name"
                var dims = intArrayOf(opts.outWidth, opts.outHeight)
                val longest = maxOf(opts.outWidth, opts.outHeight)
                if (longest > IMPORT_MAX_DIM || out.length() > IMPORT_MAX_BYTES) {
                    val sample = sampleSizeFor(longest, IMPORT_MAX_DIM)
                    val bmp = BitmapFactory.decodeFile(
                        out.absolutePath,
                        BitmapFactory.Options().apply { inSampleSize = sample }
                    )
                    if (bmp != null) {
                        val jpgName = "${UUID.randomUUID()}.jpg"
                        val jpg = imageFile(notebookId, "images/$jpgName")
                        runCatching {
                            jpg.outputStream().use { fos ->
                                bmp.compress(Bitmap.CompressFormat.JPEG, IMPORT_JPEG_QUALITY, fos)
                            }
                        }.onFailure { jpg.delete() }
                        if (jpg.exists() && jpg.length() > 0) {
                            out.delete()
                            rel = "images/$jpgName"
                            dims = intArrayOf(bmp.width, bmp.height)
                        }
                        bmp.recycle()
                    }
                }
                rel to dims
            }.getOrNull()
        }

    // ---- generic helpers ----

    suspend fun copyUriToFile(uri: Uri, dest: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            dest.parentFile?.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { input.copyTo(it) }
            } != null
        }.getOrDefault(false)
    }

    suspend fun copyFileToUri(file: File, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            } != null
        }.getOrDefault(false)
    }

    fun queryDisplayName(uri: Uri): String? = runCatching {
        var name: String? = null
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) name = cursor.getStringOrNull(idx)
            }
        }
        name
    }.getOrNull()
}
