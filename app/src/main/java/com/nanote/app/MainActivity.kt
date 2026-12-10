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
import androidx.lifecycle.lifecycleScope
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

    // Crash / native-render-death forensics: shows a small report dialog on
    // the launch AFTER a crash so the user can share the exact cause.
    @Inject lateinit var diagnostics: com.nanote.app.diagnostics.CrashReporter

    // Apply the user-chosen app language (English / Arabic / system) before
    // anything inflates so every string resource resolves correctly.
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.nanote.app.util.LocaleController.apply(newBase))
    }

    // Passive stylus observer (barrel buttons / tilt / hover) — never consumes
    // events and can never take the app down: anything the observer throws is
    // swallowed here and the input continues to normal dispatch untouched.
    override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean {
        ev?.let { runCatching { com.nanote.app.input.StylusInputMonitor.onTouchEvent(it) } }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent?): Boolean {
        // Purely observational: the stylus hover is recorded but the event
        // itself always continues to the normal view/Compose dispatch.
        ev?.let { runCatching { com.nanote.app.input.StylusInputMonitor.onGenericMotionEvent(it) } }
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
                // Hide the system stylus hover pointer: a floating dot above the
                // glass distracted writers. While a real pen hovers over the
                // window the pointer icon becomes fully transparent; when the
                // pen leaves, the platform default (mouse arrow, I-beams…) is
                // restored untouched.
                val hostView = androidx.compose.ui.platform.LocalView.current
                androidx.compose.runtime.DisposableEffect(hostView) {
                    val blank = runCatching {
                        val bmp = android.graphics.Bitmap.createBitmap(
                            1, 1, android.graphics.Bitmap.Config.ARGB_8888
                        )
                        bmp.eraseColor(0)
                        android.view.PointerIcon.create(bmp, 0f, 0f)
                    }.getOrNull()
                    val job = if (blank != null) {
                        var hiding = false
                        lifecycleScope.launch {
                            com.nanote.app.input.StylusInputMonitor.liveState.collect { st ->
                                if (st.hover != hiding) {
                                    hiding = st.hover
                                    hostView.pointerIcon = if (hiding) blank else null
                                }
                            }
                        }
                    } else null
                    onDispose {
                        job?.cancel()
                        if (blank != null) hostView.pointerIcon = null
                    }
                }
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
                        // "The app stopped last time" — shown ONCE, after the
                        // splash, with the captured crash summary and a share
                        // button (the full report goes to diagnostics files).
                        val crashReport by diagnostics.pending.collectAsState()
                        if (crashReport != null && loaded != null && (splashDone || settings.introSeen)) {
                            CrashReportDialog(
                                summary = crashReport!!.summary,
                                onShare = { shareCrashReport(crashReport!!.report) },
                                onDismiss = { diagnostics.consume(crashReport!!) }
                            )
                        }
                    }
                }
            }
        }
    }

    /** Hands the captured crash report to any app the user picks (chat, mail…). */
    private fun shareCrashReport(text: String) {
        runCatching {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, "NaNote crash report")
                putExtra(android.content.Intent.EXTRA_TEXT, text)
            }
            startActivity(android.content.Intent.createChooser(send, null))
        }
    }
}

/** One-shot dialog about the previous session's crash (bilingual, no string
 *  resources needed — diagnostics are meant to be readable everywhere). */
@androidx.compose.runtime.Composable
private fun CrashReportDialog(
    summary: String,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            androidx.compose.material3.Text(
                "توقف التطبيق", // The app stopped
                style = androidx.compose.material3.MaterialTheme.typography.titleLarge
            )
        },
        text = {
            androidx.compose.material3.Text(
                summary,
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onShare) {
                androidx.compose.material3.Text("مشاركة التقرير") // Share report
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                androidx.compose.material3.Text("إغلاق") // Close
            }
        }
    )
}
