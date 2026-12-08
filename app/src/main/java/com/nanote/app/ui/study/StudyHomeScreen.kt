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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.learning.StudyHomeViewModel
import java.text.DateFormat
import java.util.Date

/**
 * Study hub — all generated decks with counts, due status and mastery
 * statistics, plus entry points to generate material and run the engine
 * self-test.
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
    var deleteTarget by remember { mutableStateOf<Long?>(null) }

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
            androidx.compose.material3.FloatingActionButton(onClick = onGenerate) {
                Icon(Icons.Rounded.Add, stringResource(R.string.study_new_deck))
            }
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // global statistics header
            val s = stats
            if (s != null && s.total > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(
                        Modifier.padding(16.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatColumn(
                            stringResource(R.string.study_cards_total),
                            s.total.toString()
                        )
                        StatColumn(
                            stringResource(R.string.study_due),
                            s.due.toString()
                        )
                        StatColumn(
                            stringResource(R.string.study_mastered),
                            s.matured.toString()
                        )
                        StatColumn(
                            stringResource(R.string.study_hard_cards),
                            s.hard.toString()
                        )
                    }
                }
            }
            if (decks.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Rounded.School,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.height(64.dp).width(64.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.study_no_decks),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.study_no_decks_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = onGenerate) { Text(stringResource(R.string.study_generate)) }
                    Spacer(Modifier.height(28.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.study_engine_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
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
