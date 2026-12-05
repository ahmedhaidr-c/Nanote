package com.nanote.app.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Picture
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.TextDirectionHeuristics
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.graphics.Typeface
import com.nanote.app.domain.TextPresets
import kotlin.math.min
import android.text.StaticLayout
import android.text.TextPaint
import com.nanote.app.data.db.PageEntity
import com.nanote.app.domain.CropInfo
import com.nanote.app.domain.ImageDto
import com.nanote.app.domain.PageContentDto
import com.nanote.app.domain.PageTemplate
import com.nanote.app.domain.StrokeDto
import com.nanote.app.domain.TextDto
import com.nanote.app.ink.ShapeGeometry
import com.nanote.app.domain.InkTool

/**
 * Draws the page background (paper / template or a PDF page plus the images
 * that sit beneath the ink). [tint] is an optional colour filter applied to
 * every pixel of the base — used by the highlighter to re-draw the base
 * through a multiply filter inside the marker region.
 */
fun interface PageBaseDrawer {
    fun draw(canvas: Canvas, tint: ColorFilter?)
}

/**
 * Paints a page (template + ink + texts + images) onto an android.graphics
 * Canvas. Pages are cached as android.graphics.Picture objects which stay
 * vector-crisp at every zoom level and redraw in a single native call.
 *
 * Highlighters are rendered as a *true* marker tint without destination-reading
 * blend modes (MULTIPLY layers render the whole page black on several GPU /
 * driver combinations and on older hardware canvases). The marker region is used
 * as a clip and the page base is re-drawn inside it through a MULTIPLY colour
 * filter — colour filters act on the source pixels only and are supported by
 * every canvas backend (GPU, software and recorded pictures). The result is
 * identical to a real marker: the paper gets tinted, printed text stays dark
 * and overlapping strokes of the same colour never stack.
 */
object PagePainter {

    const val LINE_GAP = 28f
    const val GRID = 24f
    const val MARGIN = 24f

    /** Legacy default alpha for highlighter strokes saved before opacity was configurable. */
    const val LEGACY_HIGHLIGHTER_ALPHA = 100

