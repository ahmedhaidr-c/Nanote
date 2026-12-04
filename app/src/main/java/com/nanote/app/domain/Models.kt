package com.nanote.app.domain

import kotlinx.serialization.Serializable

/** Tools available in the editor. */
enum class Tool {
    PEN, HIGHLIGHTER, LASER, ERASER, TEXT, LASSO, HAND,
    SHAPE,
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
 * Geometric shapes drawn with the SHAPE tool. Each type is generated from a
 * drag rectangle (start → current) by [com.nanote.app.ink.ShapeGeometry].
 */
enum class ShapeType(val hasFill: Boolean) {
    LINE(false),
    ARROW(false),
    RECT(true),
    ROUNDED_RECT(true),
    ELLIPSE(true),
    TRIANGLE(true),
    RIGHT_TRIANGLE(true),
    DIAMOND(true),
    PENTAGON(true),
    HEXAGON(true),
    STAR(true),
    PARALLELOGRAM(true),
    TRAPEZOID(true),
    HEART(true),
    SPEECH_BUBBLE(true),
    CYLINDER(true),
    CUBE(true);

    companion object {
        fun from(name: String?): ShapeType = entries.firstOrNull { it.name == name } ?: RECT
    }
}

/**
 * Persisted configuration of the shape tool:
 *  - [color] / [strokeWidth]: outline color and width (always opaque).
 *  - [filled]: when true the interior is painted with [fillColor] at
 *    [fillOpacity] while the outline stays fully opaque.
 */
@Serializable
data class ShapeConfig(
    val type: String = ShapeType.RECT.name,
    val color: Long = 0xFF2563EB,
    val strokeWidth: Float = 2.4f,
    val filled: Boolean = false,
    val fillColor: Long = 0xFF2563EB,
    val fillOpacity: Float = 0.35f
) {
    val shapeType: ShapeType get() = ShapeType.from(type)
}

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

/** Tool names stored inside strokes. */
object InkTool {
    const val PEN = "PEN"
    const val FOUNTAIN = "PEN_FOUNTAIN"
    const val PENCIL = "PEN_PENCIL"
    const val BRUSH = "PEN_BRUSH"
    const val HIGHLIGHTER = "HIGHLIGHTER"
    /** Opaque, constant-width outline of a geometric shape. */
    const val SHAPE = "SHAPE"
    /** Translucent filled interior polygon of a geometric shape. */
    const val SHAPE_FILL = "SHAPE_FILL"
}

@Serializable
data class StrokeDto(
    val id: String,
    val tool: String, // PEN | PEN_FOUNTAIN | PEN_PENCIL | PEN_BRUSH | HIGHLIGHTER | SHAPE | SHAPE_FILL
    val color: Long,
    val size: Float,
    val alpha: Int = 255, // stored opacity (highlighter defaults to 100 for legacy data)
    val points: List<InkPoint> = emptyList(),
    /** Strokes that belong to the same shape share a group id ("" = standalone). */
    val groupId: String = ""
) {
    val isShapeFill: Boolean get() = tool == InkTool.SHAPE_FILL
}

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
