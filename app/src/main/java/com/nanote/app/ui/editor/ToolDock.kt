@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.nanote.app.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import android.os.SystemClock
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.data.ShapePresetDto
import com.nanote.app.data.ToolSettings
import com.nanote.app.domain.EraserMode
import com.nanote.app.domain.LassoSettings
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import com.nanote.app.domain.LaserStyle
import com.nanote.app.domain.InkPoint
import com.nanote.app.domain.PenConfig
import com.nanote.app.domain.PenPresetDto
import com.nanote.app.domain.PenType
import com.nanote.app.domain.ShapeConfig
import com.nanote.app.domain.ShapeType
import com.nanote.app.ink.ShapeRenderer
import com.nanote.app.domain.StrokeDto
import com.nanote.app.domain.Tool
import com.nanote.app.ink.PagePainter
import com.nanote.app.util.InkPalette
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Floating Notewise-style toolbar
// ---------------------------------------------------------------------------

/** ids of the customizable dock tools. */
object DockTools {
    const val PEN = "PEN"
    const val HIGHLIGHTER = "HIGHLIGHTER"
    const val LASER = "LASER"
    const val ERASER = "ERASER"
    const val LASSO = "LASSO"
    const val TEXT = "TEXT"
    const val TEXT_SELECT = "TEXT_SELECT"
    const val SHAPE = "SHAPE"
    const val IMAGE = "IMAGE"
    val ALL = listOf(PEN, HIGHLIGHTER, LASER, ERASER, LASSO, TEXT, TEXT_SELECT, SHAPE, IMAGE)
}

/** Colours offered for the laser pointer. */
private val LASER_COLORS = listOf(
    0xFFFF453A, // red
    0xFFFF9F0A, // orange
    0xFFFFD60A, // yellow
    0xFF30D158, // green
    0xFF64D2FF, // cyan
    0xFF0A84FF, // blue
    0xFFFF375F, // pink
    0xFFFFFFFF  // white
)

private fun penTypeIcon(type: PenType): ImageVector = when (type) {
    PenType.BALLPOINT -> Icons.Rounded.Edit
    PenType.FOUNTAIN -> Icons.Rounded.Draw
    PenType.PENCIL -> Icons.Rounded.Create
    PenType.BRUSH -> Icons.Rounded.Brush
}

private fun penToolString(config: PenConfig): String = when (config.penType) {
    PenType.BALLPOINT -> "PEN"
    PenType.FOUNTAIN -> "PEN_FOUNTAIN"
    PenType.PENCIL -> "PEN_PENCIL"
    PenType.BRUSH -> "PEN_BRUSH"
}

/** Maximum gap between two taps that counts as a double-tap. */
private const val DOUBLE_TAP_MS = 360L

