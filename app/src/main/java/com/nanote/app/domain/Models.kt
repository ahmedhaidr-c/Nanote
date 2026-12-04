package com.nanote.app.domain

import kotlinx.serialization.Serializable

/** Tools available in the editor. */
enum class Tool {
    PEN, HIGHLIGHTER, LASER, ERASER, TEXT, LASSO, HAND,
    SHAPE,
    TEXT_SELECT
}

/** Paper templates for note pages (persisted by name). */
enum class PageTemplate {
    BLANK, LINED, GRID, DOTS,
    /** Cornell notes: title band, cue column, note area and summary band. */
    CORNELL,
    /** Checklist with tick boxes. */
    CHECKLIST,
    /** Weekly planner with a day column and seven rows. */
    WEEKLY,
    /** Music staff (groups of five lines). */
    STAFF,
    /** Hexagonal grid. */
    HEX
}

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

/**
 * Lasso / selection preferences (persisted).
 *  - [fullOnly]: select only elements completely inside the lasso (otherwise
 *    any touched element is selected);
 *  - [rectangle]: rectangular lasso instead of a free-form path;
 *  - [mode]: REPLACE | ADD | SUBTRACT — how a new lasso combines with the
 *    current selection;
 *  - [types]: element kinds that may be selected (PEN, HIGHLIGHTER, SHAPE, TEXT, IMAGE);
 *  - [snapToAlign]: snap the moving selection to other elements and show guides;
 *  - [circleToLasso]: drawing a closed loop with the pen and holding converts it
 *    into a lasso selection.
 */
@Serializable
data class LassoSettings(
    val fullOnly: Boolean = false,
    val rectangle: Boolean = false,
    val mode: String = MODE_REPLACE,
    val types: Set<String> = DEFAULT_TYPES,
    val snapToAlign: Boolean = true,
    val circleToLasso: Boolean = false
) {
    val addMode: Boolean get() = mode == MODE_ADD
    val subtractMode: Boolean get() = mode == MODE_SUBTRACT

    fun accepts(kind: String): Boolean = kind in types

    companion object {
        const val MODE_REPLACE = "REPLACE"
        const val MODE_ADD = "ADD"
        const val MODE_SUBTRACT = "SUBTRACT"
        val DEFAULT_TYPES = setOf(KIND_PEN, KIND_HIGHLIGHTER, KIND_SHAPE, KIND_TEXT, KIND_IMAGE)
        const val KIND_PEN = "PEN"
        const val KIND_HIGHLIGHTER = "HIGHLIGHTER"
        const val KIND_SHAPE = "SHAPE"
        const val KIND_TEXT = "TEXT"
        const val KIND_IMAGE = "IMAGE"
    }
}

/** Laser pointer styles (see ToolSettings.laserStyle). */
object LaserStyle {
    const val DOT = "DOT"
    const val LINE = "LINE"
    const val DELAY = "DELAY"
    val ALL = listOf(DOT, LINE, DELAY)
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
    val groupId: String = "",
    /** User group created with the lasso "Group" action ("" = not grouped). */
    val bundle: String = ""
) {
    val isShapeFill: Boolean get() = tool == InkTool.SHAPE_FILL

    /** Lasso kind of the stroke (see [LassoSettings.types]). */
    val kind: String
        get() = when (tool) {
            InkTool.HIGHLIGHTER -> LassoSettings.KIND_HIGHLIGHTER
            InkTool.SHAPE, InkTool.SHAPE_FILL -> LassoSettings.KIND_SHAPE
            else -> LassoSettings.KIND_PEN
        }
}

@Serializable
data class TextDto(
    val id: String,
    val x: Float,
    val y: Float,
    val text: String,
    val color: Long,
    val size: Float,
    val width: Float,
    /** Clockwise rotation in degrees around the box centre. */
    val rotation: Float = 0f,
    /** User group created with the lasso "Group" action ("" = not grouped). */
    val bundle: String = ""
)

/** Normalized (0..1) crop rectangle of an image. */
@Serializable
data class CropRect(val l: Float, val t: Float, val r: Float, val b: Float)

/**
 * Non-destructive crop of an image: the source file is never modified, the
 * crop is applied while rendering and can be reset at any time.
 *  - RECT / OVAL: [rect] (normalized);
 *  - FREEFORM: closed [polygon] in normalized coordinates.
 */
@Serializable
data class CropInfo(
    val mode: String,
    val rect: CropRect? = null,
    val polygon: List<InkPoint>? = null
) {
    companion object {
        const val MODE_RECT = "RECT"
        const val MODE_OVAL = "OVAL"
        const val MODE_FREEFORM = "FREEFORM"
    }
}

@Serializable
data class ImageDto(
    val id: String,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val path: String,
    /** Clockwise rotation in degrees around the image centre. */
    val rotation: Float = 0f,
    /** User group created with the lasso "Group" action ("" = not grouped). */
    val bundle: String = "",
    /** 0..1 opacity. */
    val opacity: Float = 1f,
    /** Corner radius in page points (0 = square). */
    val cornerRadius: Float = 0f,
    /** Border width in points (0 = no border). */
    val borderWidth: Float = 0f,
    val borderColor: Long = 0xFF2563EB,
    /** "SOLID" or "DASHED". */
    val borderStyle: String = "SOLID",
    /** Non-destructive crop (null = full image). */
    val crop: CropInfo? = null,
    /** Locked images are skipped by the lasso so they cannot be moved by accident. */
    val locked: Boolean = false
) {
    val isDashedBorder: Boolean get() = borderStyle == "DASHED"
}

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
