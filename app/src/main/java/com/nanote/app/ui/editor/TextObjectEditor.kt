package com.nanote.app.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.FormatLineSpacing
import androidx.compose.material.icons.rounded.FormatTextdirectionLToR
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.TextFormat
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.nanote.app.domain.TextDto
import com.nanote.app.domain.TextPresets
import com.nanote.app.domain.TextStyleSpan
import com.nanote.app.util.InkPalette
import kotlin.math.roundToInt

/** Live inline-editing session of one text element. */
data class TextEditSession(
    val pageId: String,
    /** The element as stored before editing started (null = new element). */
    val original: TextDto?,
    val current: TextDto,
    val value: TextFieldValue
)

/** Compose text for the editor: same formatting rules as the canvas painter. */
fun annotatedText(t: TextDto): AnnotatedString {
    val n = t.text.length
    val spanStyles = ArrayList<AnnotatedString.Range<SpanStyle>>()
    val base = SpanStyle(
        fontFamily = when (t.fontFamily) {
            TextPresets.FONT_SERIF -> FontFamily.Serif
            TextPresets.FONT_MONO -> FontFamily.Monospace
            else -> FontFamily.SansSerif
        },
        fontWeight = if (t.bold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (t.italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = buildList {
            if (t.underline) add(TextDecoration.Underline)
            if (t.strike) add(TextDecoration.LineThrough)
        }.let { if (it.isEmpty()) null else TextDecoration.combine(it) },
        color = Color(t.color),
        background = if (t.highlight != 0L) Color(t.highlight) else Color.Unspecified
    )
    if (n > 0) spanStyles += AnnotatedString.Range(base, 0, n)
    t.spans.forEach { sp ->
        val e = sp.end.coerceAtMost(n)
        val b = sp.start.coerceIn(0, e)
        if (b >= e) return@forEach
        spanStyles += AnnotatedString.Range(
            SpanStyle(
                fontWeight = when (sp.bold) {
                    true -> FontWeight.Bold
                    false -> FontWeight.Normal
                    null -> null
                },
                fontStyle = when (sp.italic) {
                    true -> FontStyle.Italic
                    false -> FontStyle.Normal
                    null -> null
                },
                textDecoration = buildList {
                    if (sp.underline == true) add(TextDecoration.Underline)
                    if (sp.strike == true) add(TextDecoration.LineThrough)
                }.let { if (it.isEmpty()) null else TextDecoration.combine(it) },
                color = if (sp.color >= 0) Color(sp.color) else Color.Unspecified,
                background = if (sp.highlight != 0L) Color(sp.highlight) else Color.Unspecified,
                fontFamily = when (sp.font) {
                    TextPresets.FONT_SERIF -> FontFamily.Serif
                    TextPresets.FONT_MONO -> FontFamily.Monospace
                    TextPresets.FONT_SANS -> FontFamily.SansSerif
                    else -> null
                },
                fontSize = when (sp.script) {
                    1, -1 -> TextUnitFactor
                    else -> androidx.compose.ui.unit.TextUnit.Unspecified
                }
            ),
            b, e
        )
    }
    val paragraph = ParagraphStyle(
        textAlign = when (t.align) {
            TextPresets.ALIGN_CENTER -> TextAlign.Center
            TextPresets.ALIGN_RIGHT -> TextAlign.Right
            else -> TextAlign.Left
        },
        textDirection = when (t.direction) {
            TextPresets.DIR_LTR -> TextDirection.Ltr
            TextPresets.DIR_RTL -> TextDirection.Rtl
            else -> TextDirection.Content
        }
    )
    return if (n > 0) AnnotatedString(t.text, spanStyles, listOf(AnnotatedString.Range(paragraph, 0, n)))
    else AnnotatedString("", spanStyles)
}

private val TextUnitFactor = 12.sp

/**
 * Inline text editor shown exactly where the text element lives on the page
 * (scaled with the canvas zoom). A floating formatting bar provides bold /
 * italic / underline / strike, font family, size, colour, highlight,
 * alignment, direction, line spacing and lists; hardware keyboards get
 * Ctrl+B / I / U. Commit happens as a single undo step.
 */
@Composable
fun TextObjectEditor(
    session: TextEditSession,
    zoom: ZoomState,
    pageTop: Float,
    pageLeft: Float = 0f,
    onSession: (TextEditSession) -> Unit,
    onDone: () -> Unit
) {
    val t = session.current
    val scale = zoom.scale
    val left = (t.x + pageLeft) * scale + zoom.offset.x
    val top = (t.y + pageTop) * scale + zoom.offset.y
    val widthPx = t.width * scale
    val fontPx = (t.size * scale)
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { requester.requestFocus() }

    val color = Color(t.color)
    val textStyle = TextStyle(
        fontFamily = when (t.fontFamily) {
            TextPresets.FONT_SERIF -> FontFamily.Serif
            TextPresets.FONT_MONO -> FontFamily.Monospace
            else -> FontFamily.SansSerif
        },
        fontWeight = if (t.bold) FontWeight.Bold else FontWeight.Normal,
        fontStyle = if (t.italic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = buildList {
            if (t.underline) add(TextDecoration.Underline)
            if (t.strike) add(TextDecoration.LineThrough)
        }.let { if (it.isEmpty()) null else TextDecoration.combine(it) },
        color = color,
        fontSize = fontPx.sp,
        lineHeight = (fontPx * t.lineSpacing).sp,
        textAlign = when (t.align) {
            TextPresets.ALIGN_CENTER -> TextAlign.Center
            TextPresets.ALIGN_RIGHT -> TextAlign.Right
            else -> TextAlign.Start
        },
        textDirection = when (t.direction) {
            TextPresets.DIR_LTR -> TextDirection.Ltr
            TextPresets.DIR_RTL -> TextDirection.Rtl
            else -> TextDirection.Content
        },
        platformStyle = PlatformTextStyle(includeFontPadding = false)
    )
    // The editor shows the same rich formatting as the canvas painter.
    val transformation = remember(t) {
        object : VisualTransformation {
            override fun filter(text: AnnotatedString): TransformedText =
                TransformedText(annotatedText(t), OffsetMapping.Identity)
        }
    }

    Column(
        modifier = Modifier
            .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
            .graphicsLayer {
                rotationZ = t.rotation
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
            }
    ) {
        // ---- floating formatting bar ----
        TextFormatBar(
            session = session,
            onSession = onSession,
            onDone = onDone
        )
        Spacer(Modifier.height(4.dp))
        BasicTextField(
            value = session.value,
            onValueChange = { v ->
                onSession(
                    session.copy(
                        current = t.copy(text = v.text, spans = t.spans.filter { it.start <= v.text.length }),
                        value = v
                    )
                )
            },
            textStyle = textStyle,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            visualTransformation = transformation,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            singleLine = false,
            modifier = Modifier
                .width(with(androidx.compose.ui.platform.LocalDensity.current) { widthPx.toDp() })
                .background(Color(t.highlight.takeIf { it != 0L } ?: 0x01FFFFFF), RoundedCornerShape(2.dp))
                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .focusRequester(requester)
                .onPreviewKeyEvent { event ->
                    // Hardware keyboard: Ctrl+B / I / U toggle formatting on the selection.
                    if (event.type != KeyEventType.KeyDown || !event.isCtrlPressed) return@onPreviewKeyEvent false
                    val key = event.key
                    val toggle: ((TextDto, TextRange) -> TextDto)? = when (key) {
                        Key.B -> { d, r -> toggleFormat(d, r) { it.copy(bold = !(it.bold ?: false)) } }
                        Key.I -> { d, r -> toggleFormat(d, r) { it.copy(italic = !(it.italic ?: false)) } }
                        Key.U -> { d, r -> toggleFormat(d, r) { it.copy(underline = !(it.underline ?: false)) } }
                        else -> null
                    }
                    if (toggle != null) {
                        val range = session.value.selection
                        onSession(session.copy(current = toggle(t, range)))
                        true
                    } else false
                }
        )
    }
}

/** Identifies which attribute a probe span (produced by `mutate`) carries. */
private fun probeKey(p: TextStyleSpan): Int = when {
    p.bold != null -> 0
    p.italic != null -> 1
    p.underline != null -> 2
    p.strike != null -> 3
    p.color >= 0 -> 4
    p.highlight != 0L -> 5
    p.script != 0 -> 6
    p.font != null -> 7
    else -> -1
}

private fun attrOn(s: TextStyleSpan, key: Int): Boolean = when (key) {
    0 -> s.bold == true
    1 -> s.italic == true
    2 -> s.underline == true
    3 -> s.strike == true
    4 -> s.color >= 0
    5 -> s.highlight != 0L
    6 -> s.script != 0
    7 -> s.font != null
    else -> false
}

/** Writes one attribute of a span (on = true keeps the probe's value, off clears it). */
private fun writeAttr(target: TextStyleSpan, probe: TextStyleSpan, key: Int, on: Boolean): TextStyleSpan = when (key) {
    0 -> target.copy(bold = on)
    1 -> target.copy(italic = on)
    2 -> target.copy(underline = on)
    3 -> target.copy(strike = on)
    4 -> if (on) target.copy(color = probe.color) else target.copy(color = -1L)
    5 -> if (on) target.copy(highlight = probe.highlight) else target.copy(highlight = 0L)
    6 -> if (on) target.copy(script = probe.script) else target.copy(script = 0)
    7 -> if (on) target.copy(font = probe.font) else target.copy(font = null)
    else -> target
}

/**
 * Toggles a boolean attribute over [range]. A collapsed selection toggles the
 * element default; a real selection adds a range span or removes the attribute
 * from the spans covering the range (bold / italic / underline / strike can be
 * explicitly "off" inside an element whose default is "on").
 */
fun toggleFormat(dto: TextDto, range: TextRange, mutate: (TextStyleSpan) -> TextStyleSpan): TextDto {
    val probe = mutate(TextStyleSpan(0, 0))
    val key = probeKey(probe)
    if (key < 0) return dto
    if (range.collapsed || range.min == range.max) {
        return when (key) {
            0 -> dto.copy(bold = !dto.bold)
            1 -> dto.copy(italic = !dto.italic)
            2 -> dto.copy(underline = !dto.underline)
            3 -> dto.copy(strike = !dto.strike)
            // Colour / highlight / font / script: no element-level toggle-off here.
            5 -> if (dto.highlight != 0L) dto.copy(highlight = 0L) else dto.copy(highlight = probe.highlight)
            else -> setFormat(dto, range, probe)
        }
    }
    val start = range.min.coerceIn(0, dto.text.length)
    val end = range.max.coerceIn(0, dto.text.length)
    if (start >= end) return dto
    val covering = dto.spans.filter { it.start <= start && it.end >= end }
    val on = covering.isNotEmpty() && covering.all { attrOn(it, key) }
    return if (on) {
        val updated = dto.spans.map { sp ->
            if (sp.start < end && sp.end > start) writeAttr(sp, probe, key, false) else sp
        }
        dto.copy(spans = updated)
    } else {
        val exact = dto.spans.firstOrNull { it.start == start && it.end == end }
        val next = if (exact != null) {
            dto.spans.map { if (it === exact) writeAttr(it, probe, key, true) else it }
        } else {
            dto.spans + writeAttr(TextStyleSpan(start, end), probe, key, true)
        }
        dto.copy(spans = next)
    }
}

/** Sets an attribute (never toggles) over the selection / element. */
fun setFormat(dto: TextDto, range: TextRange, span: TextStyleSpan): TextDto {
    if (range.collapsed || range.min == range.max) {
        return dto.copy(
            bold = span.bold ?: dto.bold,
            italic = span.italic ?: dto.italic,
            underline = span.underline ?: dto.underline,
            strike = span.strike ?: dto.strike,
            color = if (span.color >= 0) span.color else dto.color,
            highlight = if (span.highlight != 0L) span.highlight else dto.highlight,
            fontFamily = span.font ?: dto.fontFamily
        )
    }
    val start = range.min.coerceIn(0, dto.text.length)
    val end = range.max.coerceIn(0, dto.text.length)
    if (start >= end) return dto
    val exact = dto.spans.firstOrNull { it.start == start && it.end == end }
    val merged = exact?.let { mergeSpan(it, span) } ?: span.copy(start = start, end = end)
    val next = if (exact != null) dto.spans.map { if (it === exact) merged else it } else dto.spans + merged
    return dto.copy(spans = next)
}

private fun mergeSpan(a: TextStyleSpan, b: TextStyleSpan): TextStyleSpan = a.copy(
    bold = b.bold ?: a.bold,
    italic = b.italic ?: a.italic,
    underline = b.underline ?: a.underline,
    strike = b.strike ?: a.strike,
    color = if (b.color >= 0) b.color else a.color,
    highlight = if (b.highlight != 0L) b.highlight else a.highlight,
    script = if (b.script != 0) b.script else a.script,
    font = b.font ?: a.font
)

/** Floating formatting toolbar of the inline editor. */
@Composable
fun TextFormatBar(
    session: TextEditSession,
    onSession: (TextEditSession) -> Unit,
    onDone: () -> Unit
) {
    val t = session.current
    val range = session.value.selection
    var fontOpen by remember { mutableStateOf(false) }
    var sizeOpen by remember { mutableStateOf(false) }
    var colorOpen by remember { mutableStateOf(false) }
    var highlightOpen by remember { mutableStateOf(false) }
    var alignOpen by remember { mutableStateOf(false) }
    var lineOpen by remember { mutableStateOf(false) }
    var presetOpen by remember { mutableStateOf(false) }
    fun apply(dto: TextDto) = onSession(session.copy(current = dto))

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 8.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            FormatToggle(Icons.Rounded.FormatBold, "Bold", t.bold, spanAttrOn(t, range) { it.bold == true }) {
                apply(toggleFormat(t, range) { it.copy(bold = true) })
            }
            FormatToggle(Icons.Rounded.FormatItalic, "Italic", t.italic, spanAttrOn(t, range) { it.italic == true }) {
                apply(toggleFormat(t, range) { it.copy(italic = true) })
            }
            FormatToggle(Icons.Rounded.FormatUnderlined, "Underline", t.underline, spanAttrOn(t, range) { it.underline == true }) {
                apply(toggleFormat(t, range) { it.copy(underline = true) })
            }
            FormatToggle(Icons.Rounded.FormatStrikethrough, "Strikethrough", t.strike, spanAttrOn(t, range) { it.strike == true }) {
                apply(toggleFormat(t, range) { it.copy(strike = true) })
            }
            // Font family
            Box {
                FormatIcon(Icons.Rounded.TextFormat, "Font family", false) { fontOpen = true }
                DropdownMenu(expanded = fontOpen, onDismissRequest = { fontOpen = false }) {
                    listOf(
                        TextPresets.FONT_SANS to "Sans Serif",
                        TextPresets.FONT_SERIF to "Serif",
                        TextPresets.FONT_MONO to "Monospace"
                    ).forEach { (fam, label) ->
                        DropdownMenuItem(
                            text = { Text(label, fontFamily = when (fam) {
                                TextPresets.FONT_SERIF -> FontFamily.Serif
                                TextPresets.FONT_MONO -> FontFamily.Monospace
                                else -> FontFamily.SansSerif
                            }) },
                            onClick = { fontOpen = false; apply(setFormat(t, range, TextStyleSpan(0, 0, font = fam))) }
                        )
                    }
                }
            }
            // Size
            Box {
                FormatIcon(Icons.Rounded.FormatSize, "Font size", false) { sizeOpen = true }
                DropdownMenu(expanded = sizeOpen, onDismissRequest = { sizeOpen = false }) {
                    TextPresets.SIZES.forEach { s ->
                        DropdownMenuItem(
                            text = { Text("${s.toInt()} pt", fontSize = (s * 0.6f).coerceIn(11f, 24f).sp) },
                            onClick = { sizeOpen = false; apply(t.copy(size = s)) }
                        )
                    }
                }
            }
            // Colour
            Box {
                FormatIcon(Icons.Rounded.FormatColorText, "Text colour", false, tint = Color(t.color)) { colorOpen = true }
                DropdownMenu(expanded = colorOpen, onDismissRequest = { colorOpen = false }) {
                    Column(Modifier.padding(10.dp).width(200.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InkPalette.penColors.take(5).forEach { c ->
                                ColorDot(c) { colorOpen = false; apply(setFormat(t, range, TextStyleSpan(0, 0, color = c))) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InkPalette.penColors.drop(5).forEach { c ->
                                ColorDot(c) { colorOpen = false; apply(setFormat(t, range, TextStyleSpan(0, 0, color = c))) }
                            }
                        }
                    }
                }
            }
            // Highlight
            Box {
                FormatIcon(Icons.Rounded.FormatColorFill, "Highlight", t.highlight != 0L, tint = if (t.highlight != 0L) Color(t.highlight) else null) { highlightOpen = true }
                DropdownMenu(expanded = highlightOpen, onDismissRequest = { highlightOpen = false }) {
                    Column(Modifier.padding(10.dp).width(200.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InkPalette.highlighterColors.take(5).forEach { c ->
                                ColorDot(c) { highlightOpen = false; apply(setFormat(t, range, TextStyleSpan(0, 0, highlight = c or 0xFF000000))) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = {
                            highlightOpen = false
                            apply(t.copy(highlight = 0L, spans = t.spans.map { it.copy(highlight = 0L) }))
                        }) { Text("Remove highlight") }
                    }
                }
            }
            // Alignment
            Box {
                FormatIcon(
                    when (t.align) {
                        TextPresets.ALIGN_CENTER -> Icons.Rounded.FormatAlignCenter
                        TextPresets.ALIGN_RIGHT -> Icons.Rounded.FormatAlignRight
                        else -> Icons.Rounded.FormatAlignLeft
                    },
                    "Alignment", false
                ) { alignOpen = true }
                DropdownMenu(expanded = alignOpen, onDismissRequest = { alignOpen = false }) {
                    listOf(
                        TextPresets.ALIGN_LEFT to "Left", TextPresets.ALIGN_CENTER to "Center", TextPresets.ALIGN_RIGHT to "Right"
                    ).forEach { (a, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { alignOpen = false; apply(t.copy(align = a)) })
                    }
                }
            }
            // Direction (in the alignment menu? separate icon)
            FormatIcon(Icons.Rounded.FormatTextdirectionLToR, "Direction", t.direction == TextPresets.DIR_RTL) {
                apply(t.copy(direction = when (t.direction) {
                    TextPresets.DIR_AUTO -> TextPresets.DIR_LTR
                    TextPresets.DIR_LTR -> TextPresets.DIR_RTL
                    else -> TextPresets.DIR_AUTO
                }))
            }
            // Line spacing
            Box {
                FormatIcon(Icons.Rounded.FormatLineSpacing, "Line spacing", false) { lineOpen = true }
                DropdownMenu(expanded = lineOpen, onDismissRequest = { lineOpen = false }) {
                    listOf(1f to "Single", 1.15f to "1.15", 1.5f to "1.5", 2f to "Double").forEach { (m, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { lineOpen = false; apply(t.copy(lineSpacing = m)) })
                    }
                }
            }
            // Lists
            FormatIcon(Icons.Rounded.FormatListBulleted, "Bulleted list", false) {
                apply(insertLinePrefix(t, session.value, "• "))
            }
            FormatIcon(Icons.Rounded.FormatListNumbered, "Numbered list", false) {
                apply(insertLinePrefix(t, session.value, null))
            }
            // Presets
            Box {
                FormatIcon(Icons.Rounded.AutoFixHigh, "Text styles", false) { presetOpen = true }
                DropdownMenu(expanded = presetOpen, onDismissRequest = { presetOpen = false }) {
                    TextPresets.BUILT_IN.forEach { (name, size, style) ->
                        val (bold, italic, color) = style
                        DropdownMenuItem(
                            text = { Text(name, fontSize = (size * 0.55f).coerceIn(11f, 22f).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal) },
                            onClick = {
                                presetOpen = false
                                apply(t.copy(size = size, bold = bold, italic = italic, color = color))
                            }
                        )
                    }
                }
            }
            FormatIcon(Icons.Rounded.Check, "Done", true, tint = MaterialTheme.colorScheme.primary) { onDone() }
        }
    }
}

private fun spanAttrOn(t: TextDto, range: TextRange, attr: (TextStyleSpan) -> Boolean): Boolean {
    if (range.collapsed) return false
    return t.spans.any { it.start <= range.min && it.end >= range.max && attr(it) }
}

/** Prefixes every selected line with [prefix] (or numbers when null). */
private fun insertLinePrefix(dto: TextDto, value: TextFieldValue, prefix: String?): TextDto {
    val text = dto.text
    val sel = value.selection
    val lineStart = text.lastIndexOf('\n', (sel.min - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
    val lineEndIdx = text.indexOf('\n', sel.max.coerceAtMost(text.length)).let { if (it < 0) text.length else it }
    val line = text.substring(lineStart, lineEndIdx)
    val numbered = prefix == null
    val newLine = when {
        numbered -> {
            val prevLines = text.substring(0, lineStart).split('\n')
            val idx = prevLines.indexOfLast { it.isNotBlank() }
            val prevNum = prevLines.getOrNull(idx)?.trim()?.takeWhile { it.isDigit() }?.toIntOrNull()
            "${(prevNum ?: 0) + 1}. $line"
        }
        line.startsWith(prefix!!) -> line.removePrefix(prefix)
        else -> prefix + line
    }
    val newText = text.substring(0, lineStart) + newLine + text.substring(lineEndIdx)
    val shift = newLine.length - line.length
    return dto.copy(text = newText, spans = dto.spans.map { sp ->
        when {
            // Span starts after the edited line: move both ends.
            sp.start >= lineEndIdx -> sp.copy(start = sp.start + shift, end = sp.end + shift)
            // Span starts inside the line: keep start, grow/shrink the end.
            sp.start >= lineStart -> sp.copy(end = sp.end + shift)
            // Span starts before the line but reaches across its end (e.g. bold
            // from an earlier line continuing into this one): shift the end too.
            sp.end > lineEndIdx -> sp.copy(end = sp.end + shift)
            else -> sp
        }
    })
}

@Composable
private fun FormatToggle(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, elementOn: Boolean, spanOn: Boolean, onClick: () -> Unit) {
    FormatIcon(icon, label, elementOn || spanOn, onClick = onClick)
}

@Composable
private fun FormatIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    tint: Color? = null,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = tint ?: if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun ColorDot(color: Long, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(Color(color))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick)
    )
}
