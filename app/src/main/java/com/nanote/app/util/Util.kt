package com.nanote.app.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

object ShareUtils {
    fun shareFile(context: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, null))
    }

    /** Shares several files at once (PDF export of a multi-selection). */
    fun shareFiles(context: Context, files: List<File>, mime: String) {
        if (files.isEmpty()) return
        if (files.size == 1) return shareFile(context, files[0], mime)
        val uris = files.map { FileProvider.getUriForFile(context, context.packageName + ".fileprovider", it) }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = mime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, null))
    }
}

object TimeFormat {
    fun relative(ts: Long): CharSequence =
        android.text.format.DateUtils.getRelativeTimeSpanString(ts)
}

object CoverPalette {
    const val SIZE = 8
    val pairs = listOf(
        0xFF3D7BF0 to 0xFF154FBF, // blue
        0xFF38BDF8 to 0xFF1D4ED8, // sky
        0xFF2DD4BF to 0xFF0E7490, // teal
        0xFF34D399 to 0xFF065F46, // green
        0xFFFBBF24 to 0xFFB45309, // amber
        0xFFFB7185 to 0xFF9F1239, // rose
        0xFFA78BFA to 0xFF5B21B6, // violet
        0xFF94A3B8 to 0xFF1E293B  // slate
    )

    fun color1(index: Int): Long = pairs[index.floorMod(pairs.size)].first
    fun color2(index: Int): Long = pairs[index.floorMod(pairs.size)].second

    private fun Int.floorMod(other: Int): Int {
        val m = this % other
        return if (m < 0) m + other else m
    }
}

/** Preset ink colors shown in the editor palette. */
object InkPalette {
    val penColors = listOf(
        0xFF0B1220, // ink black
        0xFF1E63E0, // nanote blue
        0xFF0EA5E9, // sky
        0xFF00696E, // teal
        0xFF16A34A, // green
        0xFFF59E0B, // amber
        0xFFDC2626, // red
        0xFFDB2777, // pink
        0xFF7C3AED, // violet
        0xFF64748B  // slate
    )

    val highlighterColors = listOf(
        0xFFFFE066, // yellow
        0xFFBBF7D0, // mint
        0xFFBFDBFE, // light blue
        0xFFFDE68A, // sand
        0xFFFECACA, // light red
        0xFFE9D5FF, // light violet
        0xFFA7F3D0, // light green
        0xFF93C5FD  // blue
    )
}

/**
 * v2.3.8: cancellation-safe runCatching — rethrows CancellationException so
 * structured cancellation is never swallowed as an ordinary failure (plain
 * runCatching also caught the wrong Throwable class). Suspend calls are
 * allowed inside [block] because this is an inline function.
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