@Composable
fun FloatingToolbar(
    state: EditorUiState,
    zoom: ZoomState,
    collapsed: Boolean,
    atTop: Boolean,
    onCollapseChange: (Boolean) -> Unit,
    onSelectTool: (Tool) -> Unit,
    onConfigChange: (Tool, PenConfig) -> Unit,
    /** Eraser radius (lives in the universal stylus settings, not the pen config). */
    onEraserSizeChange: (Float) -> Unit = {},
    /** Bumped by stylus TOOL_SETTINGS actions — opens the current tool's panel. */
    settingsRequest: Int = 0,
    onShapeConfigChange: (ShapeConfig) -> Unit,
    onSaveShapePreset: (String) -> Unit,
    onApplyShapePreset: (ShapePresetDto) -> Unit,
    onDeleteShapePreset: (String) -> Unit,
    onImage: () -> Unit,
    onAddPage: () -> Unit,
    onDeletePage: () -> Unit,
    onTemplate: () -> Unit,
    onDeleteSelection: () -> Unit,
    onClearSelection: () -> Unit,
    onDuplicateSelection: () -> Unit,
    onRecolorSelection: (Long) -> Unit,
    onSelectionTextCopy: () -> Unit,
    onSelectionTextTranslate: () -> Unit,
    onSelectionTextAsk: (() -> Unit)?,
    onSelectionTextShare: () -> Unit,
    onToggleFavoriteColor: (Long) -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (PenPresetDto) -> Unit,
    onDeletePreset: (String) -> Unit,
    onToolbarOrderChange: (List<String>) -> Unit,
    onLaserDurationChange: (Int) -> Unit = {},
    onLaserStyleChange: (String) -> Unit = {},
    onLaserTrailChange: (Int) -> Unit = {},
    onLaserFadeChange: (Int) -> Unit = {},
    onLassoSettingsChange: (LassoSettings) -> Unit = {},
    onFingerModeChange: (String) -> Unit = {},
    onHighlighterStraight: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Which tool's settings panel is open (null = collapsed).
    var panelTool by remember { mutableStateOf<String?>(null) }
    // Stylus TOOL_SETTINGS action → open the active tool's settings panel.
    LaunchedEffect(settingsRequest) {
        if (settingsRequest > 0) {
            panelTool = when (state.tool) {
                Tool.PEN -> DockTools.PEN
                Tool.HIGHLIGHTER -> DockTools.HIGHLIGHTER
                Tool.LASER -> DockTools.LASER
                Tool.ERASER -> DockTools.ERASER
                Tool.LASSO -> DockTools.LASSO
                Tool.SHAPE -> DockTools.SHAPE
                else -> DockTools.PEN
            }
        }
    }
    var moreOpen by remember { mutableStateOf(false) }
    var customizeOpen by remember { mutableStateOf(false) }
    var colorMenuOpen by remember { mutableStateOf(false) }
    val currentTool = state.tool

    fun selectTool(t: Tool) {
        panelTool = null
        onSelectTool(t)
    }

    // ---- Collapsed mini dock ----
    if (collapsed) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(26.dp),
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = modifier
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(6.dp)
            ) {
                ToolbarIconButton(
                    icon = if (atTop) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                    contentDesc = stringResource(R.string.expand_toolbar),
                    onClick = { onCollapseChange(false) }
                )
                val cfg = state.penConfigs[Tool.PEN] ?: PenConfig()
                ToolbarToolButton(
                    icon = penTypeIcon(cfg.penType),
                    contentDesc = stringResource(R.string.pen),
                    selected = currentTool == Tool.PEN,
                    colorDot = cfg.color,
                    onClick = { selectTool(Tool.PEN) }
                )
                ToolbarIconButton(
                    icon = if (atTop) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDesc = stringResource(R.string.collapse_toolbar),
                    onClick = { onCollapseChange(true) }
                )
            }
        }
        return
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
    ) {
        // ---- Floating settings panels ----
        AnimatedVisibility(
            visible = panelTool != null,
            enter = fadeIn() + slideInVertically { if (atTop) -it / 3 else it / 3 },
            exit = fadeOut() + slideOutVertically { if (atTop) -it / 3 else it / 3 }
        ) {
            when (panelTool) {
                DockTools.PEN -> {
                    val cfg = state.penConfigs[Tool.PEN] ?: PenConfig()
                    PenSettingsPanel(
                        config = cfg,
                        presets = state.penPresets,
                        favoriteColors = state.favoriteColors,
                        onChange = { onConfigChange(Tool.PEN, it) },
                        onToggleFavorite = onToggleFavoriteColor,
                        onSavePreset = onSavePreset,
                        onApplyPreset = onApplyPreset,
                        onDeletePreset = onDeletePreset,
                        onClose = { panelTool = null }
                    )
                }
                DockTools.HIGHLIGHTER -> {
                    val cfg = state.penConfigs[Tool.HIGHLIGHTER] ?: PenConfig(0xFFFFE066, 16f)
                    HighlighterSettingsPanel(
                        config = cfg,
                        straight = state.hlStraight,
                        onChange = { onConfigChange(Tool.HIGHLIGHTER, it) },
                        onStraightChange = onHighlighterStraight,
                        onClose = { panelTool = null }
                    )
                }
                DockTools.LASSO -> LassoSettingsPanel(
                    settings = state.lassoSettings,
                    onChange = onLassoSettingsChange,
                    onClose = { panelTool = null }
                )
                DockTools.LASER -> {
                    val cfg = state.penConfigs[Tool.LASER] ?: PenConfig(0xFFFF453A, 6f)
                    LaserSettingsPanel(
                        config = cfg,
                        durationSec = state.laserDurationSec,
                        style = state.laserStyle,
                        trailDp = state.laserTrailDp,
                        fadeMs = state.laserFadeMs,
                        onChange = { onConfigChange(Tool.LASER, it) },
                        onDurationChange = onLaserDurationChange,
                        onStyleChange = onLaserStyleChange,
                        onTrailChange = onLaserTrailChange,
                        onFadeChange = onLaserFadeChange,
                        onClose = { panelTool = null }
                    )
                }
                DockTools.ERASER -> {
                    val cfg = state.penConfigs[Tool.ERASER] ?: PenConfig(0xFF000000, 14f)
                    EraserSettingsPanel(
                        config = cfg,
                        onChange = { onConfigChange(Tool.ERASER, it) },
                        onSizeChange = onEraserSizeChange,
                        onClose = { panelTool = null }
                    )
                }
                DockTools.SHAPE -> ShapeSettingsPanel(
                    config = state.shapeConfig,
                    presets = state.shapePresets,
                    onChange = onShapeConfigChange,
                    onSavePreset = onSaveShapePreset,
                    onApplyPreset = onApplyShapePreset,
                    onDeletePreset = onDeleteShapePreset,
                    onClose = { panelTool = null }
                )
            }
        }

        // ---- Main pill ----
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                // Customizable tool group
                state.toolbarTools.forEach { id ->
                    when (id) {
                        DockTools.PEN -> {
                            val cfg = state.penConfigs[Tool.PEN] ?: PenConfig()
                            val selected = currentTool == Tool.PEN
                            ToolbarToolButton(
                                icon = penTypeIcon(cfg.penType),
                                contentDesc = stringResource(R.string.pen),
                                selected = selected,
                                colorDot = cfg.color,
                                onClick = { selectTool(Tool.PEN) },
                                onOpenSettings = { panelTool = DockTools.PEN },
                                selectedNow = selected,
                                panelOpen = panelTool == DockTools.PEN,
                                onTogglePanel = { panelTool = if (panelTool == DockTools.PEN) null else DockTools.PEN }
                            )
                        }
                        DockTools.HIGHLIGHTER -> {
                            val cfg = state.penConfigs[Tool.HIGHLIGHTER] ?: PenConfig(0xFFFFE066, 16f)
                            val selected = currentTool == Tool.HIGHLIGHTER
                            ToolbarToolButton(
                                icon = Icons.Rounded.Highlight,
                                contentDesc = stringResource(R.string.highlighter),
                                selected = selected,
                                colorDot = cfg.color,
                                onClick = { selectTool(Tool.HIGHLIGHTER) },
                                onOpenSettings = { panelTool = DockTools.HIGHLIGHTER },
                                selectedNow = selected,
                                panelOpen = panelTool == DockTools.HIGHLIGHTER,
                                onTogglePanel = { panelTool = if (panelTool == DockTools.HIGHLIGHTER) null else DockTools.HIGHLIGHTER }
                            )
                        }
                        DockTools.LASER -> {
                            val cfg = state.penConfigs[Tool.LASER] ?: PenConfig(0xFFFF453A, 6f)
                            val selected = currentTool == Tool.LASER
                            ToolbarToolButton(
                                icon = Icons.Rounded.Flare,
                                contentDesc = stringResource(R.string.laser_pointer),
                                selected = selected,
                                colorDot = cfg.color,
                                onClick = { selectTool(Tool.LASER) },
                                onOpenSettings = { panelTool = DockTools.LASER },
                                selectedNow = selected,
                                panelOpen = panelTool == DockTools.LASER,
                                onTogglePanel = { panelTool = if (panelTool == DockTools.LASER) null else DockTools.LASER }
                            )
                        }
                        DockTools.ERASER -> {
                            val selected = currentTool == Tool.ERASER
                            ToolbarToolButton(
                                icon = Icons.Rounded.AutoFixHigh,
                                contentDesc = stringResource(R.string.eraser),
                                selected = selected,
                                onClick = { selectTool(Tool.ERASER) },
                                onOpenSettings = { panelTool = DockTools.ERASER },
                                selectedNow = selected,
                                panelOpen = panelTool == DockTools.ERASER,
                                onTogglePanel = { panelTool = if (panelTool == DockTools.ERASER) null else DockTools.ERASER }
                            )
                        }
                        DockTools.LASSO -> {
                            val selected = currentTool == Tool.LASSO
                            ToolbarToolButton(
                                icon = Icons.Rounded.Gesture,
                                contentDesc = stringResource(R.string.lasso),
                                selected = selected,
                                onClick = { selectTool(Tool.LASSO) },
                                onOpenSettings = { panelTool = DockTools.LASSO },
                                selectedNow = selected,
                                panelOpen = panelTool == DockTools.LASSO,
                                onTogglePanel = { panelTool = if (panelTool == DockTools.LASSO) null else DockTools.LASSO }
                            )
                        }
                        DockTools.TEXT -> ToolbarToolButton(
                            icon = Icons.Rounded.TextFields,
                            contentDesc = stringResource(R.string.text_tool),
                            selected = currentTool == Tool.TEXT,
                            onClick = { selectTool(Tool.TEXT) }
                        )
                        DockTools.TEXT_SELECT -> ToolbarToolButton(
                            icon = Icons.AutoMirrored.Rounded.TextSnippet,
                            contentDesc = stringResource(R.string.text_select_tool),
                            selected = currentTool == Tool.TEXT_SELECT,
                            onClick = { selectTool(Tool.TEXT_SELECT) }
                        )
                        DockTools.SHAPE -> {
                            val selected = currentTool == Tool.SHAPE
                            ToolbarToolButton(
                                icon = Icons.Rounded.CropSquare,
                                contentDesc = stringResource(R.string.shapes),
                                selected = selected,
                                iconContent = {
                                    ShapeGlyph(
                                        type = state.shapeConfig.shapeType,
                                        config = state.shapeConfig,
                                        tint = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = { selectTool(Tool.SHAPE) },
                                onOpenSettings = { panelTool = DockTools.SHAPE },
                                selectedNow = selected,
                                panelOpen = panelTool == DockTools.SHAPE,
                                onTogglePanel = { panelTool = if (panelTool == DockTools.SHAPE) null else DockTools.SHAPE }
                            )
                        }
                        DockTools.IMAGE -> ToolbarIconButton(
                            icon = Icons.Rounded.Image,
                            contentDesc = stringResource(R.string.insert_image),
                            onClick = onImage
                        )
                    }
                }

                ToolbarDivider()

                // More tools
                Box {
                    ToolbarIconButton(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDesc = stringResource(R.string.more_tools),
                        onClick = { moreOpen = true }
                    )
                    DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.finger_mode) + ": " + stringResource(
                                        when (state.stylus.fingerAction) {
                                            com.nanote.app.data.FingerAction.DRAW -> R.string.finger_draw
                                            com.nanote.app.data.FingerAction.IGNORE -> R.string.finger_ignore
                                            else -> R.string.finger_scroll
                                        }
                                    )
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    when (state.stylus.fingerAction) {
                                        com.nanote.app.data.FingerAction.DRAW -> Icons.Rounded.Gesture
                                        com.nanote.app.data.FingerAction.IGNORE -> Icons.Rounded.Block
                                        else -> Icons.Rounded.PanTool
                                    },
                                    null
                                )
                            },
                            onClick = {
                                moreOpen = false
                                onFingerModeChange(
                                    when (state.stylus.fingerAction) {
                                        com.nanote.app.data.FingerAction.DRAW -> com.nanote.app.data.FingerAction.SCROLL
                                        com.nanote.app.data.FingerAction.SCROLL -> com.nanote.app.data.FingerAction.IGNORE
                                        else -> com.nanote.app.data.FingerAction.DRAW
                                    }
                                )
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.hand_tool)) },
                            leadingIcon = { Icon(Icons.Rounded.PanTool, null) },
                            trailingIcon = if (currentTool == Tool.HAND) {
                                { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
                            } else null,
                            onClick = { moreOpen = false; selectTool(Tool.HAND) }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.zoom_in)) },
                            leadingIcon = { Icon(Icons.Rounded.ZoomIn, null) },
                            onClick = { moreOpen = false; zoom.zoomCenter(1.4f) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.zoom_out)) },
                            leadingIcon = { Icon(Icons.Rounded.ZoomOut, null) },
                            onClick = { moreOpen = false; zoom.zoomCenter(1f / 1.4f) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.fit_width)) },
                            leadingIcon = { Icon(Icons.Rounded.FitScreen, null) },
                            onClick = { moreOpen = false; zoom.fitWidth() }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_page)) },
                            leadingIcon = { Icon(Icons.Rounded.Add, null) },
                            onClick = { moreOpen = false; onAddPage() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete_page)) },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            enabled = state.pages.size > 1,
                            onClick = { moreOpen = false; onDeletePage() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.insert_image)) },
                            leadingIcon = { Icon(Icons.Rounded.Image, null) },
                            onClick = { moreOpen = false; onImage() }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.collapse_toolbar)) },
                            leadingIcon = {
                                Icon(
                                    if (atTop) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                    null
                                )
                            },
                            onClick = { moreOpen = false; onCollapseChange(true) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.customize_toolbar)) },
                            leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                            onClick = { moreOpen = false; customizeOpen = true }
                        )
                    }
                }

                ToolbarDivider()

                // Collapse grabber
                ToolbarIconButton(
                    icon = if (atTop) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDesc = stringResource(R.string.collapse_toolbar),
                    onClick = { onCollapseChange(true) }
                )
            }
        }
    }

    if (customizeOpen) {
        CustomizeToolbarSheet(
            currentOrder = state.toolbarTools,
            onSave = onToolbarOrderChange,
            onDismiss = { customizeOpen = false }
        )
    }
}

