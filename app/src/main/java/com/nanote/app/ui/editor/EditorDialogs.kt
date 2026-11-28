@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.domain.PageTemplate
import com.nanote.app.domain.TextDto
import com.nanote.app.util.InkPalette

/** Dialog for creating or editing a text element. */
@Composable
fun TextElementDialog(
    initial: TextDto?,
    onDismiss: () -> Unit,
    onSave: (text: String, color: Long, size: Float) -> Unit
) {
    var text by remember { mutableStateOf(initial?.text ?: "") }
    var color by remember { mutableStateOf(initial?.color ?: InkPalette.penColors[0]) }
    var size by remember { mutableStateOf(initial?.size ?: 14f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) R.string.add_text else R.string.edit_text
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.text_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InkPalette.penColors.take(8).forEach { c ->
                        val selected = color == c
                        Box(
                            modifier = Modifier
                                .size(if (selected) 26.dp else 20.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .clickable { color = c }
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("A", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = size,
                        onValueChange = { size = it },
                        valueRange = 8f..40f,
                        modifier = Modifier.weight(1f)
                    )
                    Text("A", style = MaterialTheme.typography.titleLarge)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(text.trim(), color, size) },
                enabled = text.isNotBlank()
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** Template chooser for the current page: paper type, size and background color. */
@Composable
fun TemplateDialog(
    current: String,
    currentWidth: Float,
    currentHeight: Float,
    currentBg: Long,
    isPdfPage: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onSize: (Float, Float) -> Unit,
    onBgColor: (Long) -> Unit
) {
    // Paper sizes: name to (width, height) in PDF points.
    data class PaperSize(val label: String, val w: Float, val h: Float)
    val sizes = listOf(
        PaperSize("A4", 595f, 842f),
        PaperSize("A5", 420f, 595f),
        PaperSize("B5", 498f, 709f),
        PaperSize("Letter", 612f, 792f),
        PaperSize("Legal", 612f, 1008f)
    )
    val matchedSize = sizes.firstOrNull { kotlin.math.abs(it.w - currentWidth) < 1f && kotlin.math.abs(it.h - currentHeight) < 1f }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.template)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                listOf(
                    PageTemplate.BLANK to R.string.template_blank,
                    PageTemplate.LINED to R.string.template_lined,
                    PageTemplate.GRID to R.string.template_grid,
                    PageTemplate.DOTS to R.string.template_dots
                ).forEach { (tpl, label) ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (current == tpl.name) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        onClick = { onSelect(tpl.name) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            stringResource(label),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                if (!isPdfPage) {
                    // Paper size
                    Text(
                        stringResource(R.string.paper_size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        sizes.forEach { s ->
                            val selected = matchedSize?.label == s.label
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                onClick = { onSize(s.w, s.h) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    s.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp).fillMaxWidth(),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }

                    // Background color
                    Text(
                        stringResource(R.string.paper_color),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.nanote.app.ink.PagePainter.paperColors.forEach { c ->
                            val selected = c == currentBg || (currentBg < 0L && c == 0xFFFFFFFFL)
                            Box(
                                modifier = Modifier
                                    .size(if (selected) 30.dp else 26.dp)
                                    .clip(CircleShape)
                                    .background(Color(c))
                                    .clickable { onBgColor(c) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}

/** Bottom bar shown while strokes are selected via lasso. */
@Composable
fun SelectionBar(
    count: Int,
    onDelete: () -> Unit,
    onDeselect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.selection_n, count),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.delete_selection),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                IconButton(onClick = onDeselect) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.deselect),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}
