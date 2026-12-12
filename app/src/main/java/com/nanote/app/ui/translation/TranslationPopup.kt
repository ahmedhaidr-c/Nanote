@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.nanote.app.ui.translation

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.translation.Languages
import com.nanote.app.translation.TranslationCoordinator
import com.nanote.app.translation.TranslationLanguage
import kotlin.math.roundToInt

/**
 * Floating, draggable, resizable translation window shown above the document
 * without closing it (NaNote Translation Engine UI).
 */
@Composable
fun TranslationPopupHost(
    coordinator: TranslationCoordinator,
    onInsertIntoNote: (String) -> Unit
) {
    val request by coordinator.popup.collectAsStateWithLifecycle()
    val state by coordinator.state.collectAsStateWithLifecycle()
    val confirmOnline by coordinator.confirmOnline.collectAsStateWithLifecycle()
    val providerId by coordinator.currentProvider.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tts = coordinator.tts

    if (request != null) {
        // Draggable + (tablet) resizable window state.
        var offsetX by remember { mutableStateOf(0f) }
        var offsetY by remember { mutableStateOf(0f) }
        // v2.3.8: keep configuration + density so the drag can be clamped to the screen.
        val config = LocalConfiguration.current
        val density = LocalDensity.current
        val wide = config.screenWidthDp >= 600
        var widthDp by remember { mutableStateOf(if (wide) 420f else 340f) }
        var heightDp by remember { mutableStateOf(if (wide) 380f else 320f) }

        // The user may correct the original text (e.g. OCR output) — every
        // re-translation must use this edited value, not the raw request.
        var originalText by remember(request) { mutableStateOf(state.original) }
        // Offered languages are provider-honest: only what the current
        // provider actually supports is selectable.
        val offered = remember(providerId) { coordinator.offeredLanguages() }

        Dialog(
            onDismissRequest = coordinator::close,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            ) {
                Surface(
                    modifier = Modifier
                        .width(widthDp.dp)
                        .heightIn(min = 180.dp, max = heightDp.dp)
                        .align(Alignment.TopCenter),
                    shape = MaterialTheme.shapes.extraLarge,
                    tonalElevation = 8.dp,
                    shadowElevation = 12.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(Modifier.padding(16.dp)) {
                        // ---- Header (draggable) ----
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(Unit) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        // v2.3.8: clamp the drag to the screen so the popup can never
                                        // be moved out of reach (top limited to 120dp).
                                        val maxX = config.screenWidthDp * density.density - 80f
                                        val maxY = config.screenHeightDp * density.density - 80f
                                        offsetX = (offsetX + drag.x).coerceIn(-maxX, maxX)
                                        offsetY = (offsetY + drag.y).coerceIn(-maxY, density.density * 120f)
                                    }
                                }
                        ) {
                            Icon(
                                Icons.Rounded.Translate, null,
                                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.translation_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = coordinator::close) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.close))
                            }
                        }

                        // ---- Online privacy gate ----
                        if (confirmOnline) {
                            Text(
                                stringResource(R.string.translation_online_notice),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = coordinator::declineOnline) { Text(stringResource(R.string.cancel)) }
                                TextButton(onClick = coordinator::acceptOnline) { Text(stringResource(R.string.translation_send)) }
                            }
                            return@Column
                        }

                        // ---- Language row ----
                        var srcPick by remember { mutableStateOf(false) }
                        var tgtPick by remember { mutableStateOf(false) }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            LanguageChip(
                                tag = state.detectedSource ?: state.source,
                                offered = offered,
                                expanded = srcPick,
                                onExpand = { srcPick = true },
                                onDismiss = { srcPick = false },
                                onPick = {
                                    srcPick = false
                                    coordinator.retranslate(it, state.target, editedOriginal = originalText)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    coordinator.swapAndRetranslate(
                                        editedOriginal = originalText,
                                        editedResult = state.translated
                                    )
                                },
                                enabled = state.translated != null
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, stringResource(R.string.translation_swap))
                            }
                            LanguageChip(
                                tag = state.target,
                                offered = offered,
                                expanded = tgtPick,
                                onExpand = { tgtPick = true },
                                onDismiss = { tgtPick = false },
                                onPick = {
                                    tgtPick = false
                                    coordinator.retranslate(
                                        state.detectedSource ?: state.source, it,
                                        editedOriginal = originalText
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        // ---- Original (editable, e.g. to correct OCR) ----
                        if (originalText.isNotBlank()) {
                            OutlinedTextField(
                                value = originalText,
                                onValueChange = { originalText = it },
                                label = { Text(stringResource(R.string.translation_original)) },
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    // Paragraph direction follows the SOURCE language.
                                    textAlign = if (Languages.isRtl(state.detectedSource ?: state.source)) TextAlign.Right else TextAlign.Left
                                ),
                                minLines = 1, maxLines = 4
                            )
                            Spacer(Modifier.height(8.dp))
                        }

                        // ---- Result / progress / error ----
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                        ) {
                            when {
                                state.loading -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.align(Alignment.Center)
                                ) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text(stringResource(R.string.translation_translating), style = MaterialTheme.typography.bodyMedium)
                                }
                                state.error != null -> Text(
                                    state.error!!,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                                state.translated != null -> Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            Languages.nameOf(state.target),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (tts.isAvailable(state.target)) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.VolumeUp, stringResource(R.string.translation_listen),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        state.translated!!,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            // Correct paragraph direction for Arabic/Persian/Urdu results
                                            // even when the app UI itself is English.
                                            textAlign = if (Languages.isRtl(state.target)) TextAlign.Right else TextAlign.Left
                                        ),
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }

                        // ---- Action row ----
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ActionIcon(Icons.Rounded.ContentCopy, stringResource(R.string.copy)) {
                                state.translated?.let {
                                    clipboard.setText(AnnotatedString(it))
                                    Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
                                }
                            }
                            ActionIcon(Icons.Rounded.Refresh, stringResource(R.string.translation_retry), enabled = !state.loading) {
                                coordinator.retranslate(
                                    state.detectedSource ?: state.source, state.target,
                                    editedOriginal = originalText
                                )
                            }
                            if (state.translated != null && tts.isAvailable(state.target)) {
                                ActionIcon(Icons.AutoMirrored.Rounded.VolumeUp, stringResource(R.string.translation_listen)) {
                                    tts.speak(state.translated!!, state.target)
                                }
                            }
                            ActionIcon(Icons.Rounded.Share, stringResource(R.string.share), enabled = state.translated != null) {
                                state.translated?.let {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, it)
                                    }
                                    context.startActivity(Intent.createChooser(send, null))
                                }
                            }
                            ActionIcon(Icons.AutoMirrored.Rounded.NoteAdd, stringResource(R.string.translation_insert_note), enabled = state.translated != null) {
                                state.translated?.let {
                                    onInsertIntoNote(it)
                                    Toast.makeText(context, context.getString(R.string.translation_inserted), Toast.LENGTH_SHORT).show()
                                    coordinator.close()
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Text(
                                coordinator.providerDisplayName(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // ---- Resize handle (tablets) ----
                        if (wide) {
                            Box(
                                Modifier
                                    .align(Alignment.End)
                                    .padding(top = 4.dp)
                                    .size(20.dp)
                                    .pointerInput(Unit) {
                                        detectDragGestures { change, drag ->
                                            change.consume()
                                            widthDp = (widthDp + drag.x / 2).coerceIn(340f, 640f)
                                            heightDp = (heightDp + drag.y / 2).coerceIn(280f, 560f)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.ExpandMore, stringResource(R.string.translation_resize),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageChip(
    tag: String,
    offered: List<TranslationLanguage>,
    expanded: Boolean,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier) {
        Surface(
            onClick = onExpand,
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    if (tag == "auto") stringResource(R.string.translation_auto)
                    else "${Languages.nameOf(tag)}${if (Languages.isRtl(tag)) " • RTL" else ""}",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(Icons.Rounded.ExpandMore, null, modifier = Modifier.size(16.dp))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
            offered.forEach { lang ->
                DropdownMenuItem(
                    text = { Text("${lang.englishName} — ${lang.nativeName}") },
                    onClick = { onPick(lang.tag) }
                )
            }
        }
    }
}

@Composable
private fun ActionIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, label, modifier = Modifier.size(20.dp))
    }
}
