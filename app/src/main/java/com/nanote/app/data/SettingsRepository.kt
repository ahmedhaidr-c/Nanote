package com.nanote.app.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import com.nanote.app.domain.PenPresetDto
import com.nanote.app.domain.LaserStyle
import com.nanote.app.domain.LassoSettings
import com.nanote.app.domain.ShapeConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

// v2.3.8: a corrupt preferences file (interrupted write, full disk) used to
// throw CorruptionException into every collector on every launch — an
// unrecoverable crash loop that only a "clear data" could fix. The handler
// resets the file to empty preferences instead: the app opens with defaults.
private val Context.dataStore by preferencesDataStore(
    name = "nanote_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Accent colour of the interface (blue by default). */
enum class AccentColor { BLUE, TEAL, VIOLET }

/** App display language: follow the system, or force English / Arabic. */
object AppLanguage { const val SYSTEM = "SYSTEM"; const val ENGLISH = "en"; const val ARABIC = "ar" }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColors: Boolean = false,
    val stylusOnly: Boolean = true,
    val defaultPenColor: Long = 0xFF2563EB,
    val defaultPenSize: Float = 2.4f,
    val accent: AccentColor = AccentColor.BLUE,
    /** Paper template pre-selected when a new note is created. */
    val defaultTemplate: String = "LINED",
    /** True once the brand introduction has been played (first launch). */
    val introSeen: Boolean = false,
    /** User preference: reduce / disable interface animations. */
    val reduceMotion: Boolean = false,
    /** Display language: SYSTEM | en | ar (see [AppLanguage]). */
    val appLanguage: String = AppLanguage.SYSTEM
)

/** Persisted per-tool editor configuration (pen/highlighter/eraser/shapes + presets). */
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
    val toolbarTools: List<String> = DEFAULT_TOOLBAR,
    /** Last used shape configuration (type, outline, fill). */
    val shape: ShapeConfig = ShapeConfig(),
    /** User-saved shape presets. */
    val shapePresets: List<ShapePresetDto> = emptyList(),
    /** Laser pointer colour and thickness (screen dp). */
    val laserColor: Long = 0xFFFF453A,
    val laserSize: Float = 6f,
    /** Seconds the laser trail stays visible after the pointer stops. */
    val laserDurationSec: Int = 3,
    /** Laser style: DOT (no trail), LINE (short comet tail) or DELAY (full trail). */
    val laserStyle: String = LaserStyle.DELAY,
    /** Screen length (dp) of the comet tail in LINE style. */
    val laserTrailDp: Int = 220,
    /** Duration (ms) of the fade-out animation. */
    val laserFadeMs: Int = 450,
    /** Highlighter: holding the pen still straightens the stroke (Notewise-style). */
    val hlStraight: Boolean = false,
    /** Lasso / selection preferences (selection mode, object types, snapping…). */
    val lasso: LassoSettings = LassoSettings(),
    /** Bumped whenever the default toolbar gains a tool (one-time migration). */
    val toolbarVersion: Int = 0
) {
    companion object {
        /** Default floating-toolbar order (ids of customizable tools). */
        val DEFAULT_TOOLBAR = listOf(
            "PEN", "HIGHLIGHTER", "LASER", "ERASER", "LASSO", "TEXT", "TEXT_SELECT", "SHAPE", "IMAGE"
        )
        const val TOOLBAR_VERSION = 1
        /** Every dock tool id a stored toolbar order may contain. */
        val TOOLBAR_IDS = DEFAULT_TOOLBAR.toSet()
    }
}

/** Saved shape preset (name + shape configuration). */
@Serializable
data class ShapePresetDto(
    val name: String,
    val type: String,
    val color: Long,
    val strokeWidth: Float,
    val filled: Boolean,
    val fillColor: Long,
    val fillOpacity: Float
)

/** Grid density of the library file gallery. */
enum class GridDensity { COMPACT, COMFORTABLE, SPACIOUS }

/** Persisted library display preferences (view mode, density, sorting, last folder). */
@Serializable
data class LibraryPrefs(
    /** "GRID" or "LIST". */
    val viewMode: String = "GRID",
    val density: String = GridDensity.COMFORTABLE.name,
    val sort: String = "RECENT",
    val ascending: Boolean = false,
    val lastFolderId: String? = null
) {
    val gridDensity: GridDensity
        get() = runCatching { GridDensity.valueOf(density) }.getOrDefault(GridDensity.COMFORTABLE)
    val isGrid: Boolean get() = viewMode != "LIST"
}