// ---------------------------------------------------------------------------
// Building blocks
// ---------------------------------------------------------------------------

@Composable
private fun ToolbarDivider() {
    Box(
        Modifier
            .width(1.dp)
            .height(26.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    )
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    contentDesc: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    val tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(icon, contentDescription = contentDesc, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/**
 * One tool button of the floating toolbar (Notewise behaviour):
 *  - tap selects the tool; tapping the already selected tool toggles its
 *    settings panel;
 *  - a double-tap on the same tool always opens its settings panel;
 *  - a long-press opens the settings panel as well;
 *  - a small color dot shows the tool's current ink color and a thin indicator
 *    under the icon shows that the settings panel is open.
 */
@Composable
private fun ToolbarToolButton(
    icon: ImageVector,
    contentDesc: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    colorDot: Long? = null,
    iconContent: (@Composable () -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    selectedNow: Boolean = selected,
    panelOpen: Boolean = false,
    onTogglePanel: (() -> Unit)? = null
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(com.nanote.app.ui.theme.Motion.Normal, easing = com.nanote.app.ui.theme.Motion.Standard),
        label = "toolBg"
    )
    val bump by animateFloatAsState(
        targetValue = if (selected && com.nanote.app.ui.theme.LocalMotion.current) 1.06f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "toolBump"
    )
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    // Double-tap detection without delaying single taps: the first tap acts
    // immediately, a second tap within the window opens the settings panel.
    var lastTapAt by remember { mutableLongStateOf(0L) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .graphicsLayer { scaleX = bump; scaleY = bump }
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .combinedClickableCompat(
                onClick = {
                    val now = SystemClock.uptimeMillis()
                    val doubleTap = now - lastTapAt < DOUBLE_TAP_MS
                    lastTapAt = now
                    when {
                        doubleTap && onOpenSettings != null -> onOpenSettings()
                        selectedNow && onTogglePanel != null -> onTogglePanel()
                        else -> onClick()
                    }
                },
                onLongClick = onLongClick ?: onOpenSettings
            )
            .semantics { contentDescription = contentDesc }
    ) {
        if (iconContent != null) {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { iconContent() }
        } else {
            Icon(icon, contentDescription = contentDesc, tint = tint, modifier = Modifier.size(22.dp))
        }
        if (colorDot != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(Color(colorDot))
                    .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
        // settings-panel-open indicator
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 3.dp)
                .size(width = 14.dp, height = 2.5.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (panelOpen) MaterialTheme.colorScheme.primary else Color.Transparent)
        )
    }
}

@Composable
private fun Modifier.combinedClickableCompat(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
): Modifier {
    return if (onLongClick != null) {
        this.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        this.clickable(onClick = onClick)
    }
}

/** Small vector preview of a shape type (toolbar icon + picker thumbnails). */
@Composable
fun ShapeGlyph(type: ShapeType, config: ShapeConfig, modifier: Modifier = Modifier, tint: Color? = null) {
    val color = tint ?: Color(config.color)
    Canvas(modifier.size(22.dp)) {
        drawIntoCanvas { c ->
            val w = size.width
            val h = size.height
            val cfg = config.copy(
                color = (color.toArgb().toLong() and 0xFFFFFFFFL) or (0xFFL shl 24),
                strokeWidth = 1.6f,
                filled = tint == null && config.filled
            )
            ShapeRenderer.draw(
                c.nativeCanvas, type,
                1.5f, 1.5f, w - 1.5f, h - 1.5f, cfg
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Settings panels
// ---------------------------------------------------------------------------

@Composable
private fun PanelSurface(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.padding(horizontal = 12.dp)
    ) {
        Box(Modifier.width(340.dp)) { content() }
    }
}

@Composable
private fun PanelHeader(title: String, onClose: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        ToolbarIconButton(icon = Icons.Rounded.Close, contentDesc = "", onClick = onClose)
    }
}

@Composable
private fun PenSettingsPanel(
    config: PenConfig,
    presets: List<PenPresetDto>,
    favoriteColors: List<Long>,
    onChange: (PenConfig) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (PenPresetDto) -> Unit,
    onDeletePreset: (String) -> Unit,
    onClose: () -> Unit
) {
    var colorPickerOpen by remember { mutableStateOf(false) }
    var presetNameOpen by remember { mutableStateOf(false) }

    PanelSurface {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .verticalScroll(rememberScrollState())
        ) {
            PanelHeader(title = stringResource(R.string.pen), onClose = onClose)

            // Pen type
            Text(
                stringResource(R.string.pen_type),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PenType.entries.forEach { type ->
                    val selected = config.penType == type
                    val label = stringResource(
                        when (type) {
                            PenType.BALLPOINT -> R.string.pen_ballpoint
                            PenType.FOUNTAIN -> R.string.pen_fountain
                            PenType.PENCIL -> R.string.pen_pencil
                            PenType.BRUSH -> R.string.pen_brush
                        }
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                            .clickable { onChange(config.copy(penType = type)) }
                            .padding(vertical = 8.dp)
                    ) {
                        Icon(
                            penTypeIcon(type),
                            contentDescription = label,
                            tint = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Colors
            ColorRow(
                colors = InkPalette.penColors,
                selected = config.color,
                onPick = { onChange(config.copy(color = it)) },
                onCustom = { colorPickerOpen = true },
                isFavorite = config.color in favoriteColors,
                onToggleFavorite = { onToggleFavorite(config.color) }
            )
            if (favoriteColors.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    favoriteColors.forEach { c ->
                        ColorSwatch(
                            color = c,
                            selected = config.color == c,
                            onClick = { onChange(config.copy(color = c)) }
                        )
                    }
                }
            }

            // Width + live preview
            StrokePreviewLabel(config = config, tool = penToolString(config), alpha = 255)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.stroke_width),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = config.size,
                    onValueChange = { onChange(config.copy(size = it)) },
                    valueRange = 0.5f..8f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "%.1f".format(config.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.8f, 1.6f, 2.4f, 4f, 6.5f).forEach { w ->
                    WidthChip(
                        label = "%.1f".format(w),
                        selected = (config.size - w).let { it > -0.15f && it < 0.15f },
                        onClick = { onChange(config.copy(size = w)) }
                    )
                }
            }

            // Presets
            if (presets.isNotEmpty()) {
                Text(
                    stringResource(R.string.presets),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    presets.forEach { p ->
                        val active = config.penType.name == p.penType &&
                            config.color == p.color &&
                            (config.size - p.size).let { it > -0.15f && it < 0.15f }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                )
                                .clickable { onApplyPreset(p) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(p.color))
                            )
                            Text(
                                p.name,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.delete),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .clickable { onDeletePreset(p.name) }
                                    .padding(2.dp)
                            )
                        }
                    }
                }
            }
            TextButton(onClick = { presetNameOpen = true }) {
                Icon(Icons.Rounded.Add, contentDescription = null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.save_preset))
            }
        }
    }

    if (colorPickerOpen) {
        ColorPickerDialog(
            initial = config.color,
            onDismiss = { colorPickerOpen = false },
            onPick = {
                colorPickerOpen = false
                onChange(config.copy(color = it))
            }
        )
    }
    if (presetNameOpen) {
        NameInputDialog(
            title = stringResource(R.string.save_preset),
            label = stringResource(R.string.preset_name),
            onDismiss = { presetNameOpen = false },
            onConfirm = {
                presetNameOpen = false
                onSavePreset(it)
            }
        )
    }
}