    /**
     * Paints are per thread: pictures are recorded from the UI thread and from
     * IO threads (thumbnails, export) at the same time and android.graphics.Paint
     * is not thread safe.
     */
    private class Paints {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        val fill = Paint().apply { color = Color.WHITE }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFC8D3E2.toInt()
            strokeWidth = 0.7f
            style = Paint.Style.STROKE
        }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFA9B8CE.toInt()
            style = Paint.Style.FILL
        }
        val bitmap = Paint().apply { isFilterBitmap = true }
        val text = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        val fillShape = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            strokeJoin = Paint.Join.ROUND
        }
        /** Stroke-to-outline conversion for the marker region. */
        val outline = Paint().apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE
            strokeJoin = Paint.Join.ROUND
        }
    }

    private val paints = ThreadLocal<Paints>()

    private val p: Paints
        get() = paints.get() ?: Paints().also { paints.set(it) }

    /** A bitmap placed on the page beneath the ink (image element or PDF page). */
    private class BaseImage(
        val bmp: Bitmap?, val path: String, val x: Float, val y: Float,
        val w: Float, val h: Float, val rotation: Float = 0f,
        val opacity: Float = 1f, val cornerRadius: Float = 0f, val crop: CropInfo? = null
    )

    /** Paper background colors offered for note pages. */
    val paperColors = listOf(
        0xFFFFFFFFL, // white
        0xFFFFF8E1L, // cream
        0xFFFAF3E0L, // ivory
        0xFFF1F5F9L, // light slate
        0xFFEFF6FFL, // light sky
        0xFFECFDF5L  // light mint
    )

    fun drawTemplate(canvas: Canvas, page: PageEntity, tint: ColorFilter? = null) {
        val w = page.width
        val h = page.height
        if (page.pdfPageIndex >= 0) return // PDF pages draw their bitmap instead
        p.fill.colorFilter = tint
        p.fill.color = if (page.hasBgColor) page.bgColor.toInt() else Color.WHITE
        canvas.drawRect(0f, 0f, w, h, p.fill)
        p.fill.colorFilter = null
        val template = runCatching { PageTemplate.valueOf(page.template) }.getOrNull() ?: return
        p.line.colorFilter = tint
        p.dot.colorFilter = tint
        when (template) {
            PageTemplate.BLANK -> Unit
            PageTemplate.LINED -> {
                var y = LINE_GAP
                while (y < h - 8f) {
                    canvas.drawLine(MARGIN, y, w - MARGIN, y, p.line)
                    y += LINE_GAP
                }
            }
            PageTemplate.GRID -> {
                var x = GRID
                while (x < w) {
                    canvas.drawLine(x, MARGIN, x, h - MARGIN, p.line)
                    x += GRID
                }
                var y = GRID
                while (y < h) {
                    canvas.drawLine(MARGIN, y, w - MARGIN, y, p.line)
                    y += GRID
                }
            }
            PageTemplate.DOTS -> {
                var y = GRID
                while (y < h - 4f) {
                    var x = GRID
                    while (x < w - 4f) {
                        canvas.drawCircle(x, y, 1.1f, p.dot)
                        x += GRID
                    }
                    y += GRID
                }
            }
            PageTemplate.CORNELL -> drawCornell(canvas, w, h)
            PageTemplate.CHECKLIST -> drawChecklist(canvas, w, h)
            PageTemplate.WEEKLY -> drawWeekly(canvas, w, h)
            PageTemplate.STAFF -> drawStaff(canvas, w, h)
            PageTemplate.HEX -> drawHexGrid(canvas, w, h)
        }
        p.line.colorFilter = null
        p.dot.colorFilter = null
    }

    /** Cornell: title band, cue column (left third), ruled note area, summary band. */
    private fun drawCornell(canvas: Canvas, w: Float, h: Float) {
        val titleY = MARGIN + 34f
        val summaryY = h * 0.74f
        val cueX = MARGIN + (w - MARGIN * 2f) * 0.34f
        canvas.drawLine(MARGIN, titleY, w - MARGIN, titleY, p.line)
        canvas.drawLine(MARGIN, summaryY, w - MARGIN, summaryY, p.line)
        canvas.drawLine(cueX, titleY, cueX, summaryY, p.line)
        var y = titleY + LINE_GAP
        while (y < summaryY - 6f) {
            canvas.drawLine(cueX + 10f, y, w - MARGIN, y, p.line)
            y += LINE_GAP
        }
    }

    /** Checklist: a tick box with a writing line for every row. */
    private fun drawChecklist(canvas: Canvas, w: Float, h: Float) {
        val row = LINE_GAP * 1.6f
        val box = 12f
        var y = MARGIN + 14f
        while (y + box < h - MARGIN) {
            canvas.drawRect(MARGIN, y, MARGIN + box, y + box, p.line)
            canvas.drawLine(MARGIN + box + 10f, y + box, w - MARGIN, y + box, p.line)
            y += row
        }
    }

    /** Weekly planner: header row + one row per day with a narrow label column. */
    private fun drawWeekly(canvas: Canvas, w: Float, h: Float) {
        val labelX = MARGIN + (w - MARGIN * 2f) * 0.22f
        val top = MARGIN + 40f
        val bottom = h - MARGIN
        val rowH = (bottom - top) / 7f
        canvas.drawLine(MARGIN, top, w - MARGIN, top, p.line)
        canvas.drawLine(labelX, MARGIN, labelX, bottom, p.line)
        var i = 0
        while (i <= 7) {
            val y = top + rowH * i
            canvas.drawLine(MARGIN, y, w - MARGIN, y, p.line)
            i++
        }
        // header ticks (date numbers)
        var d = 0
        while (d < 7) {
            val cy = top + rowH * d + rowH / 2f
            canvas.drawCircle(MARGIN + (labelX - MARGIN) / 2f, cy, 1.2f, p.dot)
            d++
        }
    }

    /** Music staff: groups of five lines. */
    private fun drawStaff(canvas: Canvas, w: Float, h: Float) {
        val gap = 7f
        val groupGap = 44f
        var y = MARGIN + 36f
        while (y + gap * 4f < h - MARGIN) {
            var i = 0
            while (i < 5) {
                val ly = y + gap * i
                canvas.drawLine(MARGIN, ly, w - MARGIN, ly, p.line)
                i++
            }
            y += gap * 4f + groupGap
        }
    }

    /** Hexagonal grid. */
    private fun drawHexGrid(canvas: Canvas, w: Float, h: Float) {
        val r = 11f
        val hexW = r * 1.5f
        val hexH = r * Math.sqrt(3.0).toFloat()
        var col = 0
        var x = MARGIN + r
        while (x < w - MARGIN) {
            var y = MARGIN + hexH / 2f + (if (col % 2 == 1) hexH / 2f else 0f)
            while (y < h - MARGIN + hexH) {
                val path = android.graphics.Path()
                var k = 0
                while (k < 6) {
                    val a = Math.PI / 3.0 * k
                    val px = x + r * Math.cos(a).toFloat()
                    val py = y + r * Math.sin(a).toFloat()
                    if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    k++
                }
                path.close()
                canvas.drawPath(path, p.line)
                y += hexH
            }
            x += hexW
            col++
        }
    }

    /**
     * Base drawer for a page: paper background (or the PDF page bitmap) plus
     * the images stored on the page, i.e. exactly what lies beneath the ink.
     */
    fun pageBase(
        page: PageEntity,
        pdfBitmap: Bitmap?,
        images: List<ImageDto> = emptyList(),
        imageLoader: (String) -> Bitmap? = { null }
    ): PageBaseDrawer {
        val beneath = ArrayList<BaseImage>(images.size + 1)
        if (pdfBitmap != null) beneath += BaseImage(pdfBitmap, "", 0f, 0f, page.width, page.height)
        images.forEach {
            beneath += BaseImage(null, it.path, it.x, it.y, it.w, it.h, it.rotation, it.opacity, it.cornerRadius, it.crop)
        }
        return PageBaseDrawer { canvas, tint ->
            if (pdfBitmap != null) {
                p.fill.colorFilter = tint
                p.fill.color = if (page.hasBgColor) page.bgColor.toInt() else Color.WHITE
                canvas.drawRect(0f, 0f, page.width, page.height, p.fill)
                p.fill.colorFilter = null
            } else {
                drawTemplate(canvas, page, tint)
            }
            drawBaseImages(canvas, beneath, tint, imageLoader)
        }
    }

    private fun drawBaseImages(
        canvas: Canvas,
        images: List<BaseImage>,
        tint: ColorFilter?,
        imageLoader: (String) -> Bitmap?
    ) {
        if (images.isEmpty()) return
        images.forEach { img ->
            val bmp = img.bmp ?: imageLoader(img.path) ?: return@forEach
            drawImageBitmap(canvas, bmp, img.x, img.y, img.w, img.h, img.rotation, img.opacity, img.cornerRadius, img.crop, tint)
        }
    }

    /**
     * Draws the ink layer: images, highlighters (as flat marker tints),
     * pen strokes, shape outlines and text elements.
     *
     * @param base draws what lies beneath the ink. When given, highlighters are
     * rendered as a true multiply tint of that base (the marker never hides
     * printed text and overlapping strokes never stack). When null (exporting
     * an ink-only overlay onto a PDF page) the highlighters fall back to a flat
     * translucent fill of their merged region.
     */
    fun drawInkOnly(
        canvas: Canvas,
        content: PageContentDto,
        imageLoader: (String) -> Bitmap?,
        base: PageBaseDrawer? = null
    ) {
        drawImages(canvas, content.images, imageLoader)
        val highlighters = content.strokes.filter { it.tool == InkTool.HIGHLIGHTER }
        if (highlighters.isNotEmpty()) {
            // One tint per (color, opacity) group: the strokes are merged into a
            // single region, so self-overlaps never stack and the tint is applied
            // exactly once.
            highlighters
                .groupBy { it.color to highlighterAlpha(it) }
                .forEach { (key, strokes) ->
                    val region = markerRegion(strokes) ?: return@forEach
                    drawMarkerTint(canvas, region, key.first.toInt(), key.second, base)
                }
        }
        // Filled shape interiors first, then everything else on top.
        content.strokes.filter { it.isShapeFill }.forEach { drawShapeFill(canvas, it) }
        content.strokes.forEach { stroke ->
            when {
                stroke.tool == InkTool.HIGHLIGHTER -> Unit
                stroke.isShapeFill -> Unit
                else -> drawStroke(canvas, stroke)
            }
        }
        content.texts.forEach { drawText(canvas, it) }
    }

    private fun drawImages(canvas: Canvas, images: List<ImageDto>, imageLoader: (String) -> Bitmap?) {
        if (images.isEmpty()) return
        images.forEach { img -> drawImage(canvas, img, null, imageLoader) }
    }

    private fun drawImage(
        canvas: Canvas,
        img: ImageDto,
        tint: ColorFilter?,
        imageLoader: (String) -> Bitmap?
    ) {
        val bmp = imageLoader(img.path) ?: return
        drawImageBitmap(canvas, bmp, img.x, img.y, img.w, img.h, img.rotation, img.opacity, img.cornerRadius, img.crop, tint)
        if (img.borderWidth > 0f && tint == null) drawImageBorder(canvas, img)
    }

    /**
     * Draws a (possibly rotated, cropped, rounded and translucent) image.
     * The crop is applied as a clip in image-local coordinates, so the source
     * bitmap is never modified.
     */
    private fun drawImageBitmap(
        canvas: Canvas,
        bmp: Bitmap,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        rotation: Float,
        opacity: Float,
        cornerRadius: Float,
        crop: CropInfo?,
        tint: ColorFilter?
    ) {
        val paint = p.bitmap
        paint.colorFilter = tint
        paint.alpha = (opacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
        val sc = canvas.save()
        if (rotation != 0f) canvas.rotate(rotation, x + w / 2f, y + h / 2f)
        // Rounded corners (or plain rect) ∩ crop shape.
        val frame = Path()
        if (cornerRadius > 0f) {
            val r = min(cornerRadius, min(w, h) / 2f)
            frame.addRoundRect(RectF(x, y, x + w, y + h), r, r, Path.Direction.CW)
        } else {
            frame.addRect(x, y, x + w, y + h, Path.Direction.CW)
        }
        canvas.clipPath(frame)
        crop?.let { c ->
            val shape = Path()
            when (c.mode) {
                CropInfo.MODE_OVAL -> c.rect?.let { r ->
                    shape.addOval(RectF(x + r.l * w, y + r.t * h, x + r.r * w, y + r.b * h), Path.Direction.CW)
                }
                CropInfo.MODE_FREEFORM -> c.polygon?.takeIf { it.size >= 3 }?.let { poly ->
                    shape.moveTo(x + poly[0].x * w, y + poly[0].y * h)
                    for (i in 1 until poly.size) shape.lineTo(x + poly[i].x * w, y + poly[i].y * h)
                    shape.close()
                }
                else -> c.rect?.let { r ->
                    shape.addRect(x + r.l * w, y + r.t * h, x + r.r * w, y + r.b * h, Path.Direction.CW)
                }
            }
            canvas.clipPath(shape)
        }
        canvas.drawBitmap(bmp, null, RectF(x, y, x + w, y + h), paint)
        canvas.restoreToCount(sc)
        paint.colorFilter = null
        paint.alpha = 255
    }

    /** Outline of the visible image shape (follows the crop when there is one). */
    fun imageOutlinePath(img: ImageDto): Path {
        val path = Path()
        val x = img.x; val y = img.y; val w = img.w; val h = img.h
        val crop = img.crop
        val poly = crop?.polygon
        if (crop != null && crop.mode != CropInfo.MODE_FREEFORM && crop.rect != null) {
            val r = crop.rect
            val box = RectF(x + r.l * w, y + r.t * h, x + r.r * w, y + r.b * h)
            if (crop.mode == CropInfo.MODE_OVAL) path.addOval(box, Path.Direction.CW) else path.addRect(box, Path.Direction.CW)
        } else if (crop != null && poly != null && poly.size >= 3) {
            path.moveTo(x + poly[0].x * w, y + poly[0].y * h)
            for (i in 1 until poly.size) path.lineTo(x + poly[i].x * w, y + poly[i].y * h)
            path.close()
        } else if (img.cornerRadius > 0f) {
            val r = min(img.cornerRadius, min(w, h) / 2f)
            path.addRoundRect(RectF(x, y, x + w, y + h), r, r, Path.Direction.CW)
        } else {
            path.addRect(x, y, x + w, y + h, Path.Direction.CW)
        }
        return path
    }

    private fun drawImageBorder(canvas: Canvas, img: ImageDto) {
        val paint = p.fillShape
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = img.borderWidth
        paint.color = img.borderColor.toInt()
        paint.alpha = 255
        paint.pathEffect = if (img.isDashedBorder) {
            DashPathEffect(floatArrayOf(img.borderWidth * 4f, img.borderWidth * 3f), 0f)
        } else null
        val sc = canvas.save()
        if (img.rotation != 0f) canvas.rotate(img.rotation, img.x + img.w / 2f, img.y + img.h / 2f)
        canvas.drawPath(imageOutlinePath(img), paint)
        canvas.restoreToCount(sc)
        paint.pathEffect = null
        paint.style = Paint.Style.FILL
    }

    fun drawPageContent(
        canvas: Canvas,
        page: PageEntity,
        content: PageContentDto,
        imageLoader: (String) -> Bitmap?,
        base: PageBaseDrawer? = pageBase(page, null, content.images, imageLoader)
    ) {
        drawTemplate(canvas, page)
        drawInkOnly(canvas, content, imageLoader, base)
    }

    private fun highlighterAlpha(stroke: StrokeDto): Int =
        if (stroke.alpha in 1..254) stroke.alpha else LEGACY_HIGHLIGHTER_ALPHA

    /**
     * Union of the marker footprints of [strokes]. Stroke outlines are
     * converted to fill paths and merged with a boolean path union so that
     * overlapping strokes form one region (a plain winding path would cancel
     * out where two outlines of opposite direction overlap).
     */
    private fun markerRegion(strokes: List<StrokeDto>): Path? {
        val outline = p.outline
        val scratch = Path()
        var region: Path? = null
        strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            outline.strokeWidth = stroke.size
            scratch.rewind()
            InkGeometry.smoothPath(stroke.points, scratch)
            val foot = Path()
            if (!outline.getFillPath(scratch, foot) || foot.isEmpty) return@forEach
            val cur = region
            region = when {
                cur == null -> foot
                cur.op(foot, Path.Op.UNION) -> cur
                else -> Path(cur).apply { addPath(foot) }
            }
        }
        return region
    }

    /**
     * Draws the highlighter tint: the marker region becomes the clip and the
     * page base is re-drawn through a MULTIPLY colour filter with the factor
     * k = (1 - a) + a * color, which is exactly the marker arithmetic for an
     * opaque base (base * (1 - a) + base * color * a).
     */
    private fun drawMarkerTint(
        canvas: Canvas,
        region: Path,
        color: Int,
        alpha: Int,
        base: PageBaseDrawer?
    ) {
        if (base != null) {
            val filter = PorterDuffColorFilter(markerTintOnWhite(color, alpha), PorterDuff.Mode.MULTIPLY)
            val sc = canvas.save()
            canvas.clipPath(region)
            base.draw(canvas, filter)
            canvas.restoreToCount(sc)
        } else {
            // No base available (ink-only overlay): flat translucent marker.
            p.fillShape.color = color
            p.fillShape.alpha = alpha.coerceIn(0, 255)
            canvas.drawPath(region, p.fillShape)
        }
    }

    /** Colour a marker with [color]/[alpha] produces over white paper. */
    fun markerTintOnWhite(color: Int, alpha: Int): Int {
        val a = alpha.coerceIn(0, 255) / 255f
        fun ch(c: Int) = (255f * (1f - a) + c * a + 0.5f).toInt().coerceIn(0, 255)
        return Color.rgb(ch(Color.red(color)), ch(Color.green(color)), ch(Color.blue(color)))
    }

    /** Live stroke being drawn right now (pen, highlighter or shape outline). */
    fun drawStroke(canvas: Canvas, stroke: StrokeDto, base: PageBaseDrawer? = null) {
        if (stroke.points.isEmpty()) return
        val paint = p.stroke
        paint.color = stroke.color.toInt()
        paint.xfermode = null
        when (stroke.tool) {
            InkTool.HIGHLIGHTER -> {
                val region = markerRegion(listOf(stroke)) ?: return
                drawMarkerTint(canvas, region, stroke.color.toInt(), highlighterAlpha(stroke), base)
            }
            InkTool.SHAPE -> {
                // Constant-width opaque outline of a geometric shape.
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeJoin = Paint.Join.ROUND
                paint.alpha = 255
                paint.strokeWidth = stroke.size
                val path = Path()
                ShapeGeometry.appendPolyline(stroke.points, path, close = false)
                canvas.drawPath(path, paint)
            }
            "PEN_FOUNTAIN", "PEN_BRUSH", "PEN_PENCIL" -> drawVariableStroke(canvas, stroke)
            else -> {
                // Ballpoint: light pressure response, constant round caps.
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeJoin = Paint.Join.ROUND
                paint.alpha = 255
                paint.strokeWidth = InkGeometry.strokeWidth(stroke)
                val path = Path()
                InkGeometry.smoothPath(stroke.points, path)
                canvas.drawPath(path, paint)
            }
        }
    }

    /** Translucent interior polygon of a geometric shape. */
    fun drawShapeFill(canvas: Canvas, stroke: StrokeDto) {
        if (stroke.points.size < 3) return
        p.fillShape.color = stroke.color.toInt()
        p.fillShape.alpha = if (stroke.alpha in 1..255) stroke.alpha else 90
        val path = Path()
        ShapeGeometry.appendPolyline(stroke.points, path, close = true)
        canvas.drawPath(path, p.fillShape)
    }

    /**
     * Pressure-driven stroke rendering for fountain / brush / pencil pens:
     * each segment is drawn with an interpolated width, giving the natural
     * taper and thick-thin variation of a real pen tip.
     */
    private fun drawVariableStroke(canvas: Canvas, stroke: StrokeDto) {
        val pts = stroke.points
        val base = stroke.size
        val isBrush = stroke.tool == "PEN_BRUSH"
        val isPencil = stroke.tool == "PEN_PENCIL"
        val alpha = if (isPencil) 210 else 255
        val paint = p.stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.alpha = alpha
        if (pts.size == 1) {
            paint.strokeWidth = widthFor(pts[0].p, base, isBrush, isPencil)
            val pt = pts[0]
            canvas.drawPoint(pt.x, pt.y, paint)
            return
        }
        var lastWidth = widthFor(pts[0].p, base, isBrush, isPencil)
        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            val w = widthFor(b.p, base, isBrush, isPencil)
            paint.strokeWidth = (lastWidth + w) / 2f
            canvas.drawLine(a.x, a.y, b.x, b.y, paint)
            lastWidth = w
        }
    }

    private fun widthFor(pressure: Float, base: Float, brush: Boolean, pencil: Boolean): Float {
        val pr = pressure.coerceIn(0f, 1f)
        return when {
            brush -> base * (0.22f + 1.5f * pr)          // strong response
            pencil -> base * (0.5f + 0.4f * pr)           // thin, consistent
            else -> base * (0.35f + 1.05f * pr)           // fountain
        }.coerceAtLeast(0.4f)
    }

    /** Non-annotating variant used for previews (tool settings panel). */
    fun drawPreviewStroke(canvas: Canvas, stroke: StrokeDto) {
        if (stroke.points.isEmpty()) return
        val path = Path()
        InkGeometry.smoothPath(stroke.points, path)
        val paint = p.stroke
        paint.color = stroke.color.toInt()
        paint.strokeCap = if (stroke.tool == InkTool.HIGHLIGHTER) Paint.Cap.SQUARE else Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.xfermode = null
        paint.alpha = if (stroke.alpha in 1..254) stroke.alpha else 255
        paint.strokeWidth = stroke.size
        canvas.drawPath(path, paint)
    }

    fun drawText(canvas: Canvas, t: TextDto) {
        val layout = buildTextLayout(t)
        canvas.save()
        if (t.rotation != 0f) {
            // Rotate around the centre of the laid-out text box.
            canvas.rotate(t.rotation, t.x + layout.width / 2f, t.y + layout.height / 2f)
        }
        canvas.translate(t.x, t.y)
        layout.draw(canvas)
        canvas.restore()
    }

    /**
     * Lays out a text element with its formatting: element-level defaults
     * (bold / italic / underline / strike, font family, colour, highlight),
     * per-range spans, paragraph alignment, text direction (Arabic + English
     * mixed text is handled by the Unicode bidi algorithm of the platform) and
     * line spacing. Everything stays a real, editable text object.
     */
    fun buildTextLayout(t: TextDto): StaticLayout {
        val tp = p.text
        tp.color = t.color.toInt()
        tp.textSize = t.size
        tp.typeface = when (t.fontFamily) {
            TextPresets.FONT_SERIF -> Typeface.SERIF
            TextPresets.FONT_MONO -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        tp.isUnderlineText = t.underline
        tp.isStrikeThruText = t.strike
        val spanned = buildSpanned(t)
        val alignment = when (t.align) {
            TextPresets.ALIGN_CENTER -> Layout.Alignment.ALIGN_CENTER
            TextPresets.ALIGN_RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }
        val heuristics = when (t.direction) {
            TextPresets.DIR_LTR -> TextDirectionHeuristics.LTR
            TextPresets.DIR_RTL -> TextDirectionHeuristics.RTL
            else -> TextDirectionHeuristics.FIRSTSTRONG_LTR
        }
        return StaticLayout.Builder.obtain(
            spanned, 0, spanned.length,
            tp, t.width.toInt().coerceAtLeast(8)
        )
            .setTextDirection(heuristics)
            .setAlignment(alignment)
            .setLineSpacing(0f, t.lineSpacing.coerceIn(0.8f, 3f))
            .build()
    }

    /** Spanned text with the element defaults and the per-range formatting. */
    fun buildSpanned(t: TextDto): SpannableString {
        val s = SpannableString(t.text)
        val n = t.text.length
        if (n == 0) return s
        val ex = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        if (t.bold) s.setSpan(StyleSpan(Typeface.BOLD), 0, n, ex)
        if (t.italic) s.setSpan(StyleSpan(Typeface.ITALIC), 0, n, ex)
        if (t.underline) s.setSpan(UnderlineSpan(), 0, n, ex)
        if (t.strike) s.setSpan(StrikethroughSpan(), 0, n, ex)
        if (t.highlight != 0L) s.setSpan(BackgroundColorSpan(t.highlight.toInt()), 0, n, ex)
        when (t.fontFamily) {
            TextPresets.FONT_SERIF -> s.setSpan(TypefaceSpan("serif"), 0, n, ex)
            TextPresets.FONT_MONO -> s.setSpan(TypefaceSpan("monospace"), 0, n, ex)
        }
        t.spans.forEach { sp ->
            val e = sp.end.coerceAtMost(n)
            val b = sp.start.coerceIn(0, e)
            if (b >= e) return@forEach
            sp.bold?.let { s.setSpan(StyleSpan(if (it) Typeface.BOLD else Typeface.NORMAL), b, e, ex) }
            sp.italic?.let { s.setSpan(StyleSpan(if (it) Typeface.ITALIC else Typeface.NORMAL), b, e, ex) }
            if (sp.underline == true) s.setSpan(UnderlineSpan(), b, e, ex)
            if (sp.strike == true) s.setSpan(StrikethroughSpan(), b, e, ex)
            if (sp.color >= 0) s.setSpan(ForegroundColorSpan(sp.color.toInt()), b, e, ex)
            if (sp.highlight != 0L) s.setSpan(BackgroundColorSpan(sp.highlight.toInt()), b, e, ex)
            when (sp.script) {
                1 -> s.setSpan(SuperscriptSpan(), b, e, ex)
                -1 -> s.setSpan(SubscriptSpan(), b, e, ex)
            }
            sp.font?.let { fam ->
                when (fam) {
                    TextPresets.FONT_SERIF -> s.setSpan(TypefaceSpan("serif"), b, e, ex)
                    TextPresets.FONT_MONO -> s.setSpan(TypefaceSpan("monospace"), b, e, ex)
                    TextPresets.FONT_SANS -> s.setSpan(TypefaceSpan("sans-serif"), b, e, ex)
                }
            }
        }
        return s
    }

    /** Returns [width, height] of the laid-out text. */
    fun measureText(t: TextDto): FloatArray {
        val layout = buildTextLayout(t)
        return floatArrayOf(layout.width.toFloat(), layout.height.toFloat())
    }

    fun recordPagePicture(
        page: PageEntity,
        content: PageContentDto,
        pdfBitmap: Bitmap?,
        imageLoader: (String) -> Bitmap?
    ): Picture {
        val picture = Picture()
        val canvas = picture.beginRecording(
            page.width.toInt().coerceAtLeast(1),
            page.height.toInt().coerceAtLeast(1)
        )
        val base = pageBase(page, pdfBitmap, content.images, imageLoader)
        base.draw(canvas, null)
        drawInkOnly(canvas, content, imageLoader, base)
        picture.endRecording()
        return picture
    }
}
