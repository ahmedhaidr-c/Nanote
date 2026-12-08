package com.nanote.app.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LastPage
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.FirstPage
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nanote.app.R
import kotlin.math.roundToInt

/**
 * Quick page navigation: first / previous / page x of y (tap to type a number)
 * / next / last, plus a scrub slider. The thumbnail of the target page pops up
 * while scrubbing.
 */
@Composable
fun QuickNavBar(
    currentPage: Int,
    pageCount: Int,
    modifier: Modifier = Modifier,
    onTurn: (Int) -> Unit = {},
    onJump: (Int) -> Unit = {},
    thumb: (@Composable (Int) -> Unit)? = null
) {
    var jumpDialog by remember { mutableStateOf(false) }
    var scrub by remember { mutableFloatStateOf(currentPage.toFloat()) }
    var scrubbing by remember { mutableStateOf(false) }
    // Keep the slider in sync with the page indicator while the user is not
    // actively scrubbing (panning / flinging changes the current page).
    androidx.compose.runtime.LaunchedEffect(currentPage) {
        if (!scrubbing) scrub = currentPage.toFloat()
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
        shadowElevation = 8.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (scrubbing && thumb != null) {
                thumb(scrub.roundToInt().coerceIn(0, pageCount - 1))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                modifier = Modifier.height(46.dp)
            ) {
                IconButton(onClick = { onJump(0) }, modifier = Modifier.size(38.dp)) {
                    // FirstPage has no AutoMirrored variant in the icon library;
                    // the turn arrows (the ones actually mirroring matters for) are.
                    Icon(Icons.Rounded.FirstPage, contentDescription = stringResource(R.string.first_page))
                }
                IconButton(onClick = { onTurn(-1) }, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = stringResource(R.string.previous_page))
                }
                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    onClick = { jumpDialog = true }
                ) {
                    Text(
                        text = "${currentPage + 1} " + stringResource(R.string.page_of_total, pageCount),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                IconButton(onClick = { onTurn(1) }, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = stringResource(R.string.next_page))
                }
                IconButton(onClick = { onJump(pageCount - 1) }, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.LastPage, contentDescription = stringResource(R.string.last_page))
                }
                Slider(
                    value = scrub,
                    onValueChange = {
                        scrub = it
                        scrubbing = true
                    },
                    onValueChangeFinished = {
                        onJump(scrub.roundToInt().coerceIn(0, pageCount - 1))
                        scrubbing = false
                    },
                    valueRange = 0f..(pageCount - 1).coerceAtLeast(1).toFloat(),
                    modifier = Modifier
                        .width(150.dp)
                        .height(30.dp)
                )
            }
        }
    }

    if (jumpDialog) {
        var number by remember { mutableStateOf((currentPage + 1).toString()) }
        AlertDialog(
            onDismissRequest = { jumpDialog = false },
            title = { Text(stringResource(R.string.go_to_page)) },
            text = {
                OutlinedTextField(
                    value = number,
                    onValueChange = { v -> number = v.filter { it.isDigit() }.take(4) },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    jumpDialog = false
                    number.toIntOrNull()?.let { n -> onJump((n - 1).coerceIn(0, pageCount - 1)) }
                }) { Text(stringResource(R.string.go_to_page)) }
            },
            dismissButton = { TextButton(onClick = { jumpDialog = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