@Composable
private fun HighlighterSettingsPanel(
    config: PenConfig,
    onChange: (PenConfig) -> Unit,
    onClose: () -> Unit,
    straight: Boolean = false,
    onStraightChange: (Boolean) -> Unit = {}
) {
    var colorPickerOpen by remember { mutableStateOf(false) }
    PanelSurface {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .verticalScroll(rememberScrollState())
        ) {
            PanelHeader(title = stringResource(R.string.highlighter), onClose = onClose)

            ColorRow(
                colors = InkPalette.highlighterColors,
                selected = config.color,
                onPick = { onChange(config.copy(color = it)) },
                onCustom = { colorPickerOpen = true }
            )

            StrokePreviewLabel(config = config, tool = "HIGHLIGHTER", alpha = (config.opacity * 255).toInt())

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.stroke_width),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = config.size,
                    onValueChange = { onChange(config.copy(size = it)) },
                    valueRange = 8f..36f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "%.0f".format(config.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(8f, 16f, 24f, 36f).forEach { w ->
                    WidthChip(
                        label = "%.0f".format(w),
                        selected = (config.size - w).let { it > -0.6f && it < 0.6f },
                        onClick = { onChange(config.copy(size = w)) }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.opacity),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = config.opacity,
                    onValueChange = { onChange(config.copy(opacity = it)) },
                    valueRange = 0.15f..1f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "%d%%".format((config.opacity * 100).toInt()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Notewise-style straight marker: hold the pen still to straighten.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.hl_straight), style = MaterialTheme.typography.labelLarge)
                    Text(
                        stringResource(R.string.hl_straight_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = straight, onCheckedChange = onStraightChange)
            }
        }
    }
    if (colorPickerOpen) {
        ColorPickerDialog(
            initial = config.color,
            onDismiss = { colorPickerOpen = false },
            onPick = {
                colorPickerOpen = false
                onChange(config.copy(color = it))
            }
        )
    }
}

