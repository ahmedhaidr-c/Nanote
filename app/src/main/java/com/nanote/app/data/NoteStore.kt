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
            ioMutex.withLock {
                pageIds.associateWith { pid ->
                    readPageLocked(notebookId, pid)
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

    private fun readPageLocked(notebookId: String, pageId: String): com.nanote.app.domain.PageContentDto {
        val f = pageFile(notebookId, pageId)
        if (!f.exists()) return com.nanote.app.domain.PageContentDto.EMPTY
        return runCatching {
            json.decodeFromString(com.nanote.app.domain.PageContentDto.serializer(), f.readText())
        }.getOrElse {
            // Keep the damaged file for recovery instead of silently mapping it
            // to an empty page (the next save would overwrite the ink forever).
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
     * Decodes an image for display. Very large photos are downsampled to at most
     * [maxDim] pixels on their longest side (the original file is kept intact,
     * this only bounds the memory used while drawing).
     */
    fun decodeImage(notebookId: String, relativePath: String, maxDim: Int = 2048): Bitmap? {
        val key = "$notebookId/$relativePath"
        imageCache.get(key)?.let { return it }
        val f = imageFile(notebookId, relativePath)
        if (!f.exists()) return null
        val bmp = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            var longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / 2 >= maxDim) {
                sample *= 2
                longest /= 2
            }
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull() ?: return null
        imageCache.put(key, bmp)
        return bmp
    }

    /** Downsampled decode for editors (crop dialog), never cached. */
    fun decodeImageSampled(notebookId: String, relativePath: String, maxDim: Int): Bitmap? {
        val f = imageFile(notebookId, relativePath)
        if (!f.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            var longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / 2 >= maxDim) {
                sample *= 2
                longest /= 2
            }
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }

    /** Copies a picked image into the notebook and returns (relativePath, [w, h]). */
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
                "images/$name" to intArrayOf(opts.outWidth, opts.outHeight)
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
