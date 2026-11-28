package com.nanote.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import com.nanote.app.domain.PenPresetDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "nanote_settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColors: Boolean = false,
    val stylusOnly: Boolean = true,
    val defaultPenColor: Long = 0xFF2563EB,
    val defaultPenSize: Float = 2.4f
)

/** Persisted per-tool editor configuration (pen/highlighter/eraser + presets). */
@Serializable
data class ToolSettings(
    val penColor: Long = 0xFF2563EB,
    val penSize: Float = 2.4f,
    val penType: String = "BALLPOINT",
    val hlColor: Long = 0xFFFFE066,
    val hlSize: Float = 16f,
    val hlOpacity: Float = 0.42f,
    val eraserSize: Float = 14f,
    val eraserPrecise: Boolean = false,
    val penPresets: List<PenPresetDto> = emptyList(),
    val favoriteColors: List<Long> = emptyList(),
    val toolbarTools: List<String> = DEFAULT_TOOLBAR
) {
    companion object {
        /** Default floating-toolbar order (ids of customizable tools). */
        val DEFAULT_TOOLBAR = listOf(
            "PEN", "HIGHLIGHTER", "ERASER", "LASSO", "TEXT", "SHAPE", "IMAGE"
        )
    }
}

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
        val TOOL_SETTINGS = stringPreferencesKey("tool_settings_json")
    }

    private val json = Json { ignoreUnknownKeys = true }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = p[Keys.THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColors = p[Keys.DYNAMIC] ?: false,
            stylusOnly = p[Keys.STYLUS_ONLY] ?: true,
            defaultPenColor = p[Keys.PEN_COLOR] ?: 0xFF2563EB,
            defaultPenSize = p[Keys.PEN_SIZE] ?: 2.4f
        )
    }

    val toolSettings: Flow<ToolSettings> = context.dataStore.data.map { p ->
        val raw = p[Keys.TOOL_SETTINGS]
        if (raw.isNullOrBlank()) ToolSettings()
        else runCatching { json.decodeFromString<ToolSettings>(raw) }.getOrDefault(ToolSettings())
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

    suspend fun setToolSettings(value: ToolSettings) {
        val encoded = json.encodeToString(value)
        context.dataStore.edit { it[Keys.TOOL_SETTINGS] = encoded }
    }
}
