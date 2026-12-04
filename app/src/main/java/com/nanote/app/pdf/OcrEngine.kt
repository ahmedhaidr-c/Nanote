package com.nanote.app.pdf

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** State of the optional OCR pipeline for scanned PDF pages. */
sealed interface OcrState {
    data object Idle : OcrState
    data object Running : OcrState
    data object Done : OcrState          // page now has (or still has no) words
    data object Unavailable : OcrState   // no ML Kit / no Play Services on device
    data class Error(val message: String?) : OcrState
}

/**
 * Optional OCR for scanned PDFs (no text layer). Uses ML Kit text recognition
 * through Google Play Services — the recognition model is downloaded on demand
 * the first time the user runs OCR, keeping the APK small.
 */
@Singleton
class OcrEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val client by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** True when Play Services + ML Kit are usable on this device. */
    fun isAvailable(): Boolean = runCatching {
        GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }.getOrDefault(false)

    /**
     * Recognizes text on [bitmap] (a rendered page) and returns word boxes in
     * page coordinates: [pageWidthPt]/[pageHeightPt] are the page size in PDF
     * points, the bitmap may be any resolution.
     */
    suspend fun recognize(
        bitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): List<WordBox> = withContext(Dispatchers.Default) {
        val sx = pageWidthPt / bitmap.width.coerceAtLeast(1)
        val sy = pageHeightPt / bitmap.height.coerceAtLeast(1)
        val out = ArrayList<WordBox>()
        runCatching {
            val text = Tasks.await(client.process(InputImage.fromBitmap(bitmap, 0)))
            var lineIdx = 0
            text.textBlocks.forEach { block ->
                block.lines.forEach { line ->
                    val lineBox = line.boundingBox
                    val lineTop: Float
                    val lineBottom: Float
                    if (lineBox != null) {
                        lineTop = lineBox.top * sy
                        lineBottom = lineBox.bottom * sy
                    } else {
                        lineTop = 0f
                        lineBottom = 0f
                    }
                    line.elements.forEach { el ->
                        val b = el.boundingBox ?: return@forEach
                        out.add(
                            WordBox(
                                text = el.text,
                                x0 = b.left * sx,
                                y0 = b.top * sy,
                                x1 = b.right * sx,
                                y1 = b.bottom * sy,
                                lineTop = lineTop,
                                lineBottom = lineBottom,
                                lineIndex = lineIdx
                            )
                        )
                    }
                    lineIdx++
                }
            }
        }
        out
    }

    /**
     * Plain text of everything recognized on [bitmap] (used by "convert
     * handwriting to text"). Returns null when the engine is unavailable or
     * fails. The recognizer is a printed-text model, so neat handwriting is
     * recognised best; the result is always shown for user review first.
     */
    suspend fun recognizeText(bitmap: Bitmap): String? = withContext(Dispatchers.Default) {
        runCatching {
            Tasks.await(client.process(InputImage.fromBitmap(bitmap, 0))).text
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
