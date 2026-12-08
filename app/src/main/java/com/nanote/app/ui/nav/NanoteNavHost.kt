package com.nanote.app.ui.nav

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nanote.app.ui.editor.EditorScreen
import com.nanote.app.ui.library.LibraryScreen
import com.nanote.app.ui.settings.SettingsScreen
import com.nanote.app.ui.study.BrowseDeckScreen
import com.nanote.app.ui.study.FlashcardReviewScreen
import com.nanote.app.ui.study.GenerateStudyMaterialsScreen
import com.nanote.app.ui.study.PracticeScreen
import com.nanote.app.ui.study.SelfTestScreen
import com.nanote.app.ui.study.StudyHomeScreen
import com.nanote.app.ui.translation.DictionaryScreen
import com.nanote.app.ui.translation.TranslationHistoryScreen
import com.nanote.app.ui.translation.TranslationSettingsScreen

object Routes {
    const val LIBRARY = "library"
    const val EDITOR = "editor/{notebookId}"
    const val SETTINGS = "settings"
    const val TRANSLATION_SETTINGS = "translation_settings"
    const val TRANSLATION_HISTORY = "translation_history"
    const val TRANSLATION_DICTIONARY = "translation_dictionary"
    const val STUDY = "study"
    const val STUDY_GENERATE = "study_generate"
    const val STUDY_DECK = "study_deck/{deckId}"
    const val STUDY_PRACTICE = "study_practice/{deckId}"
    const val STUDY_REVIEW = "study_review/{deckId}"
    const val STUDY_SELFTEST = "study_selftest"
    const val STYLUS_SETTINGS = "stylus_settings"
    const val STYLUS_TEST = "stylus_test"
    fun editor(id: String) = "editor/$id"
    fun studyDeck(id: Long) = "study_deck/$id"
    fun studyPractice(id: Long) = "study_practice/$id"
    fun studyReview(id: Long) = "study_review/$id"
}

@Composable
fun NanoteApp() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.LIBRARY) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                onOpenNotebook = { id -> nav.navigate(Routes.editor(id)) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onOpenStudy = { nav.navigate(Routes.STUDY) }
            )
        }
        composable(
            Routes.EDITOR,
            arguments = listOf(navArgument("notebookId") { type = NavType.StringType })
        ) { entry ->
            val id = entry.arguments?.getString("notebookId") ?: return@composable
            EditorScreen(
                notebookId = id,
                onBack = { nav.popBackStack() },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onOpenStudyGenerate = { nav.navigate(Routes.STUDY_GENERATE) }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onOpenTranslationSettings = { nav.navigate(Routes.TRANSLATION_SETTINGS) },
                onOpenStylusSettings = { nav.navigate(Routes.STYLUS_SETTINGS) }
            )
        }
        composable(Routes.STYLUS_SETTINGS) {
            com.nanote.app.ui.settings.StylusSettingsScreen(
                onBack = { nav.popBackStack() },
                onOpenTest = { nav.navigate(Routes.STYLUS_TEST) }
            )
        }
        composable(Routes.STYLUS_TEST) {
            com.nanote.app.ui.settings.StylusTestScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.TRANSLATION_SETTINGS) {
            TranslationSettingsScreen(
                onBack = { nav.popBackStack() },
                onOpenHistory = { nav.navigate(Routes.TRANSLATION_HISTORY) },
                onOpenDictionary = { nav.navigate(Routes.TRANSLATION_DICTIONARY) }
            )
        }
        composable(Routes.TRANSLATION_HISTORY) {
            TranslationHistoryScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.TRANSLATION_DICTIONARY) {
            DictionaryScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.STUDY) {
            StudyHomeScreen(
                onGenerate = { nav.navigate(Routes.STUDY_GENERATE) },
                onOpenPractice = { id -> nav.navigate(Routes.studyPractice(id)) },
                onOpenReview = { id -> nav.navigate(Routes.studyReview(id)) },
                onOpenBrowse = { id -> nav.navigate(Routes.studyDeck(id)) },
                onOpenSelfTest = { nav.navigate(Routes.STUDY_SELFTEST) }
            )
        }
        composable(Routes.STUDY_GENERATE) {
            GenerateStudyMaterialsScreen(
                onBack = { nav.popBackStack() },
                onSaved = { nav.popBackStack() }
            )
        }
        composable(
            Routes.STUDY_DECK,
            arguments = listOf(navArgument("deckId") { type = NavType.LongType })
        ) { entry ->
            val id = entry.arguments?.getLong("deckId") ?: return@composable
            BrowseDeckScreen(
                deckId = id,
                onBack = { nav.popBackStack() },
                onOpenPractice = { nav.navigate(Routes.studyPractice(it)) },
                onOpenReview = { nav.navigate(Routes.studyReview(it)) }
            )
        }
        composable(
            Routes.STUDY_PRACTICE,
            arguments = listOf(navArgument("deckId") { type = NavType.LongType })
        ) { entry ->
            val id = entry.arguments?.getLong("deckId") ?: return@composable
            PracticeScreen(deckId = id, onBack = { nav.popBackStack() })
        }
        composable(
            Routes.STUDY_REVIEW,
            arguments = listOf(navArgument("deckId") { type = NavType.LongType })
        ) { entry ->
            val id = entry.arguments?.getLong("deckId") ?: return@composable
            FlashcardReviewScreen(deckId = id, onBack = { nav.popBackStack() })
        }
        composable(Routes.STUDY_SELFTEST) {
            SelfTestScreen(onBack = { nav.popBackStack() })
        }
    }
}