/** Lasso / selection preferences: selection mode, lasso shape, object types, snapping. */
@Composable
private fun LassoSettingsPanel(
    settings: LassoSettings,
    onChange: (LassoSettings) -> Unit,
    onClose: () -> Unit
) {
    PanelSurface {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .verticalScroll(rememberScrollState())
        ) {
            PanelHeader(title = stringResource(R.string.lasso), onClose = onClose)

            Text(stringResource(R.string.lasso_select_mode), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WidthChip(
                    label = stringResource(R.string.lasso_mode_replace),
                    selected = !settings.addMode && !settings.subtractMode,
                    onClick = { onChange(settings.copy(mode = LassoSettings.MODE_REPLACE)) }
                )
                WidthChip(
                    label = stringResource(R.string.lasso_mode_add),
                    selected = settings.addMode,
                    onClick = { onChange(settings.copy(mode = LassoSettings.MODE_ADD)) }
                )
                WidthChip(
                    label = stringResource(R.string.lasso_mode_subtract),
                    selected = settings.subtractMode,
                    onClick = { onChange(settings.copy(mode = LassoSettings.MODE_SUBTRACT)) }
                )
            }

            Text(stringResource(R.string.lasso_selection_mode), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WidthChip(
                    label = stringResource(R.string.lasso_partial),
                    selected = !settings.fullOnly,
                    onClick = { onChange(settings.copy(fullOnly = false)) }
                )
                WidthChip(
                    label = stringResource(R.string.lasso_full_only),
                    selected = settings.fullOnly,
                    onClick = { onChange(settings.copy(fullOnly = true)) }
                )
                WidthChip(
                    label = stringResource(if (settings.rectangle) R.string.lasso_rectangle else R.string.lasso_freeform),
                    selected = settings.rectangle,
                    onClick = { onChange(settings.copy(rectangle = !settings.rectangle)) }
                )
            }

            Text(stringResource(R.string.lasso_object_types), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    LassoSettings.KIND_PEN to R.string.lasso_kind_pen,
                    LassoSettings.KIND_HIGHLIGHTER to R.string.highlighter,
                    LassoSettings.KIND_SHAPE to R.string.shapes,
                    LassoSettings.KIND_TEXT to R.string.text_tool,
                    LassoSettings.KIND_IMAGE to R.string.insert_image
                ).forEach { (kind, label) ->
                    val on = kind in settings.types
                    FilterChip(
                        selected = on,
                        onClick = {
                            val next = if (on) settings.types - kind else settings.types + kind
                            onChange(settings.copy(types = next))
                        },
                        label = { Text(stringResource(label)) }
                    )
                }
            }

            LassoSwitch(stringResource(R.string.lasso_snap_align), stringResource(R.string.lasso_snap_hint), settings.snapToAlign) {
                onChange(settings.copy(snapToAlign = it))
            }
            LassoSwitch(stringResource(R.string.lasso_circle), stringResource(R.string.lasso_circle_hint), settings.circleToLasso) {
                onChange(settings.copy(circleToLasso = it))
            }
        }
    }
}

