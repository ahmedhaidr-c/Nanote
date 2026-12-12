package com.nanote.app.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Evidence engine for the "app exits by itself" reports.
 *
 * Two crash classes exist on Android:
 *  1. Java exceptions — capturable with an uncaught-exception handler; we log
 *     them with breadcrumbs and show a shareable report on the next launch.
 *  2. NATIVE crashes (SIGSEGV inside pdfium, the platform PDF engine) — NO
 *     try/catch can intercept them; the process simply dies. To still get the
 *     culprit, every pdfium operation is bracketed by a one-line "render
 *     ledger" persisted to disk BEFORE the native call and removed after it
 *     survives. If the app is found dead with a ledger still on disk, the next
 *     launch knows exactly which file/page killed it — and permanently moves
 *     that file to the pure-Java fallback renderer (see PdfRenderManager),
 *     so the SAME file can never kill the app twice.
 */
@Singleton
class CrashReporter @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /** A crash the user should be told about once (then it is deleted). */
    data class PendingReport(
        val file: File,
        val summary: String,
        val report: String
    )

    private val dir: File get() = File(context.filesDir, "diagnostics").apply { mkdirs() }
    private val ledgerFile: File get() = File(dir, "render_ledger.txt")
    private val blacklistFile: File get() = File(dir, "pdfium_blacklist.txt")

    private val _pending = MutableStateFlow<PendingReport?>(null)
    val pending: StateFlow<PendingReport?> = _pending

    private val breadcrumbs = ArrayDeque<String>()
    private var versionName = "?"
    private var installed = false

    /** Not @Volatile on purpose: the render ledger is only touched under the
     *  PdfRenderManager mutex (all renders are serialized through it). */
    private var currentMarker: String? = null

    @Synchronized
    fun crumb(message: String) {
        breadcrumbs.addLast("${now()} $message")
        while (breadcrumbs.size > 40) breadcrumbs.removeFirst()
    }

    private fun now(): String =
        SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())

    // ---- render ledger (native-crash forensic marker) ----------------------

    /**
     * Persists a marker BEFORE any operation handed to the platform renderer
     * (pdfium is native code: a SIGSEGV inside it kills the process and no
     * catch{} can stop it). Skips the disk write when the marker is unchanged
     * (rapid re-renders of the same page cost nothing).
     */
    fun markRenderStart(file: File, page: Int, op: String) {
        val marker = "${file.absolutePath}#$page $op"
        if (marker == currentMarker) return
        currentMarker = marker
        runCatching { ledgerFile.writeText(marker) }
    }

    /** Clears the marker once the operation survived. Idempotent. */
    fun markRenderEnd() {
        if (currentMarker == null) return
        currentMarker = null
        runCatching { ledgerFile.delete() }
    }

    // ---- pdfium quarantine --------------------------------------------------

    fun isPdfiumUnsafe(path: String): Boolean = runCatching {
        blacklistFile.useLines { lines -> lines.any { it.trim() == path } }
    }.getOrDefault(false)

    fun quarantineFromPdfium(path: String) {
        if (path.isBlank()) return
        runCatching {
            if (!isPdfiumUnsafe(path)) blacklistFile.appendText("$path\n")
        }
        crumb("file moved to the fallback PDF engine: $path")
    }

    // ---- install ------------------------------------------------------------

    fun install(versionName: String) {
        if (installed) return
        installed = true
        this.versionName = versionName
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { writeCrashLog("uncaught exception on thread ${thread.name}", throwable) }
            // Chain to the platform handler so the normal "app stopped" flow
            // (and process death) still happens — we only record, never hide.
            previous?.uncaughtException(thread, throwable)
        }
        // v2.3.8: the forensics scan (ledger read/delete + log listing) is
        // disk IO — it used to run synchronously in Application.onCreate on
        // the cold-start critical path. The report is published into the
        // StateFlow from IO; the dialog appears when it arrives.
        CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
            .launch { runCatching { startupForensics() } }
    }

    /**
     * Runs on every launch.
     *  - A stale render ledger means the previous process died INSIDE native
     *    pdfium code: quarantine the recorded file and tell the user.
     *  - Otherwise surface the newest unreported Java crash log, if any.
     */
    private fun startupForensics() {
        val stale = runCatching {
            if (ledgerFile.exists()) ledgerFile.readText().trim().takeIf { it.isNotEmpty() } else null
        }.getOrNull()
        if (stale != null) {
            runCatching { ledgerFile.delete() }
            currentMarker = null
            val path = stale.substringBefore('#').trim()
            if (path.isNotEmpty()) quarantineFromPdfium(path)
            val log = buildString {
                appendLine("NaNote v$versionName — native PDF renderer death")
                appendLine("time: ${Date()}")
                appendLine("device: ${deviceInfo()}")
                appendLine("died inside the platform PDF engine while processing: $stale")
                appendLine("action taken: that file now uses the safe fallback PDF engine.")
            }
            runCatching {
                val f = File(dir, "crash-${System.currentTimeMillis()}.log")
                f.writeText(log)
                _pending.value = PendingReport(
                    file = f,
                    summary = "توقف التطبيق أثناء عرض ملف PDF. " +
                        "تم تحويل هذا الملف تلقائياً إلى محرك العرض الآمن.\n" +
                        "The app stopped while displaying a PDF; that file now uses the safe fallback engine.",
                    report = log
                )
            }
            return
        }
        runCatching {
            dir.listFiles { f -> f.name.startsWith("crash-") && f.name.endsWith(".log") }
                ?.maxByOrNull { it.name }
                ?.let { f ->
                    _pending.value = PendingReport(
                        file = f,
                        summary = "توقف التطبيق في المرة السابقة. شارك التقرير لإصلاح السبب.\n" +
                            "The app stopped last time — share the report so the cause can be fixed.",
                        report = f.readText()
                    )
                }
        }
    }

    /** Called after the user dismissed (or shared) the report. */
    fun consume(report: PendingReport) {
        runCatching { report.file.delete() }
        if (_pending.value === report) _pending.value = null
    }

    // ---- crash log writing ----------------------------------------------------

    private fun writeCrashLog(header: String, throwable: Throwable) {
        val text = buildString {
            appendLine("NaNote v$versionName — crash report")
            appendLine("time: ${Date()}")
            appendLine("device: ${deviceInfo()}")
            appendLine(header)
            appendLine(Log.getStackTraceString(throwable))
            appendLine("recent activity:")
            synchronized(this@CrashReporter) { breadcrumbs.toList() }.forEach { appendLine("  $it") }
            runCatching {
                if (ledgerFile.exists()) {
                    appendLine("died holding a render marker: ${ledgerFile.readText().trim()}")
                }
            }
        }
        runCatching {
            // Keep at most 5 crash logs — delete the oldest ones first.
            dir.listFiles { f -> f.name.startsWith("crash-") && f.name.endsWith(".log") }
                ?.sortedByDescending { it.name }
                ?.drop(4)
                ?.forEach { it.delete() }
            File(dir, "crash-${System.currentTimeMillis()}.log").writeText(text)
        }
    }

    private fun deviceInfo(): String {
        val am = context.getSystemService(ActivityManager::class.java)
        val memClass = am?.memoryClass ?: -1
        val rt = Runtime.getRuntime()
        val heapMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        return "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, " +
            "memoryClass=${memClass}MB, heapUsed=${heapMb}MB"
    }
}
