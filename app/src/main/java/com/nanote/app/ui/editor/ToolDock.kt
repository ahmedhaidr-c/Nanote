@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.nanote.app.domain.Tool
import com.nanote.app.util.InkPalette

@Composable
fun ToolDock(
    state: EditorUiState,
    onSelectTool: (Tool) -> Unit,
    onConfigChange: (Tool, Long, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val tool = state.tool
    val penConfig = state.penConfigs[Tool.PEN]
    val hlConfig = state.penConfigs[Tool.HIGHLIGHTER]
    val eraserSize = state.penConfigs[Tool.ERASER]?.size ?: 14f
    var shapeMenuOpen by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            // Config strip for the active tool
            AnimatedVisibility(visible = tool == Tool.PEN || tool == Tool.HIGHLIGHTER) {
                val isPen = tool == Tool.PEN
                val config = if (isPen) penConfig else hlConfig
                if (config != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val palette = if (isPen) InkPalette.penColors else InkPalette.highlighterColors
                            palette.forEach { c ->
                                val selected = config.color == c
                                Box(
                                    modifier = Modifier
                                        .size(if (selected) 26.dp else 20.dp)
                                        .clip(CircleShape)
                                        .background(Color(c))
                                        .border(
                                            width = if (selected) 2.5.dp else 0.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary
                                            else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable { onConfigChange(tool, c, config.size) },
                                    contentAlignment = Alignment.Center
                                ) {}
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "1pt",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = config.size,
                                onValueChange = { onConfigChange(tool, config.color, it) },
                                valueRange = if (isPen) 0.5f..8f else 8f..36f,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "36pt",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(visible = tool == Tool.ERASER) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Text(
                        "6pt",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = eraserSize,
                        onValueChange = { onConfigChange(Tool.ERASER, 0xFF000000, it) },
                        valueRange = 6f..40f,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "40pt",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Tools row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolButton(
                    icon = Icons.Rounded.Draw,
                    label = stringResource(R.string.pen),
                    selected = tool == Tool.PEN,
                    onClick = { onSelectTool(Tool.PEN) }
                )
                ToolButton(
                    icon = Icons.Rounded.Highlight,
                    label = stringResource(R.string.highlighter),
                    selected = tool == Tool.HIGHLIGHTER,
                    onClick = { onSelectTool(Tool.HIGHLIGHTER) }
                )
                ToolButton(
                    icon = Icons.Rounded.AutoFixHigh,
                    label = stringResource(R.string.eraser),
                    selected = tool == Tool.ERASER,
                    onClick = { onSelectTool(Tool.ERASER) }
                )
                ToolButton(
                    icon = Icons.Rounded.TextFields,
                    label = stringResource(R.string.text_tool),
                    selected = tool == Tool.TEXT,
                    onClick = { onSelectTool(Tool.TEXT) }
                )
                // shapes button with chooser
                val shapeSelected = tool in listOf(
                    Tool.SHAPE_LINE, Tool.SHAPE_RECT, Tool.SHAPE_CIRCLE, Tool.SHAPE_ARROW
                )
                Box {
                    ToolButton(
                        icon = when (tool) {
                            Tool.SHAPE_LINE -> Icons.Rounded.Remove
                            Tool.SHAPE_RECT -> Icons.Rounded.CropSquare
                            Tool.SHAPE_CIRCLE -> Icons.Rounded.Circle
                            Tool.SHAPE_ARROW -> Icons.Rounded.TrendingFlat
                            else -> Icons.Rounded.HorizontalRule
                        },
                        label = stringResource(R.string.shapes),
                        selected = shapeSelected,
                        onClick = { shapeMenuOpen = true }
                    )
                    DropdownMenu(
                        expanded = shapeMenuOpen,
                        onDismissRequest = { shapeMenuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.shape_line)) },
                            leadingIcon = { Icon(Icons.Rounded.Remove, null) },
                            onClick = { shapeMenuOpen = false; onSelectTool(Tool.SHAPE_LINE) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.shape_rect)) },
                            leadingIcon = { Icon(Icons.Rounded.CropSquare, null) },
                            onClick = { shapeMenuOpen = false; onSelectTool(Tool.SHAPE_RECT) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.shape_circle)) },
                            leadingIcon = { Icon(Icons.Rounded.Circle, null) },
                            onClick = { shapeMenuOpen = false; onSelectTool(Tool.SHAPE_CIRCLE) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.shape_arrow)) },
                            leadingIcon = { Icon(Icons.Rounded.TrendingFlat, null) },
                            onClick = { shapeMenuOpen = false; onSelectTool(Tool.SHAPE_ARROW) }
                        )
                    }
                }
                ToolButton(
                    icon = Icons.Rounded.Gesture,
                    label = stringResource(R.string.lasso),
                    selected = tool == Tool.LASSO,
                    onClick = { onSelectTool(Tool.LASSO) }
                )
            }
        }
    }
}

@Composable
private fun ToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        androidx.compose.ui.graphics.Color.Transparent
    }
    val tint = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            maxLines = 1
        )
    }
}
