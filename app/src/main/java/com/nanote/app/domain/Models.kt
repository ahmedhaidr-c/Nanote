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

/**
 * Formatting applied to a range of characters inside a text element
 * ([start] inclusive, [end] exclusive). Null / -1 / 0 values mean "inherit the
 * element default".
 */
@Serializable
data class TextStyleSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val strike: Boolean? = null,
    /** ARGB colour, -1 = inherit. */
    val color: Long = -1L,
    /** ARGB highlight colour, 0 = none. */
    val highlight: Long = 0L,
    /** 0 = normal, 1 = superscript, -1 = subscript. */
    val script: Int = 0,
    /** SANS / SERIF / MONO, null = inherit. */
    val font: String? = null
)

/** Text style presets (built-in) applied to a whole text element. */
object TextPresets {
    const val FONT_SANS = "SANS"
    const val FONT_SERIF = "SERIF"
    const val FONT_MONO = "MONO"
    const val ALIGN_LEFT = "LEFT"
    const val ALIGN_CENTER = "CENTER"
    const val ALIGN_RIGHT = "RIGHT"
    const val DIR_AUTO = "AUTO"
    const val DIR_LTR = "LTR"
    const val DIR_RTL = "RTL"

    /** Ready-made styles: name to (size, bold, italic, color, align). */
    val BUILT_IN: List<Triple<String, Float, Triple<Boolean, Boolean, Long>>> = listOf(
        Triple("Title", 32f, Triple(true, false, 0xFF0F172A)),
        Triple("Subtitle", 22f, Triple(false, false, 0xFF1E293B)),
        Triple("Heading 1", 26f, Triple(true, false, 0xFF1D4ED8)),
        Triple("Heading 2", 20f, Triple(true, false, 0xFF2563EB)),
        Triple("Body", 16f, Triple(false, false, 0xFF0F172A)),
        Triple("Caption", 12f, Triple(false, true, 0xFF64748B)),
        Triple("Quote", 16f, Triple(false, true, 0xFF475569)),
        Triple("Small note", 10f, Triple(false, false, 0xFF64748B))
    )

    val SIZES = listOf(8f, 10f, 12f, 14f, 16f, 18f, 20f, 24f, 28f, 32f, 36f, 48f)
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
    val bundle: String = "",
    // ---- element-level defaults (rich ranges live in [spans]) ----
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    /** SANS | SERIF | MONO. */
    val fontFamily: String = TextPresets.FONT_SANS,
    /** LEFT | CENTER | RIGHT. */
    val align: String = TextPresets.ALIGN_LEFT,
    /** AUTO | LTR | RTL. */
    val direction: String = TextPresets.DIR_AUTO,
    /** Line height multiplier (1 = single). */
    val lineSpacing: Float = 1.15f,
    /** Highlight colour of the whole element (0 = none). */
    val highlight: Long = 0L,
    /** Per-range formatting. */
    val spans: List<TextStyleSpan> = emptyList(),
    /** Locked texts are skipped by the lasso so they cannot be moved by accident. */
    val locked: Boolean = false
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
