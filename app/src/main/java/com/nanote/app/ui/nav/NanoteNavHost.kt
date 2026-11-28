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

object Routes {
    const val LIBRARY = "library"
    const val EDITOR = "editor/{notebookId}"
    const val SETTINGS = "settings"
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
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}