/** Persisted editor appearance preferences. */
@Serializable
data class EditorPrefs(
    /** Show the main floating toolbar at the top of the screen instead of the bottom. */
    val toolbarAtTop: Boolean = false,
    /** Package name of the AI assistant used by the "Ask AI" action ("" = none). */
    val aiAppPackage: String = "",
    /** Page layout: VERTICAL (continuous column) or PAGED (pages side by side, swipe to flip). */
    val pageMode: String = "VERTICAL",
    /** Style of programmatic page transitions: INSTANT | SLIDE | FADE | FLIP. */
    val transition: String = "SLIDE",
    /** Duration of the page transition (ms). */
    val transitionMs: Int = 240,
    /** Show the quick page navigation bar (off by default — opt-in). */
    val quickNav: Boolean = false,
    /** Inertia scrolling after a fast swipe. */
    val flingEnabled: Boolean = true
)

/** Available actions a stylus button can trigger. */
object StylusAction {
    const val NONE = "NONE"
    const val TOGGLE_ERASER = "TOGGLE_ERASER"
    const val TOGGLE_PEN = "TOGGLE_PEN"
    const val PREVIOUS_TOOL = "PREVIOUS_TOOL"
    const val LASER = "LASER"
    const val LASSO = "LASSO"
    const val UNDO = "UNDO"
    const val REDO = "REDO"
    const val NEXT_PAGE = "NEXT_PAGE"
    const val PREVIOUS_PAGE = "PREVIOUS_PAGE"
    // Universal Stylus System: direct tool + navigation actions.
    const val TOOL_PEN = "TOOL_PEN"
    const val TOOL_PENCIL = "TOOL_PENCIL"
    const val TOOL_FOUNTAIN = "TOOL_FOUNTAIN"
    const val TOOL_BRUSH = "TOOL_BRUSH"
    const val TOOL_HIGHLIGHTER = "TOOL_HIGHLIGHTER"
    const val TOOL_ERASER = "TOOL_ERASER"
    const val TOOL_TEXT = "TOOL_TEXT"
    const val TOOL_SHAPES = "TOOL_SHAPES"
    const val ZOOM_IN = "ZOOM_IN"
    const val ZOOM_OUT = "ZOOM_OUT"
    const val TOOL_SETTINGS = "TOOL_SETTINGS"

    val ALL = listOf(
        NONE, TOGGLE_ERASER, TOGGLE_PEN, PREVIOUS_TOOL, LASER, LASSO, UNDO, REDO,
        NEXT_PAGE, PREVIOUS_PAGE, TOOL_PEN, TOOL_PENCIL, TOOL_FOUNTAIN, TOOL_BRUSH,
        TOOL_HIGHLIGHTER, TOOL_ERASER, TOOL_TEXT, TOOL_SHAPES, ZOOM_IN, ZOOM_OUT, TOOL_SETTINGS
    )
}

/** Pressure response curves for the stylus. */
object PressureCurve {
    const val SOFT = "SOFT"; const val BALANCED = "BALANCED"; const val FIRM = "FIRM"
    const val LINEAR = "LINEAR"; const val CUSTOM = "CUSTOM"
}

/** What a single finger does on the canvas. */
object FingerAction { const val DRAW = "DRAW"; const val SCROLL = "SCROLL"; const val IGNORE = "IGNORE" }

/** What two fingers do on the canvas. */
object TwoFingerAction {
    const val ZOOM_PAN = "ZOOM_PAN"; const val ZOOM_ONLY = "ZOOM_ONLY"; const val PAN_ONLY = "PAN_ONLY"
}

/** Palm-rejection strategies (what happens while the stylus is in range / in use). */
object PalmRejection {
    const val OFF = "OFF"; const val BALANCED = "BALANCED"; const val STRICT = "STRICT"
    /** Hardware-aware: fingers are drawing-blocked whenever the pen is in range. */
    const val AUTO = "AUTO"
}

/** A user-created stylus profile (full tunable payload). */
@Serializable
data class StylusProfile(
    val id: String,
    val name: String,
    /** Payload — nested custom profiles are intentionally empty. */
    val settings: StylusSettings = StylusSettings()
)

