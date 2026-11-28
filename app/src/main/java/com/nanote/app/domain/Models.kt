package com.nanote.app.domain

import kotlinx.serialization.Serializable

/** Tools available in the editor. */
enum class Tool {
    PEN, HIGHLIGHTER, ERASER, TEXT, LASSO, HAND,
    SHAPE_LINE, SHAPE_RECT, SHAPE_CIRCLE, SHAPE_ARROW,
    TEXT_SELECT
}

/** Paper templates for note pages. */
enum class PageTemplate { BLANK, LINED, GRID, DOTS }

/** Kind of notebook: plain notes or an imported PDF. */
enum class NotebookKind { NOTE, PDF }

/** Pen engine styles supported by the ink renderer. */
enum class PenType { BALLPOINT, FOUNTAIN, PENCIL, BRUSH }

/** Eraser behavior: whole strokes vs. cutting only the touched segment. */
enum class EraserMode { STROKE, PRECISE }

/**
 * Configuration attached to a tool.
 *  - PEN/HIGHLIGHTER: color, size, penType (PEN), opacity (HIGHLIGHTER).
 *  - ERASER: size + precise mode.
 */
data class PenConfig(
    val color: Long = 0xFF2563EB,
    val size: Float = 2.4f,
    val penType: PenType = PenType.BALLPOINT,
    val opacity: Float = 0.45f,
    val eraserMode: EraserMode = EraserMode.STROKE
) {
    fun with(color: Long = this.color, size: Float = this.size): PenConfig =
        copy(color = color, size = size)
}

/** Saved pen preset (name + full pen configuration). */
@Serializable
data class PenPresetDto(
    val name: String,
    val penType: String,
    val color: Long,
    val size: Float
)

@Serializable
data class InkPoint(
    val x: Float,
    val y: Float,
    val p: Float = 0.6f,
    val t: Long = 0L
)

@Serializable
data class StrokeDto(
    val id: String,
    val tool: String, // PEN | PEN_FOUNTAIN | PEN_PENCIL | PEN_BRUSH | HIGHLIGHTER
    val color: Long,
    val size: Float,
    val alpha: Int = 255, // stored opacity (highlighter defaults to 100 for legacy data)
    val points: List<InkPoint> = emptyList()
)

@Serializable
data class TextDto(
    val id: String,
    val x: Float,
    val y: Float,
    val text: String,
    val color: Long,
    val size: Float,
    val width: Float
)

@Serializable
data class ImageDto(
    val id: String,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val path: String
)

@Serializable
data class PageContentDto(
    val version: Int = 1,
    val strokes: List<StrokeDto> = emptyList(),
    val texts: List<TextDto> = emptyList(),
    val images: List<ImageDto> = emptyList()
) {
    val isEmptyContent: Boolean get() = strokes.isEmpty() && texts.isEmpty() && images.isEmpty()

    companion object {
        val EMPTY = PageContentDto()
    }
}