@Composable
private fun LassoSwitch(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Laser pointer settings: style, colour, size, tail length, linger time and fade. */
@Composable
private fun LaserSettingsPanel(
    config: PenConfig,
    durationSec: Int,
    style: String,
    trailDp: Int,
    fadeMs: Int,
    onChange: (PenConfig) -> Unit,
    onDurationChange: (Int) -> Unit,
    onStyleChange: (String) -> Unit,
    onTrailChange: (Int) -> Unit,
    onFadeChange: (Int) -> Unit,
    onClose: () -> Unit
) {
    var colorPickerOpen by remember { mutableStateOf(false) }
    PanelSurface {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .verticalScroll(rememberScrollState())
        ) {
            PanelHeader(title = stringResource(R.string.laser_pointer), onClose = onClose)

            // Live animated preview of the selected style.
            val color = Color(config.color)
            val transition = rememberInfiniteTransition(label = "laser")
            val phase by transition.animateFloat(
                initialValue = 0f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing)),
                label = "laserPhase"
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            ) {
                val w = size.width
                val h = size.height
                val base = config.size.dp.toPx()
                when (style) {
                    LaserStyle.DOT -> {
                        val x = w * (0.1f + 0.8f * phase)
                        val y = h * 0.5f + sin(phase * Math.PI.toFloat() * 2f) * h * 0.22f
                        val c = Offset(x, y)
                        drawCircle(color.copy(alpha = 0.25f), radius = base * 2.4f, center = c)
                        drawCircle(color.copy(alpha = 0.6f), radius = base * 1.4f, center = c)
                        drawCircle(Color.White.copy(alpha = 0.95f), radius = base * 0.65f, center = c)
                    }
                    LaserStyle.LINE -> {
                        // Comet: the last part of a sine path, fading towards the tail.
                        val segs = 36
                        val frac = ((trailDp - 60) / 540f).coerceIn(0.12f, 1f)
                        val count = (segs * frac).toInt().coerceAtLeast(4)
                        val t0 = phase
                        for (i in 0 until count) {
                            val ta = t0 - (count - i) * 0.012f
                            val tb = ta + 0.012f
                            val ax = w * (0.05f + 0.9f * ta); val ay = h * 0.5f + sin(ta * Math.PI.toFloat() * 2f) * h * 0.3f
                            val bx = w * (0.05f + 0.9f * tb); val by = h * 0.5f + sin(tb * Math.PI.toFloat() * 2f) * h * 0.3f
                            val a = ((i + 1f) / count).let { it * it }
                            val path = androidx.compose.ui.graphics.Path().apply { moveTo(ax, ay); lineTo(bx, by) }
                            drawPath(path, color.copy(alpha = 0.25f * a), style = Stroke(base * 3.2f, cap = StrokeCap.Round))
                            drawPath(path, color.copy(alpha = 0.65f * a), style = Stroke(base * 1.6f, cap = StrokeCap.Round))
                            drawPath(path, Color.White.copy(alpha = 0.95f * a), style = Stroke(base * 0.7f, cap = StrokeCap.Round))
                        }
                    }
                    else -> {
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(w * 0.08f, h * 0.6f)
                            cubicTo(w * 0.35f, h * 0.1f, w * 0.6f, h * 1.1f, w * 0.92f, h * 0.4f)
                        }
                        drawPath(path, color.copy(alpha = 0.22f), style = Stroke(base * 3.4f, cap = StrokeCap.Round))
                        drawPath(path, color.copy(alpha = 0.6f), style = Stroke(base * 1.9f, cap = StrokeCap.Round))
                        drawPath(path, Color.White.copy(alpha = 0.95f), style = Stroke(base * 0.9f, cap = StrokeCap.Round))
                    }
                }
            }

            Text(stringResource(R.string.laser_style), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WidthChip(stringResource(R.string.laser_style_dot), style == LaserStyle.DOT) { onStyleChange(LaserStyle.DOT) }
                WidthChip(stringResource(R.string.laser_style_line), style == LaserStyle.LINE) { onStyleChange(LaserStyle.LINE) }
                WidthChip(stringResource(R.string.laser_style_delay), style == LaserStyle.DELAY) { onStyleChange(LaserStyle.DELAY) }
            }

            ColorRow(
                colors = LASER_COLORS,
                selected = config.color,
                onPick = { onChange(config.copy(color = it)) },
                onCustom = { colorPickerOpen = true }
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.laser_dot_size), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(72.dp))
                Slider(value = config.size, onValueChange = { onChange(config.copy(size = it)) }, valueRange = 3f..14f, modifier = Modifier.weight(1f))
                Text("%.0f".format(config.size), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }

            if (style == LaserStyle.LINE) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.laser_trail_length), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(72.dp))
                    Slider(value = trailDp.toFloat(), onValueChange = { onTrailChange(it.toInt()) }, valueRange = 60f..600f, modifier = Modifier.weight(1f))
                    Text(stringResource(if (trailDp < 200) R.string.laser_short else if (trailDp < 400) R.string.laser_medium else R.string.laser_long), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (style != LaserStyle.DOT) {
                Text(stringResource(R.string.laser_stay_duration), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slider(value = durationSec.toFloat(), onValueChange = { onDurationChange(it.toInt()) }, valueRange = 1f..15f, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.laser_seconds, durationSec), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 5, 10).forEach { s ->
                        WidthChip(
                            label = stringResource(R.string.laser_seconds_short, s),
                            selected = durationSec == s,
                            onClick = { onDurationChange(s) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.laser_fade_duration), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(72.dp))
                    Slider(value = fadeMs.toFloat(), onValueChange = { onFadeChange(it.toInt()) }, valueRange = 150f..1500f, modifier = Modifier.weight(1f))
                    Text("${fadeMs / 1000.0f}s", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    if (colorPickerOpen) {
        ColorPickerDialog(
            initial = config.color,
            onDismiss = { colorPickerOpen = false },
            onPick = {
                colorPickerOpen = false
                onChange(config.copy(color = it))
            }
        )
    }
}

@Composable
private fun EraserSettingsPanel(
    config: PenConfig,
    onChange: (PenConfig) -> Unit,
    onSizeChange: (Float) -> Unit,
    onClose: () -> Unit
) {
    PanelSurface {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            PanelHeader(title = stringResource(R.string.eraser), onClose = onClose)

            Text(
                stringResource(R.string.eraser_mode),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EraserMode.entries.forEach { mode ->
                    val selected = config.eraserMode == mode
                    val label = stringResource(
                        if (mode == EraserMode.STROKE) R.string.stroke_eraser else R.string.precise_eraser
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                            .clickable { onChange(config.copy(eraserMode = mode)) }
                            .padding(vertical = 10.dp)
                    ) {
                        Icon(
                            if (mode == EraserMode.STROKE) Icons.Rounded.AutoFixHigh else Icons.Rounded.Create,
                            contentDescription = label,
                            tint = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = config.size.coerceIn(6f, 60f),
                    onValueChange = onSizeChange,
                    valueRange = 6f..60f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "%.0f".format(config.size.coerceIn(6f, 60f)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(6f, 14f, 24f, 40f).forEach { w ->
                    WidthChip(
                        label = "%.0f".format(w),
                        selected = (config.size - w).let { it > -0.6f && it < 0.6f },
                        onClick = { onSizeChange(w) }
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shape settings panel
// ---------------------------------------------------------------------------

@Composable
private fun ShapeSettingsPanel(
    config: ShapeConfig,
    presets: List<ShapePresetDto>,
    onChange: (ShapeConfig) -> Unit,
    onSavePreset: (String) -> Unit,
    onApplyPreset: (ShapePresetDto) -> Unit,
    onDeletePreset: (String) -> Unit,
    onClose: () -> Unit
) {
    var colorPickerOpen by remember { mutableStateOf(false) }
    var fillColorPickerOpen by remember { mutableStateOf(false) }
    var presetNameOpen by remember { mutableStateOf(false) }
    val shapeLabel = stringResource(shapeNameRes(config.shapeType))

    PanelSurface {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .verticalScroll(rememberScrollState())
        ) {
            PanelHeader(title = stringResource(R.string.shapes), onClose = onClose)

            // Live preview of the current shape with the current configuration
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            ) {
                drawIntoCanvas { c ->
                    val w = size.width
                    val h = size.height
                    ShapeRenderer.draw(
                        c.nativeCanvas, config.shapeType,
                        w * 0.2f, h * 0.18f, w * 0.8f, h * 0.82f, config
                    )
                }
            }
            Text(
                shapeLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )

            // Shape type grid (6 per row)
            val types = ShapeType.entries
            types.chunked(6).forEach { rowTypes ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    rowTypes.forEach { t ->
                        val sel = config.shapeType == t
                        val label = stringResource(shapeNameRes(t))
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (sel) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                )
                                .clickable { onChange(config.copy(type = t.name)) }
                                .padding(vertical = 8.dp)
                                .semantics { contentDescription = label }
                        ) {
                            ShapeGlyph(
                                type = t,
                                config = config.copy(strokeWidth = 1.6f),
                                tint = if (sel) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sel) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    // pad the last row
                    repeat(6 - rowTypes.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            // Outline color
            Text(
                stringResource(R.string.shape_outline_color),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ColorRow(
                colors = InkPalette.penColors,
                selected = config.color,
                onPick = { onChange(config.copy(color = it)) },
                onCustom = { colorPickerOpen = true }
            )

            // Outline width
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.stroke_width),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = config.strokeWidth,
                    onValueChange = { onChange(config.copy(strokeWidth = it)) },
                    valueRange = 1f..12f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "%.1f".format(config.strokeWidth),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1.5f, 2.5f, 4f, 6f, 9f).forEach { w ->
                    WidthChip(
                        label = "%.1f".format(w),
                        selected = (config.strokeWidth - w).let { it > -0.15f && it < 0.15f },
                        onClick = { onChange(config.copy(strokeWidth = w)) }
                    )
                }
            }

            // Fill toggle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(start = 12.dp, end = 4.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.shape_fill), style = MaterialTheme.typography.labelLarge)
                    Text(
                        stringResource(R.string.shape_fill_desc),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.filled && config.shapeType.hasFill,
                    enabled = config.shapeType.hasFill,
                    onCheckedChange = { onChange(config.copy(filled = it)) }
                )
            }

            if (config.filled && config.shapeType.hasFill) {
                Text(
                    stringResource(R.string.shape_fill_color),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ColorRow(
                    colors = InkPalette.penColors,
                    selected = config.fillColor,
                    onPick = { onChange(config.copy(fillColor = it)) },
                    onCustom = { fillColorPickerOpen = true }
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.shape_fill_opacity),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = config.fillOpacity,
                        onValueChange = { onChange(config.copy(fillOpacity = it)) },
                        valueRange = 0.08f..1f,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "%d%%".format((config.fillOpacity * 100).toInt()),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Presets
            if (presets.isNotEmpty()) {
                Text(
                    stringResource(R.string.presets),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    presets.forEach { p ->
                        val active = config.type == p.type && config.color == p.color &&
                            config.filled == p.filled && config.fillColor == p.fillColor &&
                            (config.strokeWidth - p.strokeWidth).let { it > -0.15f && it < 0.15f }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                )
                                .clickable { onApplyPreset(p) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            ShapeGlyph(
                                type = ShapeType.from(p.type),
                                config = ShapeConfig(
                                    p.type, p.color, 1.8f, p.filled, p.fillColor, p.fillOpacity
                                )
                            )
                            Text(
                                p.name,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.delete),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .clickable { onDeletePreset(p.name) }
                                    .padding(2.dp)
                            )
                        }
                    }
                }
            }
            TextButton(onClick = { presetNameOpen = true }) {
                Icon(Icons.Rounded.Add, contentDescription = null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.save_preset))
            }
        }
    }

    if (colorPickerOpen) {
        ColorPickerDialog(
            initial = config.color,
            onDismiss = { colorPickerOpen = false },
            onPick = { colorPickerOpen = false; onChange(config.copy(color = it)) }
        )
    }
    if (fillColorPickerOpen) {
        ColorPickerDialog(
            initial = config.fillColor,
            onDismiss = { fillColorPickerOpen = false },
            onPick = { fillColorPickerOpen = false; onChange(config.copy(fillColor = it)) }
        )
    }
    if (presetNameOpen) {
        NameInputDialog(
            title = stringResource(R.string.save_preset),
            label = stringResource(R.string.preset_name),
            onDismiss = { presetNameOpen = false },
            onConfirm = { presetNameOpen = false; onSavePreset(it) }
        )
    }
}

fun shapeNameRes(type: ShapeType): Int = when (type) {
    ShapeType.LINE -> R.string.shape_line
    ShapeType.ARROW -> R.string.shape_arrow
    ShapeType.RECT -> R.string.shape_rect
    ShapeType.ROUNDED_RECT -> R.string.shape_rounded_rect
    ShapeType.ELLIPSE -> R.string.shape_circle
    ShapeType.TRIANGLE -> R.string.shape_triangle
    ShapeType.RIGHT_TRIANGLE -> R.string.shape_right_triangle
    ShapeType.DIAMOND -> R.string.shape_diamond
    ShapeType.PENTAGON -> R.string.shape_pentagon
    ShapeType.HEXAGON -> R.string.shape_hexagon
    ShapeType.STAR -> R.string.shape_star
    ShapeType.PARALLELOGRAM -> R.string.shape_parallelogram
    ShapeType.TRAPEZOID -> R.string.shape_trapezoid
    ShapeType.HEART -> R.string.shape_heart
    ShapeType.SPEECH_BUBBLE -> R.string.shape_bubble
    ShapeType.CYLINDER -> R.string.shape_cylinder
    ShapeType.CUBE -> R.string.shape_cube
}

// ---------------------------------------------------------------------------
// Small shared pieces
// ---------------------------------------------------------------------------

@Composable
private fun ColorRow(
    colors: List<Long>,
    selected: Long,
    onPick: (Long) -> Unit,
    onCustom: () -> Unit,
    isFavorite: Boolean? = null,
    onToggleFavorite: (() -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        colors.take(9).forEach { c ->
            ColorSwatch(color = c, selected = selected == c, onClick = { onPick(c) })
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onCustom)
        ) {
            Icon(
                Icons.Rounded.Colorize,
                contentDescription = stringResource(R.string.color_picker),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
        }
        if (onToggleFavorite != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleFavorite)
            ) {
                Icon(
                    if (isFavorite == true) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = stringResource(R.string.favorite_color),
                    tint = if (isFavorite == true) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun ColorSwatch(color: Long, selected: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(Color(color))
            .clickable(onClick = onClick)
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(
                        if (color == 0xFFFFFFFFL || color == 0L) Color.Black else Color.White
                    )
            )
        }
    }
}

@Composable
private fun WidthChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Live ink preview drawn with the real page painter. */
@Composable
private fun StrokePreviewLabel(config: PenConfig, tool: String, alpha: Int) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
    ) {
        drawIntoCanvas { c ->
            val w = size.width
            val h = size.height
            val pts = ArrayList<InkPoint>(49)
            for (i in 0..48) {
                val t = i / 48f
                val x = w * 0.07f + w * 0.86f * t
                val wave = sin(t * Math.PI.toFloat() * 2f)
                val y = h * 0.52f + wave * h * 0.28f
                val pressure = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * Math.PI.toFloat()))
                pts.add(InkPoint(x, y, pressure, 0))
            }
            val scaleFactor = size.width / 170f
            PagePainter.drawPreviewStroke(
                c.nativeCanvas,
                StrokeDto(
                    id = "preview",
                    tool = tool,
                    color = config.color,
                    size = config.size * scaleFactor,
                    alpha = if (alpha in 1..254) alpha else 255,
                    points = pts
                )
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Dialogs
// ---------------------------------------------------------------------------

@Composable
private fun ColorPickerDialog(
    initial: Long,
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit
) {
    var r by remember { mutableIntStateOf(((initial shr 16) and 0xFF).toInt()) }
    var g by remember { mutableIntStateOf(((initial shr 8) and 0xFF).toInt()) }
    var b by remember { mutableIntStateOf((initial and 0xFF).toInt()) }

    fun pack(): Long = (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.color_picker)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(pack()))
                )
                val rows: List<Triple<String, Int, (Int) -> Unit>> = listOf(
                    Triple(stringResource(R.string.color_red), r) { r = it },
                    Triple(stringResource(R.string.color_green), g) { g = it },
                    Triple(stringResource(R.string.color_blue), b) { b = it }
                )
                rows.forEach { (label, value, setter) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(label, Modifier.width(28.dp), style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = value.toFloat(),
                            onValueChange = { setter(it.toInt()) },
                            valueRange = 0f..255f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(pack()) }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun NameInputDialog(
    title: String,
    label: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.trim()) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

// ---------------------------------------------------------------------------
// Toolbar customization (drag reorder + visibility + reset)
// ---------------------------------------------------------------------------

@Composable
private fun dockToolLabel(id: String): String = stringResource(
    when (id) {
        DockTools.PEN -> R.string.pen
        DockTools.HIGHLIGHTER -> R.string.highlighter
        DockTools.LASER -> R.string.laser_pointer
        DockTools.ERASER -> R.string.eraser
        DockTools.LASSO -> R.string.lasso
        DockTools.TEXT -> R.string.text_tool
        DockTools.TEXT_SELECT -> R.string.text_select_tool
        DockTools.SHAPE -> R.string.shapes
        DockTools.IMAGE -> R.string.insert_image
        else -> R.string.more_tools
    }
)

private fun dockToolIcon(id: String): ImageVector = when (id) {
    DockTools.PEN -> Icons.Rounded.Edit
    DockTools.HIGHLIGHTER -> Icons.Rounded.Highlight
    DockTools.LASER -> Icons.Rounded.Flare
    DockTools.ERASER -> Icons.Rounded.AutoFixHigh
    DockTools.LASSO -> Icons.Rounded.Gesture
    DockTools.TEXT -> Icons.Rounded.TextFields
    DockTools.TEXT_SELECT -> Icons.AutoMirrored.Rounded.TextSnippet
    DockTools.SHAPE -> Icons.Rounded.CropSquare
    DockTools.IMAGE -> Icons.Rounded.Image
    else -> Icons.Rounded.MoreHoriz
}

@Composable
private fun CustomizeToolbarSheet(
    currentOrder: List<String>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val order = remember { mutableStateListOf<String>().apply { addAll(currentOrder) } }
    val hidden = DockTools.ALL.filter { it !in order }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                stringResource(R.string.customize_toolbar),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                stringResource(R.string.customize_toolbar_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))

            order.forEach { id ->
                ReorderableToolRow(
                    id = id,
                    order = order,
                    onMove = { from, to ->
                        val item = order.removeAt(from)
                        order.add(to, item)
                        onSave(order.toList())
                    },
                    trailing = {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.remove_tool),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .clickable {
                                    order.remove(id)
                                    onSave(order.toList())
                                }
                                .padding(3.dp)
                        )
                    }
                )
            }

            if (hidden.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.hidden_tools),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                hidden.forEach { id ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                            .clickable {
                                order.add(id)
                                onSave(order.toList())
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            dockToolIcon(id),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            dockToolLabel(id),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.add_tool),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    order.clear()
                    order.addAll(ToolSettings.DEFAULT_TOOLBAR)
                    onSave(order.toList())
                }) { Text(stringResource(R.string.reset_toolbar)) }
            }
        }
    }
}

@Composable
private fun ReorderableToolRow(
    id: String,
    order: SnapshotStateList<String>,
    onMove: (Int, Int) -> Unit,
    trailing: @Composable () -> Unit
) {
    var elevated by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (elevated) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(
                Icons.Rounded.Tune,
                contentDescription = stringResource(R.string.drag_handle),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(22.dp)
                    .pointerInput(id) {
                        var acc = 0f
                        val rowH = 48.dp.toPx()
                        detectDragGesturesAfterLongPress(
                            onDragStart = { elevated = true },
                            onDragEnd = { elevated = false },
                            onDragCancel = { elevated = false },
                            onDrag = { change, amount ->
                                change.consume()
                                acc += amount.y
                                while (acc >= rowH * 0.85f) {
                                    val idx = order.indexOf(id)
                                    if (idx < order.size - 1) {
                                        onMove(idx, idx + 1)
                                        acc -= rowH * 0.85f
                                    } else break
                                }
                                while (acc <= -rowH * 0.85f) {
                                    val idx = order.indexOf(id)
                                    if (idx > 0) {
                                        onMove(idx, idx - 1)
                                        acc += rowH * 0.85f
                                    } else break
                                }
                            }
                        )
                    }
            )
            Icon(
                dockToolIcon(id),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Text(
                dockToolLabel(id),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            trailing()
        }
    }
}
