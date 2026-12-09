package com.nanote.app

import android.app.Application
import android.content.ComponentCallbacks2
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class NanoteApp : Application() {

    @Inject lateinit var noteStore: com.nanote.app.data.NoteStore
    @Inject lateinit var pdfRender: com.nanote.app.pdf.PdfRenderManager
    @Inject lateinit var thumbs: com.nanote.app.ui.library.ThumbnailRenderer
    @Inject lateinit var diagnostics: com.nanote.app.diagnostics.CrashReporter

    /**
     * Trim work runs on a background dispatcher: closing the PDF renderer
     * acquires its mutex, which a still-running render can hold briefly —
     * doing that on the main thread was exactly the ANR class v2.3.1 removes.
     */
    private val trimScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Install the crash/forensics engine FIRST: it captures uncaught
        // exceptions and checks whether the previous process died inside the
        // platform PDF renderer (a native SIGSEGV no try/catch can stop) —
        // if so, the culprit file is quarantined to the safe fallback engine
        // before anything renders it again.
        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "?"
        diagnostics.install(version)
        PDFBoxResourceLoader.init(applicationContext)
    }

    /**
     * The three bitmap caches (note images, PDF page renders, library
     * thumbnails) add up to ~130 MB on some devices. Without releasing them
     * under memory pressure the app stayed the system's biggest reclaim
     * target: it was killed in the background ("app exits by itself after a
     * while") or OOM-killed while the user was still reading. Every cache
     * entry is re-creatable (decode / re-render / re-thumbnail), so freeing
     * them is always safe.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                // Critical: drop everything, including the PDF renderer itself.
                trimScope.launch {
                    runCatching { pdfRender.trim() }
                }
                runCatching { noteStore.trim() }
                runCatching { thumbs.trim() }
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                runCatching { noteStore.trim() }
                runCatching { thumbs.trim() }
                trimScope.launch {
                    runCatching { pdfRender.trim() }
                }
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                runCatching { thumbs.trim() }
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        trimScope.launch {
            runCatching { pdfRender.trim() }
        }
        runCatching { noteStore.trim() }
        runCatching { thumbs.trim() }
    }
}