/** Stylus & input preferences (buttons, pressure, finger behaviour, profiles). */
@Serializable
data class StylusSettings(
    /** Primary barrel button: single press. */
    val primaryAction: String = StylusAction.TOGGLE_ERASER,
    /** Primary barrel button: double press. */
    val doublePressAction: String = StylusAction.PREVIOUS_TOOL,
    /** Secondary barrel button: single press. */
    val secondaryAction: String = StylusAction.LASER,
    val pressureCurve: String = PressureCurve.BALANCED,
    /** Pressure strength multiplier (0.25..2). */
    val pressureStrength: Float = 1f,
    val fingerAction: String = FingerAction.SCROLL,
    val palmRejection: String = PalmRejection.BALANCED,
    /** Active built-in profile (WRITING / DRAWING / STUDY / PRESENTATION / CUSTOM:<id>). */
    val profile: String = "WRITING",
    // ---- Universal Stylus System: pressure engine ----
    /** Raw pressure floor — everything below maps to 0 (light palm drift). */
    val pressureMin: Float = 0f,
    /** Raw pressure ceiling — auto-learned from the observed maximum. */
    val pressureMax: Float = 1f,
    /** A stroke only starts above this normalized pressure. */
    val pressureThreshold: Float = 0.02f,
    /** EMA smoothing factor (0 = raw, 0.9 = very smooth). */
    val pressureSmoothing: Float = 0.3f,
    /** How strongly pressure modulates the stroke width (0 = constant). */
    val widthResponse: Float = 1f,
    /** How strongly pressure modulates the stroke opacity (0 = off). */
    val opacityResponse: Float = 0f,
    /** CUSTOM curve exponent (1 = linear, <1 firmer, >1 softer). */
    val customCurveGamma: Float = 1.6f,
    // ---- tilt ----
    /** Tilt widens the stroke like a wide marker held flat. */
    val tiltWidth: Boolean = false,
    /** Tilt adds pencil-style shading (opacity). */
    val tiltShading: Boolean = false,
    val tiltSensitivity: Float = 1f,
    // ---- hover ----
    /** Show the pen position ring while hovering above the glass. */
    val hoverCursor: Boolean = true,
    /** Previews the active tool size inside the hover ring. */
    val hoverSizePreview: Boolean = true,
    val hoverCursorOpacity: Float = 0.45f,
    // ---- eraser ----
    /** Eraser radius (page points). */
    val eraserSize: Float = 22f,
    // ---- two fingers ----
    val twoFingerAction: String = TwoFingerAction.ZOOM_PAN,
    // ---- custom profiles ----
    val customProfiles: List<StylusProfile> = emptyList()
) {
    /** Payload copy for storing a profile (nested profiles are dropped). */
    fun payload(): StylusSettings = copy(customProfiles = emptyList(), profile = "CUSTOM")

    companion object {
        /** Built-in profiles: name to settings. */
        val PROFILES: List<Pair<String, StylusSettings>> = listOf(
            "WRITING" to StylusSettings(profile = "WRITING"),
            "DRAWING" to StylusSettings(
                primaryAction = StylusAction.LASSO, doublePressAction = StylusAction.NONE,
                secondaryAction = StylusAction.UNDO, pressureCurve = PressureCurve.SOFT,
                fingerAction = FingerAction.SCROLL, palmRejection = PalmRejection.STRICT, profile = "DRAWING",
                widthResponse = 1.5f, tiltWidth = true
            ),
            "STUDY" to StylusSettings(
                primaryAction = StylusAction.TOGGLE_ERASER, doublePressAction = StylusAction.TOGGLE_PEN,
                secondaryAction = StylusAction.PREVIOUS_PAGE, pressureCurve = PressureCurve.FIRM,
                profile = "STUDY"
            ),
            "PRESENTATION" to StylusSettings(
                primaryAction = StylusAction.LASER, doublePressAction = StylusAction.NEXT_PAGE,
                secondaryAction = StylusAction.PREVIOUS_PAGE, pressureCurve = PressureCurve.LINEAR,
                fingerAction = FingerAction.IGNORE, profile = "PRESENTATION"
            )
        )

        fun profileLabelRes(name: String): Int = when {
            name == "WRITING" -> com.nanote.app.R.string.profile_writing
            name == "DRAWING" -> com.nanote.app.R.string.profile_drawing
            name == "STUDY" -> com.nanote.app.R.string.profile_study
            name == "PRESENTATION" -> com.nanote.app.R.string.profile_presentation
            else -> com.nanote.app.R.string.profile_custom
        }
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
        val ACCENT = stringPreferencesKey("accent_color")
        val DEFAULT_TEMPLATE = stringPreferencesKey("default_template")
        val INTRO_SEEN = booleanPreferencesKey("intro_seen")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val EDITOR_PREFS_V2 = booleanPreferencesKey("editor_prefs_v2")
        val TOOL_SETTINGS = stringPreferencesKey("tool_settings_json")
        val EDITOR_PREFS = stringPreferencesKey("editor_prefs_json")
        val STYLUS_SETTINGS = stringPreferencesKey("stylus_settings_json")
        val LIBRARY_PREFS = stringPreferencesKey("library_prefs_json")
    }

    private val json = Json { ignoreUnknownKeys = true }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = p[Keys.THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColors = p[Keys.DYNAMIC] ?: false,
            stylusOnly = p[Keys.STYLUS_ONLY] ?: true,
            defaultPenColor = p[Keys.PEN_COLOR] ?: 0xFF2563EB,
            defaultPenSize = p[Keys.PEN_SIZE] ?: 2.4f,
            accent = p[Keys.ACCENT]?.let { runCatching { AccentColor.valueOf(it) }.getOrNull() } ?: AccentColor.BLUE,
            defaultTemplate = p[Keys.DEFAULT_TEMPLATE] ?: "LINED",
            introSeen = p[Keys.INTRO_SEEN] ?: false,
            reduceMotion = p[Keys.REDUCE_MOTION] ?: false,
            appLanguage = p[Keys.APP_LANGUAGE] ?: AppLanguage.SYSTEM
        )
    }

    val toolSettings: Flow<ToolSettings> = context.dataStore.data.map { p ->
        val raw = p[Keys.TOOL_SETTINGS]
        if (raw.isNullOrBlank()) ToolSettings()
        else runCatching { json.decodeFromString<ToolSettings>(raw) }.getOrDefault(ToolSettings())
    }

    val libraryPrefs: Flow<LibraryPrefs> = context.dataStore.data.map { p ->
        val raw = p[Keys.LIBRARY_PREFS]
        if (raw.isNullOrBlank()) LibraryPrefs()
        else runCatching { json.decodeFromString<LibraryPrefs>(raw) }.getOrDefault(LibraryPrefs())
    }

    suspend fun setLibraryPrefs(value: LibraryPrefs) {
        val encoded = json.encodeToString(value)
        context.dataStore.edit { it[Keys.LIBRARY_PREFS] = encoded }
    }

    val stylusSettings: Flow<StylusSettings> = context.dataStore.data.map { p ->
        val raw = p[Keys.STYLUS_SETTINGS]
        if (raw.isNullOrBlank()) StylusSettings()
        else runCatching { json.decodeFromString<StylusSettings>(raw) }.getOrDefault(StylusSettings())
    }

    suspend fun setStylusSettings(value: StylusSettings) {
        val encoded = json.encodeToString(value)
        context.dataStore.edit { it[Keys.STYLUS_SETTINGS] = encoded }
    }

    /**
     * v2.3.8: transform-based write, evaluated INSIDE the DataStore edit.
     * The stylus sliders/toggles used to read a lagging stateIn snapshot and
     * write the whole blob — two quick adjustments could resurrect the old
     * value of the first one. This always transforms the latest persisted state.
     */
    suspend fun updateStylusSettings(transform: (StylusSettings) -> StylusSettings) {
        context.dataStore.edit { p ->
            val raw = p[Keys.STYLUS_SETTINGS]
            val cur = if (raw.isNullOrBlank()) StylusSettings()
            else runCatching { json.decodeFromString<StylusSettings>(raw) }.getOrDefault(StylusSettings())
            p[Keys.STYLUS_SETTINGS] = json.encodeToString(transform(cur))
        }
    }

    val editorPrefs: Flow<EditorPrefs> = context.dataStore.data.map { p ->
        val raw = p[Keys.EDITOR_PREFS]
        if (raw.isNullOrBlank()) EditorPrefs()
        else runCatching { json.decodeFromString<EditorPrefs>(raw) }.getOrDefault(EditorPrefs())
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

    suspend fun setAccent(value: AccentColor) {
        context.dataStore.edit { it[Keys.ACCENT] = value.name }
    }

    suspend fun setIntroSeen(value: Boolean) {
        context.dataStore.edit { it[Keys.INTRO_SEEN] = value }
    }

    suspend fun setReduceMotion(value: Boolean) {
        context.dataStore.edit { it[Keys.REDUCE_MOTION] = value }
    }

    suspend fun setAppLanguage(value: String) {
        context.dataStore.edit { it[Keys.APP_LANGUAGE] = value }
        // Mirror into a synchronous preference so the locale can be applied
        // before DataStore is ready on the next cold start (attachBaseContext).
        com.nanote.app.util.LocaleController.persist(context, value)
    }

    /**
     * One-time migration: the quick page bar becomes opt-in. Users upgrading
     * from older versions (where it was stored as visible) get it turned off
     * once; re-enabling it afterwards is respected.
     */
    suspend fun migrateEditorPrefs() {
        context.dataStore.edit { p ->
            if (p[Keys.EDITOR_PREFS_V2] == true) return@edit
            val raw = p[Keys.EDITOR_PREFS]
            val cur = if (raw.isNullOrBlank()) EditorPrefs()
            else runCatching { json.decodeFromString<EditorPrefs>(raw) }.getOrDefault(EditorPrefs())
            p[Keys.EDITOR_PREFS] = json.encodeToString(cur.copy(quickNav = false))
            p[Keys.EDITOR_PREFS_V2] = true
        }
    }

    suspend fun setDefaultTemplate(name: String) {
        context.dataStore.edit { it[Keys.DEFAULT_TEMPLATE] = name }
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

    /**
     * One-time upgrade of stored tool settings. Version 1 introduces the laser
     * pointer: it is inserted right after the highlighter in the toolbar of
     * existing users so the new tool is discoverable (removing it afterwards
     * is respected because the version is then stored).
     */
    suspend fun migrateToolSettings() {
        context.dataStore.edit { p ->
            val raw = p[Keys.TOOL_SETTINGS]
            val cur = if (raw.isNullOrBlank()) ToolSettings()
            else runCatching { json.decodeFromString<ToolSettings>(raw) }.getOrDefault(ToolSettings())
            if (cur.toolbarVersion >= ToolSettings.TOOLBAR_VERSION) return@edit
            var tools = cur.toolbarTools.filter { it in ToolSettings.TOOLBAR_IDS }
            if (ToolSettings.TOOLBAR_VERSION >= 1 && "LASER" !in tools) {
                val at = tools.indexOf("HIGHLIGHTER").let { if (it < 0) 0 else it + 1 }
                tools = tools.toMutableList().apply { add(at.coerceIn(0, size), "LASER") }
            }
            p[Keys.TOOL_SETTINGS] = json.encodeToString(cur.copy(toolbarTools = tools, toolbarVersion = ToolSettings.TOOLBAR_VERSION))
        }
    }

    suspend fun setEditorPrefs(value: EditorPrefs) {
        val encoded = json.encodeToString(value)
        context.dataStore.edit { it[Keys.EDITOR_PREFS] = encoded }
    }

    suspend fun setToolbarAtTop(value: Boolean) {
        context.dataStore.edit { p ->
            val raw = p[Keys.EDITOR_PREFS]
            val cur = if (raw.isNullOrBlank()) EditorPrefs()
            else runCatching { json.decodeFromString<EditorPrefs>(raw) }.getOrDefault(EditorPrefs())
            p[Keys.EDITOR_PREFS] = json.encodeToString(cur.copy(toolbarAtTop = value))
        }
    }

    suspend fun setEditorPrefsValue(value: EditorPrefs) {
        val encoded = json.encodeToString(value)
        context.dataStore.edit { it[Keys.EDITOR_PREFS] = encoded }
    }

    /**
     * v2.3.8: read-modify-write INSIDE the DataStore edit. Writing a blob
     * built from a lagging stateIn snapshot could silently resurrect the old
     * value of a field another writer had just changed (two quick toggles:
     * the second write reverted the first). The transform always sees the
     * latest persisted state.
     */
    suspend fun updateEditorPrefs(transform: (EditorPrefs) -> EditorPrefs) {
        context.dataStore.edit { p ->
            val raw = p[Keys.EDITOR_PREFS]
            val cur = if (raw.isNullOrBlank()) EditorPrefs()
            else runCatching { json.decodeFromString<EditorPrefs>(raw) }.getOrDefault(EditorPrefs())
            p[Keys.EDITOR_PREFS] = json.encodeToString(transform(cur))
        }
    }

    suspend fun setAiAppPackage(pkg: String) {
        context.dataStore.edit { p ->
            val raw = p[Keys.EDITOR_PREFS]
            val cur = if (raw.isNullOrBlank()) EditorPrefs()
            else runCatching { json.decodeFromString<EditorPrefs>(raw) }.getOrDefault(EditorPrefs())
            p[Keys.EDITOR_PREFS] = json.encodeToString(cur.copy(aiAppPackage = pkg))
        }
    }
}
