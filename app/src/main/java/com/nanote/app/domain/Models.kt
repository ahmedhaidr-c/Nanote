package com.nanote.app.domain

import kotlinx.serialization.Serializable

/** Tools available in the editor. */
enum class Tool {
    PEN, HIGHLIGHTER, ERASER, TEXT, LASSO,
    SHAPE_LINE, SHAPE_RECT, SHAPE_CIRCLE, SHAPE_ARROW
}

/** Paper templates for note pages. */
enum class PageTemplate { BLANK, LINED, GRID, DOTS }

/** Kind of notebook: plain notes or an imported PDF. */
enum class NotebookKind { NOTE, PDF }

/** Configuration attached to a tool (color + size in content points). */
data class PenConfig(
    val color: Long = 0xFF1E63E0,
    val size: Float = 2.2f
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
    val tool: String, // "PEN" or "HIGHLIGHTER"
    val color: Long,
    val size: Float,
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
