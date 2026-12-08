package com.nanote.app

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nanote.app.data.AppSettings
import com.nanote.app.data.SettingsRepository
import com.nanote.app.data.ThemeMode
import com.nanote.app.ui.nav.NanoteApp
import com.nanote.app.ui.theme.NanoteTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository
) : ViewModel() {
    val settings = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** Raw flow: emits only real stored values (no placeholder), used for the intro flag. */
    val settingsLoaded = settingsRepository.settings

    init {
        // One-time settings upgrades (quick page bar becomes opt-in, etc.).
        viewModelScope.launch { settingsRepository.migrateEditorPrefs() }
    }

    /** Quick light / dark switch used by the library header. */
    fun setThemeMode(mode: com.nanote.app.data.ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setIntroSeen(value: Boolean) {
        viewModelScope.launch { settingsRepository.setIntroSeen(value) }
    }

    fun setAppLanguage(value: String) {
        viewModelScope.launch { settingsRepository.setAppLanguage(value) }
    }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    // Apply the user-chosen app language (English / Arabic / system) before
    // anything inflates so every string resource resolves correctly.
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.nanote.app.util.LocaleController.apply(newBase))
    }

    // Passive stylus observer (barrel buttons / tilt / hover) — never consumes events.
    override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean {
        ev?.let { com.nanote.app.input.StylusInputMonitor.onTouchEvent(it) }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent?): Boolean {
        // Purely observational: the stylus hover is recorded but the event
        // itself always continues to the normal view/Compose dispatch.
        ev?.let { com.nanote.app.input.StylusInputMonitor.onGenericMotionEvent(it) }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: SettingsViewModel = hiltViewModel()
            // Wait for the stored settings before deciding whether this is the
            // first launch (a placeholder would flash the intro on every start).
            val loaded by vm.settingsLoaded.collectAsState(initial = null)
            val settings = loaded ?: AppSettings()
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            NanoteTheme(darkTheme = dark, dynamicColor = settings.dynamicColors, accent = settings.accent) {
                // The Android WINDOW background comes from the system night mode
                // (values-night), NOT from the in-app theme. When the user picks
                // light while the system is dark, every window-level surface
                // (dialog windows, popups, bottom-sheet windows, the area behind
                // edge-to-edge insets) stayed dark. Re-apply the window
                // background + system bar style from the IN-APP theme so the
                // whole window follows the user's choice.
                val windowCtx = androidx.compose.ui.platform.LocalContext.current
                androidx.compose.runtime.SideEffect {
                    val activity = windowCtx as? ComponentActivity ?: return@SideEffect
                    activity.window.setBackgroundDrawable(
                        android.graphics.drawable.ColorDrawable(
                            if (dark) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
                        )
                    )
                    // Follow the IN-APP theme for the system bar icon contrast
                    // (the default follows the system dark mode).
                    activity.enableEdgeToEdge(
                        statusBarStyle = androidx.activity.SystemBarStyle.auto(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        ) { dark },
                        navigationBarStyle = androidx.activity.SystemBarStyle.auto(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        ) { dark }
                    )
                }
                // First launch: the full NA → NaNote introduction. Later launches: a
                // short NA splash so the app still opens quickly.
                val motion = com.nanote.app.ui.theme.rememberMotionEnabled(settings.reduceMotion)
                // rememberSaveable: a rotation or locale recreate() must not replay
                // the splash over an already-running app.
                var splashDone by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
                androidx.compose.runtime.CompositionLocalProvider(com.nanote.app.ui.theme.LocalMotion provides motion) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        NanoteApp()
                        if (loaded == null) {
                            // Settings still loading: keep the brand background only.
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(if (dark) androidx.compose.ui.graphics.Color(0xFF0F172A) else androidx.compose.ui.graphics.Color(0xFFF8FAFC))
                            )
                        } else if (!settings.introSeen) {
                            com.nanote.app.ui.theme.BrandIntro(dark = dark, animate = motion, onFinished = {
                                splashDone = true
                                vm.setIntroSeen(true)
                            })
                        } else if (!splashDone) {
                            com.nanote.app.ui.theme.BrandSplash(dark = dark, animate = motion, onFinished = { splashDone = true })
                        }
                    }
                }
            }
        }
    }
}
