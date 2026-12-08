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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ControlPointDuplicate
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FlipToBack
import androidx.compose.material.icons.rounded.FlipToFront
import androidx.compose.material.icons.rounded.JoinRight
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import com.nanote.app.util.InkPalette

/** Which actions the selection context bar should offer. */
data class SelectionActions(
    val canGroup: Boolean,
    val canUngroup: Boolean,
    val canConvertHandwriting: Boolean,
    val hasText: Boolean,
    val canPaste: Boolean,
    val handwritingBusy: Boolean = false,
    val askAiAvailable: Boolean = false,
    /** Exactly one image is selected (image actions). */
    val imageSelected: Boolean = false,
    val imageLocked: Boolean = false
)

/**
 * Floating context bar shown above the lasso selection (Notewise-style):
 * the actions depend on the kind of elements selected. It is a single
 * horizontally scrollable pill so it never overflows on phones.
 */
@Composable
fun SelectionContextBar(
    actions: SelectionActions,
    onDuplicate: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onPaste: () -> Unit,
    onDelete: () -> Unit,
    onGroup: () -> Unit,
    onUngroup: () -> Unit,
    onToFront: () -> Unit,
    onToBack: () -> Unit,
    onRecolor: (Long) -> Unit,
    onConvertHandwriting: () -> Unit,
    onCopyText: () -> Unit,
    onTranslate: () -> Unit,
    onStudy: (() -> Unit)? = null,
    onAskAi: (() -> Unit)?,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onCropImage: () -> Unit = {},
    onImageAppearance: () -> Unit = {},
    onReplaceImage: () -> Unit = {},
    onToggleLockImage: () -> Unit = {}
) {
    var colorMenu by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 8.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            BarIcon(Icons.Rounded.ControlPointDuplicate, stringResource(R.string.duplicate_selection), onDuplicate)
            BarIcon(Icons.Rounded.ContentCopy, stringResource(R.string.copy), onCopy)
            BarIcon(Icons.Rounded.ContentCut, stringResource(R.string.cut), onCut)
            if (actions.canPaste) {
                BarIcon(Icons.Rounded.ContentPaste, stringResource(R.string.paste), onPaste)
            }
            Box {
                BarIcon(Icons.Rounded.Palette, stringResource(R.string.change_color), onClick = { colorMenu = true })
                DropdownMenu(expanded = colorMenu, onDismissRequest = { colorMenu = false }) {
                    Column(modifier = Modifier.padding(10.dp).width(196.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InkPalette.penColors.take(5).forEach { c ->
                                RecolorSwatch(c) { colorMenu = false; onRecolor(c) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InkPalette.penColors.drop(5).forEach { c ->
                                RecolorSwatch(c) { colorMenu = false; onRecolor(c) }
                            }
                        }
                    }
                }
            }
            BarIcon(Icons.Rounded.FlipToFront, stringResource(R.string.bring_to_front), onToFront)
            BarIcon(Icons.Rounded.FlipToBack, stringResource(R.string.send_to_back), onToBack)
            if (actions.canGroup) {
                BarIcon(Icons.Rounded.JoinRight, stringResource(R.string.group_selection), onGroup)
            }
            if (actions.canUngroup) {
                BarIcon(Icons.Rounded.CallSplit, stringResource(R.string.ungroup_selection), onUngroup)
            }
            if (actions.imageSelected) {
                BarIcon(Icons.Rounded.Crop, stringResource(R.string.crop_image), onCropImage)
                BarIcon(Icons.Rounded.Tune, stringResource(R.string.image_appearance), onImageAppearance)
                BarIcon(Icons.Rounded.SwapHoriz, stringResource(R.string.replace_image), onReplaceImage)
            }
            if (actions.imageSelected || actions.hasText) {
                BarIcon(
                    if (actions.imageLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                    stringResource(if (actions.imageLocked) R.string.unlock else R.string.lock),
                    onToggleLockImage
                )
            }
            if (actions.canConvertHandwriting) {
                BarIcon(
                    Icons.Rounded.TextFields,
                    stringResource(R.string.handwriting_to_text),
                    if (actions.handwritingBusy) null else onConvertHandwriting,
                    enabled = !actions.handwritingBusy
                )
            }
            if (actions.hasText) {
                BarIcon(Icons.AutoMirrored.Rounded.TextSnippet, stringResource(R.string.copy_text), onCopyText)
                BarIcon(Icons.Rounded.Translate, stringResource(R.string.translate), onTranslate)
                if (onStudy != null) {
                    BarIcon(Icons.Rounded.School, stringResource(R.string.study_from_selection), onStudy)
                }
                if (actions.askAiAvailable && onAskAi != null) {
                    BarIcon(Icons.Rounded.AutoAwesome, stringResource(R.string.ask_ai), onAskAi)
                }
                BarIcon(Icons.Rounded.Share, stringResource(R.string.share), onShare)
            }
            BarIcon(Icons.Rounded.Delete, stringResource(R.string.delete_selection), onDelete, danger = true)
            BarIcon(Icons.Rounded.Close, stringResource(R.string.deselect), onDismiss)
        }
    }
}

@Composable
private fun BarIcon(
    icon: ImageVector,
    label: String,
    onClick: (() -> Unit)?,
    enabled: Boolean = true,
    danger: Boolean = false
) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        danger -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (onClick == null) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else Color.Transparent)
            .let { m -> if (onClick != null) m.clickable(enabled = enabled, onClick = onClick) else m }
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun RecolorSwatch(color: Long, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(Color(color))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(onClick = onClick)
    )
}
