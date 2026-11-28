package com.nanote.app.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Picture
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.nanote.app.data.db.PageEntity
import com.nanote.app.domain.PageContentDto
import com.nanote.app.domain.PageTemplate
import com.nanote.app.domain.StrokeDto
import com.nanote.app.domain.TextDto

/**
 * Paints a page (template + ink + texts + images) onto an android.graphics
 * Canvas. Pages are cached as android.graphics.Picture objects which stay
 * vector-crisp at every zoom level and redraw in a single native call.
 */
object PagePainter {

    const val LINE_GAP = 28f
    const val GRID = 24f
    const val MARGIN = 24f

    /** Legacy default alpha for highlighter strokes saved before opacity was configurable. */
    const val LEGACY_HIGHLIGHTER_ALPHA = 100

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val fillPaint = Paint().apply { color = Color.WHITE }

    /** Paper background colors offered for note pages. */
    val paperColors = listOf(
        0xFFFFFFFFL, // white
        0xFFFFF8E1L, // cream
        0xFFFAF3E0L, // ivory
        0xFFF1F5F9L, // light slate
        0xFFEFF6FFL, // light sky
        0xFFECFDF5L  // light mint
    )

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFC8D3E2.toInt()
        strokeWidth = 0.7f
        style = Paint.Style.STROKE
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFA9B8CE.toInt()
        style = Paint.Style.FILL
    }

    private val bitmapPaint = Paint().apply { isFilterBitmap = true }

    private val textPaint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }

    fun drawTemplate(canvas: Canvas, page: PageEntity) {
        val w = page.width
        val h = page.height
        if (page.pdfPageIndex >= 0) return // PDF pages draw their bitmap instead
        fillPaint.color = if (page.hasBgColor) page.bgColor.toInt() else Color.WHITE
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        val template = runCatching { PageTemplate.valueOf(page.template) }.getOrNull() ?: return
        when (template) {
            PageTemplate.BLANK -> Unit
            PageTemplate.LINED -> {
                var y = LINE_GAP
                while (y < h - 8f) {
                    canvas.drawLine(MARGIN, y, w - MARGIN, y, linePaint)
                    y += LINE_GAP
                }
            }
            PageTemplate.GRID -> {
                var x = GRID
                while (x < w) {
                    canvas.drawLine(x, MARGIN, x, h - MARGIN, linePaint)
                    x += GRID
                }
                var y = GRID
                while (y < h) {
                    canvas.drawLine(MARGIN, y, w - MARGIN, y, linePaint)
                    y += GRID
                }
            }
            PageTemplate.DOTS -> {
                var y = GRID
                while (y < h - 4f) {
                    var x = GRID
                    while (x < w - 4f) {
                        canvas.drawCircle(x, y, 1.1f, dotPaint)
                        x += GRID
                    }
                    y += GRID
                }
            }
        }
    }

    fun drawInkOnly(
        canvas: Canvas,
        content: PageContentDto,
        imageLoader: (String) -> Bitmap?
    ) {
        content.images.forEach { img ->
            val bmp = imageLoader(img.path)
            if (bmp != null) {
                canvas.drawBitmap(
                    bmp, null,
                    RectF(img.x, img.y, img.x + img.w, img.y + img.h),
                    bitmapPaint
                )
            }
        }
        content.strokes.forEach { drawStroke(canvas, it) }
        content.texts.forEach { drawText(canvas, it) }
    }

    fun drawPageContent(
        canvas: Canvas,
        page: PageEntity,
        content: PageContentDto,
        imageLoader: (String) -> Bitmap?
    ) {
        drawTemplate(canvas, page)
        drawInkOnly(canvas, content, imageLoader)
    }

    fun drawStroke(canvas: Canvas, stroke: StrokeDto) {
        if (stroke.points.isEmpty()) return
        strokePaint.color = stroke.color.toInt()
        when (stroke.tool) {
            "HIGHLIGHTER" -> {
                // Flat marker: constant width, stored opacity, square caps for
                // continuous coverage when scribbling over text.
                strokePaint.strokeCap = Paint.Cap.SQUARE
                strokePaint.strokeJoin = Paint.Join.ROUND
                strokePaint.alpha = if (stroke.alpha in 1..254) stroke.alpha else LEGACY_HIGHLIGHTER_ALPHA
                strokePaint.strokeWidth = stroke.size
                val path = Path()
                InkGeometry.smoothPath(stroke.points, path)
                canvas.drawPath(path, strokePaint)
            }
            "PEN_FOUNTAIN", "PEN_BRUSH", "PEN_PENCIL" -> drawVariableStroke(canvas, stroke)
            else -> {
                // Ballpoint: light pressure response, constant round caps.
                strokePaint.strokeCap = Paint.Cap.ROUND
                strokePaint.strokeJoin = Paint.Join.ROUND
                strokePaint.alpha = 255
                strokePaint.strokeWidth = InkGeometry.strokeWidth(stroke)
                val path = Path()
                InkGeometry.smoothPath(stroke.points, path)
                canvas.drawPath(path, strokePaint)
            }
        }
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
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeJoin = Paint.Join.ROUND
        strokePaint.alpha = alpha
        if (pts.size == 1) {
            strokePaint.strokeWidth = widthFor(pts[0].p, base, isBrush, isPencil)
            val p = pts[0]
            canvas.drawPoint(p.x, p.y, strokePaint)
            return
        }
        var lastWidth = widthFor(pts[0].p, base, isBrush, isPencil)
        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            val w = widthFor(b.p, base, isBrush, isPencil)
            strokePaint.strokeWidth = (lastWidth + w) / 2f
            canvas.drawLine(a.x, a.y, b.x, b.y, strokePaint)
            lastWidth = w
        }
    }

    private fun widthFor(pressure: Float, base: Float, brush: Boolean, pencil: Boolean): Float {
        val p = pressure.coerceIn(0f, 1f)
        return when {
            brush -> base * (0.22f + 1.5f * p)          // strong response
            pencil -> base * (0.5f + 0.4f * p)           // thin, consistent
            else -> base * (0.35f + 1.05f * p)           // fountain
        }.coerceAtLeast(0.4f)
    }

    /** Non-annotating variant used for previews: draws with an explicit alpha. */
    fun drawPreviewStroke(canvas: Canvas, stroke: StrokeDto) {
        if (stroke.points.isEmpty()) return
        val path = Path()
        InkGeometry.smoothPath(stroke.points, path)
        strokePaint.color = stroke.color.toInt()
        strokePaint.strokeCap = if (stroke.tool == "HIGHLIGHTER") Paint.Cap.SQUARE else Paint.Cap.ROUND
        strokePaint.strokeJoin = Paint.Join.ROUND
        strokePaint.alpha = if (stroke.alpha in 1..254) stroke.alpha else 255
        strokePaint.strokeWidth = stroke.size
        canvas.drawPath(path, strokePaint)
    }

    fun drawText(canvas: Canvas, t: TextDto) {
        val layout = buildTextLayout(t)
        canvas.save()
        canvas.translate(t.x, t.y)
        layout.draw(canvas)
        canvas.restore()
    }

    fun buildTextLayout(t: TextDto): StaticLayout {
        textPaint.color = t.color.toInt()
        textPaint.textSize = t.size
        return StaticLayout.Builder.obtain(
            t.text, 0, t.text.length,
            textPaint, t.width.toInt().coerceAtLeast(8)
        )
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.15f)
            .build()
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
        if (pdfBitmap != null) {
            fillPaint.color = if (page.hasBgColor) page.bgColor.toInt() else Color.WHITE
            canvas.drawRect(0f, 0f, page.width, page.height, fillPaint)
            canvas.drawBitmap(
                pdfBitmap, null,
                RectF(0f, 0f, page.width, page.height),
                bitmapPaint
            )
        } else {
            drawTemplate(canvas, page)
        }
        drawInkOnly(canvas, content, imageLoader)
        picture.endRecording()
        return picture
    }
}
