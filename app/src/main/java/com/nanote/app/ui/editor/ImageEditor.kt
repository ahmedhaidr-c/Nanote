@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.domain.CropInfo
import com.nanote.app.domain.CropRect
import com.nanote.app.domain.ImageDto
import com.nanote.app.ink.PagePainter
import com.nanote.app.util.InkPalette
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import androidx.compose.foundation.gestures.detectDragGestures

/**
 * Non-destructive crop editor: rectangular / oval / freeform crop with a live
 * preview. The source file is never modified — the crop is stored in
 * normalized coordinates and applied while rendering.
 */
@Composable
fun ImageCropDialog(
    image: ImageDto,
    bitmap: Bitmap?,
    onDismiss: () -> Unit,
    onApply: (CropInfo?) -> Unit
) {
    var mode by remember { mutableStateOf(image.crop?.mode ?: CropInfo.MODE_RECT) }
    var rect by remember {
        mutableStateOf(image.crop?.rect ?: CropRect(0.08f, 0.08f, 0.92f, 0.92f))
    }
    var polygon by remember { mutableStateOf(image.crop?.polygon ?: emptyList()) }
    var drawing by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.crop_image)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ImageCropChip(stringResource(R.string.crop_rect), mode == CropInfo.MODE_RECT) { mode = CropInfo.MODE_RECT }
                    ImageCropChip(stringResource(R.string.crop_oval), mode == CropInfo.MODE_OVAL) { mode = CropInfo.MODE_OVAL }
                    ImageCropChip(stringResource(R.string.crop_freeform), mode == CropInfo.MODE_FREEFORM) { mode = CropInfo.MODE_FREEFORM }
                }

                val bmp = bitmap
                if (bmp == null) {
                    Text(stringResource(R.string.image_unavailable), color = MaterialTheme.colorScheme.error)
                } else {
                    val aspect = bmp.width.toFloat() / bmp.height.toFloat()
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                            .pointerInput(mode, bmp) {
                                if (mode == CropInfo.MODE_FREEFORM) {
                                    detectDragGestures(
                                        onDragStart = { drawing = true; polygon = emptyList() },
                                        onDragEnd = {
                                            drawing = false
                                            if (polygon.size >= 3) polygon = polygon
                                        },
                                        onDragCancel = { drawing = false }
                                    ) { change, _ ->
                                        change.consume()
                                        val box = imageBox(size.width.toFloat(), size.height.toFloat(), aspect)
                                        val nx = ((change.position.x - box.left) / box.width).coerceIn(0f, 1f)
                                        val ny = ((change.position.y - box.top) / box.height).coerceIn(0f, 1f)
                                        polygon = polygon + com.nanote.app.domain.InkPoint(nx, ny)
                                    }
                                } else {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val box = imageBox(size.width.toFloat(), size.height.toFloat(), aspect)
                                        val dx = dragAmount.x / box.width
                                        val dy = dragAmount.y / box.height
                                        val pos = change.position
                                        val l = box.left + rect.l * box.width
                                        val t = box.top + rect.t * box.height
                                        val r = box.left + rect.r * box.width
                                        val b = box.top + rect.b * box.height
                                        val handle = 22.dp.toPx()
                                        fun near(x: Float, y: Float) = abs(pos.x - x) < handle && abs(pos.y - y) < handle
                                        rect = when {
                                            near(l, t) -> CropRect((rect.l + dx).coerceIn(0f, rect.r - 0.05f), (rect.t + dy).coerceIn(0f, rect.b - 0.05f), rect.r, rect.b)
                                            near(r, b) -> CropRect(rect.l, rect.t, (rect.r + dx).coerceIn(rect.l + 0.05f, 1f), (rect.b + dy).coerceIn(rect.t + 0.05f, 1f))
                                            near(r, t) -> CropRect(rect.l, (rect.t + dy).coerceIn(0f, rect.b - 0.05f), (rect.r + dx).coerceIn(rect.l + 0.05f, 1f), rect.b)
                                            near(l, b) -> CropRect((rect.l + dx).coerceIn(0f, rect.r - 0.05f), rect.t, rect.r, (rect.b + dy).coerceIn(rect.t + 0.05f, 1f))
                                            pos.x > l && pos.x < r && pos.y > t && pos.y < b -> {
                                                val w = rect.r - rect.l
                                                val h = rect.b - rect.t
                                                val nl = (rect.l + dx).coerceIn(0f, 1f - w)
                                                val nt = (rect.t + dy).coerceIn(0f, 1f - h)
                                                CropRect(nl, nt, nl + w, nt + h)
                                            }
                                            else -> rect
                                        }
                                    }
                                }
                            }
                    ) {
                        val box = imageBox(size.width.toFloat(), size.height.toFloat(), aspect)
                        drawRect(Color.White, topLeft = Offset(box.left, box.top), size = androidx.compose.ui.geometry.Size(box.width, box.height))
                        drawImage(
                            bmp.asImageBitmap(),
                            dstOffset = androidx.compose.ui.unit.IntOffset(box.left.toInt(), box.top.toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(box.width.toInt().coerceAtLeast(1), box.height.toInt().coerceAtLeast(1))
                        )
                        val accent = Color(0xFF2563EB)
                        if (mode == CropInfo.MODE_FREEFORM) {
                            if (polygon.size >= 2) {
                                val path = Path()
                                path.moveTo(box.left + polygon[0].x * box.width, box.top + polygon[0].y * box.height)
                                polygon.drop(1).forEach { path.lineTo(box.left + it.x * box.width, box.top + it.y * box.height) }
                                drawPath(path, accent, style = Stroke(2.dp.toPx()))
                            }
                            // Dim everything outside the polygon.
                            if (polygon.size >= 3) {
                                val overlay = Path().apply {
                                    addRect(Rect(0f, 0f, size.width, size.height))
                                    val poly = Path().apply {
                                        moveTo(box.left + polygon[0].x * box.width, box.top + polygon[0].y * box.height)
                                        polygon.drop(1).forEach { lineTo(box.left + it.x * box.width, box.top + it.y * box.height) }
                                        close()
                                    }
                                    addPath(poly)
                                    fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                                }
                                drawPath(overlay, Color.Black.copy(alpha = 0.45f))
                            }
                        } else {
                            val l = box.left + rect.l * box.width
                            val t = box.top + rect.t * box.height
                            val r = box.left + rect.r * box.width
                            val b = box.top + rect.b * box.height
                            // dim outside
                            drawRect(Color.Black.copy(alpha = 0.45f), topLeft = Offset(0f, 0f), size = androidx.compose.ui.geometry.Size(box.left, size.height))
                            drawRect(Color.Black.copy(alpha = 0.45f), topLeft = Offset(box.right, 0f), size = androidx.compose.ui.geometry.Size(size.width - box.right, size.height))
                            drawRect(Color.Black.copy(alpha = 0.45f), topLeft = Offset(box.left, 0f), size = androidx.compose.ui.geometry.Size(box.width, t))
                            drawRect(Color.Black.copy(alpha = 0.45f), topLeft = Offset(box.left, b), size = androidx.compose.ui.geometry.Size(box.width, box.bottom - b))
                            if (mode == CropInfo.MODE_OVAL) {
                                drawOval(accent, topLeft = Offset(l, t), size = androidx.compose.ui.geometry.Size(r - l, b - t), style = Stroke(2.dp.toPx()))
                            } else {
                                drawRect(accent, topLeft = Offset(l, t), size = androidx.compose.ui.geometry.Size(r - l, b - t), style = Stroke(2.dp.toPx()))
                            }
                            // corner handles
                            listOf(l to t, r to t, r to b, l to b).forEach { (hx, hy) ->
                                drawRect(Color.White, topLeft = Offset(hx - 7.dp.toPx(), hy - 7.dp.toPx()), size = androidx.compose.ui.geometry.Size(14.dp.toPx(), 14.dp.toPx()))
                                drawRect(accent, topLeft = Offset(hx - 7.dp.toPx(), hy - 7.dp.toPx()), size = androidx.compose.ui.geometry.Size(14.dp.toPx(), 14.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                            }
                        }
                    }
                    Text(
                        stringResource(
                            if (mode == CropInfo.MODE_FREEFORM) R.string.crop_freeform_hint else R.string.crop_rect_hint
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = bitmap != null && (mode == CropInfo.MODE_FREEFORM && polygon.size >= 3 || mode != CropInfo.MODE_FREEFORM),
                onClick = {
                    onApply(
                        when (mode) {
                            CropInfo.MODE_FREEFORM -> CropInfo(CropInfo.MODE_FREEFORM, polygon = polygon)
                            else -> CropInfo(mode, rect = rect)
                        }
                    )
                }
            ) { Text(stringResource(R.string.apply)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onApply(null) }) { Text(stringResource(R.string.reset_crop)) }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        }
    )
}

/** Letterboxed area of the image inside the editor canvas. */
private fun imageBox(canvasW: Float, canvasH: Float, aspect: Float): Rect {
    val w: Float
    val h: Float
    if (canvasW / canvasH > aspect) {
        h = canvasH
        w = h * aspect
    } else {
        w = canvasW
        h = w / aspect
    }
    val left = (canvasW - w) / 2f
    val top = (canvasH - h) / 2f
    return Rect(left, top, left + w, top + h)
}

@Composable
private fun ImageCropChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        onClick = onClick
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

/** Floating appearance panel for the selected image (opacity, corners, border). */
@Composable
fun ImageSettingsPanel(
    image: ImageDto,
    onChange: (ImageDto) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 10.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.padding(horizontal = 12.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .width(300.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.image_appearance), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
            }
            SliderRow(stringResource(R.string.opacity), image.opacity, 0.1f..1f, percent = true) { onChange(image.copy(opacity = it)) }
            SliderRow(stringResource(R.string.corner_radius), image.cornerRadius, 0f..60f) { onChange(image.copy(cornerRadius = it)) }
            SliderRow(stringResource(R.string.border_width), image.borderWidth, 0f..8f) { onChange(image.copy(borderWidth = it)) }
            if (image.borderWidth > 0f) {
                Text(stringResource(R.string.border_color), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (InkPalette.penColors + 0xFFFFFFFF).take(9).forEach { c ->
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(c))
                                .border(
                                    if (image.borderColor == c) 2.dp else 1.dp,
                                    if (image.borderColor == c) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(50)
                                )
                                .clickable { onChange(image.copy(borderColor = c)) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ImageCropChip(stringResource(R.string.border_solid), !image.isDashedBorder) { onChange(image.copy(borderStyle = "SOLID")) }
                    ImageCropChip(stringResource(R.string.border_dashed), image.isDashedBorder) { onChange(image.copy(borderStyle = "DASHED")) }
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    // v2.3.8: the value column used to print value×100 for every row, which was
    // nonsense for non-percentage rows (a 30 dp corner radius showed as "3000").
    // Only rows marked percent=true (opacity) scale by 100 now; the rest print
    // the raw value with one decimal.
    percent: Boolean = false,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(84.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        val text = if (percent) "%.0f".format(value * 100) else "%.1f".format(value)
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(32.dp))
    }
}

/** Bottom sheet choosing where a new image comes from. */
@Composable
fun ImageSourceSheet(
    onDismiss: () -> Unit,
    onGallery: () -> Unit,
    onCamera: () -> Unit,
    onClipboard: () -> Unit
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(stringResource(R.string.insert_image), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            ImageSourceRow(Icons.Rounded.PhotoLibrary, stringResource(R.string.image_gallery), stringResource(R.string.image_gallery_hint), onGallery)
            ImageSourceRow(Icons.Rounded.PhotoCamera, stringResource(R.string.image_camera), stringResource(R.string.image_camera_hint), onCamera)
            ImageSourceRow(Icons.Rounded.ContentPaste, stringResource(R.string.image_clipboard), stringResource(R.string.image_clipboard_hint), onClipboard)
        }
    }
}

@Composable
private fun ImageSourceRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    hint: String,
    onClick: () -> Unit
) {
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            androidx.compose.material3.Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
