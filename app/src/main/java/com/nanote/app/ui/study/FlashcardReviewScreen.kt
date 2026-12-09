@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nanote.app.ui.study

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanote.app.R
import com.nanote.app.data.db.StudyCardEntity
import com.nanote.app.learning.FlashcardReviewViewModel
import com.nanote.app.learning.LearningScheduler

/**
 * Flashcard review — tap to flip, then Again / Hard / Good / Easy with the
 * SM-2 next-interval preview on each button. The back shows where the fact
 * came from (file · page) and every card can be edited in place (v2.3.0).
 */
@Composable
fun FlashcardReviewScreen(
    deckId: Long,
    onBack: () -> Unit,
    vm: FlashcardReviewViewModel = hiltViewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(deckId) { vm.load(deckId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.deck?.title ?: stringResource(R.string.study_review)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            if (state.queue.isEmpty() && !state.finished) {
                ReviewIntro(vm, state)
            } else if (state.finished) {
                ReviewDone(vm, state, onBack)
            } else {
                ReviewSession(vm, state)
            }
        }
    }
}

@Composable
private fun ReviewIntro(vm: FlashcardReviewViewModel, state: com.nanote.app.learning.FlashcardUiState) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(R.string.study_review), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.study_review_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = { vm.start() }) { Text(stringResource(R.string.study_start)) }
    }
}

@Composable
private fun ReviewSession(vm: FlashcardReviewViewModel, state: com.nanote.app.learning.FlashcardUiState) {
    val card = state.current ?: return
    var editing by remember(card.id) { mutableStateOf<StudyCardEntity?>(null) }
    val rotation by animateFloatAsState(
        targetValue = if (state.showingBack) 180f else 0f,
        animationSpec = tween(350),
        label = "flip"
    )
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.study_remaining, state.remaining),
                style = MaterialTheme.typography.labelLarge
            )
            StudyBadge(stringResource(R.string.study_reviewed_count, state.reviewedCount))
        }
        // flippable card
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .graphicsLayer {
                    rotationY = rotation
                    cameraDistance = 14f * density
                }
                .clickable { vm.flip() }
        ) {
            val showing = if (rotation <= 90f) card.front else card.back
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(Modifier.padding(20.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            showing,
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (state.showingBack) stringResource(R.string.study_flip_back_hint)
                            else stringResource(R.string.study_flip_hint),
                            style = MaterialTheme.typography.labelMedium
                        )
                        if (state.showingBack && card.sourceNote.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                card.sourceNote.take(160),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                            )
                        }
                        if (state.showingBack) {
                            Spacer(Modifier.height(8.dp))
                            SourceBadge(card.sourceFile, card.sourcePage)
                        }
                    }
                }
            }
            // Edit the card without leaving the review (v2.3.0).
            if (state.showingBack) {
                IconButton(
                    onClick = { editing = card },
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(
                        Icons.Rounded.Edit,
                        stringResource(R.string.study_edit),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
        // SM-2 grading buttons
        val grades = listOf(
            LearningScheduler.Grade.AGAIN to MaterialTheme.colorScheme.errorContainer,
            LearningScheduler.Grade.HARD to MaterialTheme.colorScheme.surfaceVariant,
            LearningScheduler.Grade.GOOD to MaterialTheme.colorScheme.primaryContainer,
            LearningScheduler.Grade.EASY to MaterialTheme.colorScheme.secondaryContainer
        )
        if (state.showingBack) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                grades.forEach { (g, color) ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Button(
                            onClick = { vm.grade(g) },
                            colors = ButtonDefaults.buttonColors(containerColor = color),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(gradeLabel(g), maxLines = 1)
                        }
                        Text(
                            state.previews[g] ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            OutlinedButton(onClick = { vm.flip() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.study_show_answer))
            }
        }
    }
    editing?.let { target ->
        EditSavedCardDialog(
            card = target,
            options = emptyList(),
            onSave = { edited -> vm.updateCard(edited); editing = null },
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun ReviewDone(vm: FlashcardReviewViewModel, state: com.nanote.app.learning.FlashcardUiState, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.study_session_done), style = MaterialTheme.typography.titleLarge)
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    stringResource(R.string.study_cards_reviewed, state.reviewedCount),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(stringResource(R.string.study_again_count, state.againCount))
                Text(stringResource(R.string.study_good_count, state.goodCount))
            }
        }
        Button(onClick = { vm.start() }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.study_review_again))
        }
        TextButton(onClick = onBack) { Text(stringResource(R.string.study_back_to_deck)) }
        Spacer(Modifier.height(16.dp))
    }
}
