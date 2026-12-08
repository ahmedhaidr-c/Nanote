@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.data.db.StudyCardEntity
import com.nanote.app.learning.BrowseDeckViewModel
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Browse & edit a saved deck: every question and flashcard with its source,
 * quality, difficulty; edit / delete anything, rename or delete the deck.
 */
@Composable
fun BrowseDeckScreen(
    deckId: Long,
    onBack: () -> Unit,
    onOpenPractice: (Long) -> Unit,
    onOpenReview: (Long) -> Unit,
    vm: BrowseDeckViewModel = hiltViewModel()
) {
    LaunchedEffect(deckId) { vm.deckId.value = deckId }
    val deck by vm.deck.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    var editTarget by remember { mutableStateOf<Pair<StudyCardEntity, List<String>>?>(null) }
    var deleteCard by remember { mutableStateOf<StudyCardEntity?>(null) }
    var deleteDeckOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(deck?.title ?: "") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                },
                actions = {
                    IconButton(onClick = { renameOpen = true }) { Icon(Icons.Rounded.Edit, null) }
                    IconButton(onClick = { deleteDeckOpen = true }) { Icon(Icons.Rounded.Delete, null) }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val quizCount = cards.count { it.isQuiz }
            val flashCount = cards.count { it.isFlashcard }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (quizCount > 0) {
                    OutlinedButton(onClick = { onOpenPractice(deckId) }) {
                        Icon(Icons.Rounded.Quiz, null, Modifier.padding(end = 4.dp))
                        Text(stringResource(R.string.study_practice))
                    }
                }
                if (flashCount > 0) {
                    OutlinedButton(onClick = { onOpenReview(deckId) }) {
                        Icon(Icons.Rounded.Flip, null, Modifier.padding(end = 4.dp))
                        Text(stringResource(R.string.study_review))
                    }
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(cards.size) { i ->
                    val card = cards[i]
                    SavedCardItem(
                        card = card,
                        onEdit = { editTarget = card to decodeOptions(card) },
                        onDelete = { deleteCard = card }
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    editTarget?.let { (card, options) ->
        EditSavedCardDialog(
            card = card,
            options = options,
            onSave = { vm.updateCard(it); editTarget = null },
            onDismiss = { editTarget = null }
        )
    }
    deleteCard?.let { card ->
        AlertDialog(
            onDismissRequest = { deleteCard = null },
            title = { Text(stringResource(R.string.study_delete_card)) },
            text = { Text(stringResource(R.string.study_delete_card_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteCard(card.id)
                    deleteCard = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCard = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
    if (deleteDeckOpen) {
        AlertDialog(
            onDismissRequest = { deleteDeckOpen = false },
            title = { Text(stringResource(R.string.study_delete_deck)) },
            text = { Text(stringResource(R.string.study_delete_deck_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteDeckOpen = false
                    vm.deleteDeck(onDone = onBack)
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteDeckOpen = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
    if (renameOpen) {
        var title by remember { mutableStateOf(deck?.title ?: "") }
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            title = { Text(stringResource(R.string.study_rename)) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.study_deck_title)) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (title.isNotBlank()) vm.renameDeck(title)
                    renameOpen = false
                }) { Text(stringResource(R.string.study_save)) }
            },
            dismissButton = {
                TextButton(onClick = { renameOpen = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

private val browseJson = Json { ignoreUnknownKeys = true }

private fun decodeOptions(card: StudyCardEntity): List<String> =
    if (card.optionsJson.isBlank()) emptyList()
    else runCatching {
        browseJson.decodeFromString(ListSerializer(String.serializer()), card.optionsJson)
    }.getOrDefault(emptyList())

private fun decodePairs(card: StudyCardEntity): List<Pair<String, String>> =
    if (card.optionsJson.isBlank() || card.kind != "MATCHING") emptyList()
    else runCatching {
        browseJson.decodeFromString(
            ListSerializer(ListSerializer(String.serializer())),
            card.optionsJson
        ).mapNotNull { p -> if (p.size >= 2) p[0] to p[1] else null }
    }.getOrDefault(emptyList())

@Composable
private fun SavedCardItem(
    card: StudyCardEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudyBadge(
                    when (card.kind) {
                        "FLASHCARD" -> stringResource(R.string.study_flashcard)
                        else -> kindLabel(
                            runCatching { com.nanote.app.learning.QuestionKind.valueOf(card.kind) }
                                .getOrDefault(com.nanote.app.learning.QuestionKind.MCQ)
                        )
                    }
                )
                if (card.isQuiz) {
                    StudyBadge(
                        difficultyLabel(
                            runCatching { com.nanote.app.learning.Difficulty.valueOf(card.difficulty) }
                                .getOrDefault(com.nanote.app.learning.Difficulty.MEDIUM)
                        )
                    )
                }
                StudyBadge(stringResource(R.string.study_quality_arg, card.quality))
            }
            Text(card.front, style = MaterialTheme.typography.titleSmall)
            if (card.isFlashcard) {
                Text(card.back, style = MaterialTheme.typography.bodyMedium)
            } else if (card.kind == "MATCHING") {
                decodePairs(card).forEach { (l, r) ->
                    Text("• $l → $r", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                val opts = decodeOptions(card)
                opts.forEachIndexed { i, o ->
                    Text(
                        "${'A' + i}. $o",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (i == card.correctIndex) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (i == card.correctIndex) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            SourceBadge(card.sourceFile, card.sourcePage)
            Row {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, null, Modifier.padding(end = 4.dp))
                    Text(stringResource(R.string.study_edit))
                }
                TextButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, null)
                }
            }
        }
    }
}
