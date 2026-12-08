@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.study

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.data.db.NotebookEntity
import com.nanote.app.learning.StudyHomeViewModel
import com.nanote.app.learning.StudyInputBuffer
import java.text.DateFormat
import java.util.Date

/**
 * Study hub — quick entry points to build a deck from an existing note, an
 * existing PDF, an imported file (pdf/docx/pptx/txt) or pasted text, plus all
 * generated decks with counts, due status and mastery statistics.
 */
@Composable
fun StudyHomeScreen(
    onGenerate: () -> Unit,
    onOpenPractice: (Long) -> Unit,
    onOpenReview: (Long) -> Unit,
    onOpenBrowse: (Long) -> Unit,
    onOpenSelfTest: () -> Unit,
    vm: StudyHomeViewModel = hiltViewModel()
) {
    val decks by vm.decks.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    var deleteTarget by remember { mutableStateOf<Long?>(null) }
    // Which source-picker sheet is open (null = closed).
    var pickNotesOpen by remember { mutableStateOf(false) }
    var pickPdfsOpen by remember { mutableStateOf(false) }
    var pasteOpen by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { StudyInputBuffer.pushFile(it); onGenerate() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.study_title)) },
                actions = {
                    IconButton(onClick = onOpenSelfTest) {
                        Icon(Icons.Rounded.AutoAwesome, stringResource(R.string.study_selftest))
                    }
                }
            )
        },
        floatingActionButton = {
            androidx.compose.material3.FloatingActionButton(onClick = { pickNotesOpen = true }) {
                Icon(Icons.Rounded.Add, stringResource(R.string.study_new_deck))
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---- quick source actions ----
            item {
                Text(
                    stringResource(R.string.study_create_deck),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickSourceCard(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        title = stringResource(R.string.study_from_notes),
                        modifier = Modifier.weight(1f)
                    ) { pickNotesOpen = true }
                    QuickSourceCard(
                        icon = Icons.Rounded.PictureAsPdf,
                        title = stringResource(R.string.study_from_pdfs),
                        modifier = Modifier.weight(1f)
                    ) { pickPdfsOpen = true }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickSourceCard(
                        icon = Icons.Rounded.Description,
                        title = stringResource(R.string.study_import_file),
                        modifier = Modifier.weight(1f)
                    ) {
                        filePicker.launch(
                            arrayOf(
                                "application/pdf",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                "text/plain",
                                "text/*"
                            )
                        )
                    }
                    QuickSourceCard(
                        icon = Icons.Rounded.EditNote,
                        title = stringResource(R.string.study_paste_text),
                        modifier = Modifier.weight(1f)
                    ) { pasteOpen = true }
                }
            }
            // ---- global statistics ----
            item {
                val s = stats
                if (s != null && s.total > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(16.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StatColumn(stringResource(R.string.study_cards_total), s.total.toString())
                            StatColumn(stringResource(R.string.study_due), s.due.toString())
                            StatColumn(stringResource(R.string.study_mastered), s.matured.toString())
                            StatColumn(stringResource(R.string.study_hard_cards), s.hard.toString())
                        }
                    }
                }
            }
            // ---- decks ----
            if (decks.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Rounded.School, null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.height(64.dp).width(64.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(R.string.study_no_decks), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.study_no_decks_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = { pickNotesOpen = true }) {
                            Text(stringResource(R.string.study_generate))
                        }
                        Spacer(Modifier.height(28.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.study_engine_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(decks.size) { i ->
                    val d = decks[i]
                    DeckCard(
                        title = d.title,
                        source = d.sourceName,
                        createdAt = d.createdAt,
                        cards = d.cardCount,
                        quiz = d.quizCount,
                        flashcards = d.flashcardCount,
                        due = d.dueCount,
                        mastered = d.masteredCount,
                        hasQuiz = d.quizCount > 0,
                        hasFlashcards = d.flashcardCount > 0,
                        onPractice = { onOpenPractice(d.id) },
                        onReview = { onOpenReview(d.id) },
                        onBrowse = { onOpenBrowse(d.id) },
                        onDelete = { deleteTarget = d.id }
                    )
                }
            }
        }
    }

    // ---- source picker sheets ----
    if (pickNotesOpen) {
        SourcePickerSheet(
            title = stringResource(R.string.study_from_notes),
            emptyText = stringResource(R.string.study_no_notebooks),
            items = sources.first,
            onDismiss = { pickNotesOpen = false },
            onPick = {
                StudyInputBuffer.pushNotebook(it.id, isPdf = false)
                pickNotesOpen = false
                onGenerate()
            }
        )
    }
    if (pickPdfsOpen) {
        SourcePickerSheet(
            title = stringResource(R.string.study_from_pdfs),
            emptyText = stringResource(R.string.study_no_pdfs),
            items = sources.second,
            onDismiss = { pickPdfsOpen = false },
            onPick = {
                StudyInputBuffer.pushNotebook(it.id, isPdf = true)
                pickPdfsOpen = false
                onGenerate()
            }
        )
    }
    if (pasteOpen) {
        PasteTextDialog(
            onDismiss = { pasteOpen = false },
            onConfirm = { text ->
                pasteOpen = false
                StudyInputBuffer.pushText(text)
                onGenerate()
            }
        )
    }

    deleteTarget?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.study_delete_deck)) },
            text = { Text(stringResource(R.string.study_delete_deck_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteDeck(id)
                    deleteTarget = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

/** One compact action tile: "create a deck from …". */
@Composable
private fun QuickSourceCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            Modifier.padding(14.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Bottom sheet that lists the user's notes/PDFs as study sources. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourcePickerSheet(
    title: String,
    emptyText: String,
    items: List<NotebookEntity>,
    onDismiss: () -> Unit,
    onPick: (NotebookEntity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (items.size > 5) {
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.study_filter_sources)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(10.dp)
            )
            val filtered = remember(items, query) {
                if (query.isBlank()) items
                else items.filter { it.title.contains(query, ignoreCase = true) }
            }
            if (filtered.isEmpty()) {
                Text(
                    emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                LazyColumn(modifier = Modifier.heightInMax()) {
                    items(filtered.size) { i ->
                        val nb = filtered[i]
                        SourceRow(
                            title = nb.title,
                            pages = nb.pageCount,
                            updated = nb.updatedAt,
                            onClick = { onPick(nb) }
                        )
                    }
                }
            }
        }
    }
}

/** Height cap for the bottom-sheet list so long libraries stay scrollable. */
private fun Modifier.heightInMax(): Modifier = this.then(
    Modifier.sizeIn(maxHeight = 420.dp)
)

@Composable
private fun SourceRow(title: String, pages: Int, updated: Long, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(
                Icons.Rounded.Description, null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.pages_count, pages) + " · " +
                        DateFormat.getDateInstance(DateFormat.SHORT).format(Date(updated)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/** Paste-text dialog used by the "Paste text" quick action. */
@Composable
private fun PasteTextDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.study_paste_text)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.study_paste_hint)) },
                minLines = 6,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = { onConfirm(text) }
            ) { Text(stringResource(R.string.study_analyze)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun StatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun DeckCard(
    title: String,
    source: String,
    createdAt: Long,
    cards: Int,
    quiz: Int,
    flashcards: Int,
    due: Int,
    mastered: Int,
    hasQuiz: Boolean,
    hasFlashcards: Boolean,
    onPractice: () -> Unit,
    onReview: () -> Unit,
    onBrowse: () -> Unit,
    onDelete: () -> Unit
) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(
                        source + " · " + DateFormat.getDateInstance(DateFormat.SHORT).format(Date(createdAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, stringResource(R.string.delete))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudyBadge(stringResource(R.string.study_cards_count, cards))
                if (due > 0) {
                    StudyBadge(
                        stringResource(R.string.study_due_count, due),
                        container = MaterialTheme.colorScheme.errorContainer,
                        content = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                if (mastered > 0) {
                    StudyBadge(stringResource(R.string.study_mastered_count, mastered))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasQuiz) {
                    OutlinedButton(onClick = onPractice) {
                        Icon(Icons.Rounded.Quiz, null, Modifier.padding(end = 4.dp))
                        Text(stringResource(R.string.study_practice))
                    }
                }
                if (hasFlashcards) {
                    OutlinedButton(onClick = onReview) {
                        Icon(Icons.Rounded.Flip, null, Modifier.padding(end = 4.dp))
                        Text(stringResource(R.string.study_review))
                    }
                }
                TextButton(onClick = onBrowse) {
                    Text(stringResource(R.string.study_browse))
                }
            }
        }
    }
}
