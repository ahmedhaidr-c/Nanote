package com.nanote.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "nanote_settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColors: Boolean = false,
    val stylusOnly: Boolean = true,
    val defaultPenColor: Long = 0xFF1E63E0,
    val defaultPenSize: Float = 2.2f
)

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val DYNAMIC = booleanPreferencesKey("dynamic_colors")
        val STYLUS_ONLY = booleanPreferencesKey("stylus_only")
        val PEN_COLOR = longPreferencesKey("pen_color")
        val PEN_SIZE = floatPreferencesKey("pen_size")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = p[Keys.THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColors = p[Keys.DYNAMIC] ?: false,
            stylusOnly = p[Keys.STYLUS_ONLY] ?: true,
            defaultPenColor = p[Keys.PEN_COLOR] ?: 0xFF1E63E0,
            defaultPenSize = p[Keys.PEN_SIZE] ?: 2.2f
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME] = mode.name }
    }

    suspend fun setDynamicColors(value: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC] = value }
    }

    suspend fun setStylusOnly(value: Boolean) {
        context.dataStore.edit { it[Keys.STYLUS_ONLY] = value }
    }

    suspend fun setDefaultPen(color: Long, size: Float) {
        context.dataStore.edit {
            it[Keys.PEN_COLOR] = color
            it[Keys.PEN_SIZE] = size
        }
    }
}
