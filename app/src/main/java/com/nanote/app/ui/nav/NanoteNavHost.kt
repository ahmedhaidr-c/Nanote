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
    fun editor(id: String) = "editor/$id"
}

@Composable
fun NanoteApp() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.LIBRARY) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                onOpenNotebook = { id -> nav.navigate(Routes.editor(id)) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) }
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
                onOpenSettings = { nav.navigate(Routes.SETTINGS) }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onOpenTranslationSettings = { nav.navigate(Routes.TRANSLATION_SETTINGS) }
            )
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
    }
}
