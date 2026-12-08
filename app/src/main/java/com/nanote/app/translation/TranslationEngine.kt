package com.nanote.app.translation

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.nanote.app.translation.providers.MlKitProvider
import com.nanote.app.translation.providers.MyMemoryProvider
import com.nanote.app.translation.providers.MyMemoryEmail
import com.nanote.app.translation.providers.LibreTranslateProvider
import com.nanote.app.translation.providers.DeepLProvider
import com.nanote.app.translation.providers.MicrosoftProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** State of one translation request shown by the UI. */
data class TranslationUiState(
    val original: String = "",
    val source: String = "auto",
    val target: String = "ar",
    val detectedSource: String? = null,
    val translated: String? = null,
    val provider: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val needsOnlineConfirmation: Boolean = false,
    val medical: Boolean = false
)

/**
 * NaNote Translation Engine — the central, UI-independent orchestrator.
 *
 * Pipeline: receive text → detect language → pre-process (medical glossary)
 * → pick the configured provider → translate → post-process (preferred
 * dictionary terms) → cache → optional history → emit to the UI.
 *
 * Changing or adding a provider never touches the UI: everything behind the
 * [TranslationProvider] contract.
 */
@Singleton
class TranslationEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: TranslationStore,
    val mlKit: MlKitProvider,
    val myMemory: MyMemoryProvider,
    val libreTranslate: LibreTranslateProvider,
    val deepL: DeepLProvider,
    val microsoft: MicrosoftProvider
) {
    private val providers: Map<TranslationProviderId, TranslationProvider> = mapOf(
        TranslationProviderId.MLKIT to mlKit,
        TranslationProviderId.MYMEMORY to myMemory,
        TranslationProviderId.LIBRETRANSLATE to libreTranslate,
        TranslationProviderId.DEEPL to deepL,
        TranslationProviderId.MICROSOFT to microsoft
    )

    /** In-memory LRU-ish cache for repeated translations (never persisted). */
    private val cache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 200
    }
    private val cacheMutex = Mutex()

    /** Currently running request — cancelled when a new one starts. */
    private var runningJob: Job? = null
    private val jobMutex = Mutex()

    fun provider(id: TranslationProviderId): TranslationProvider = providers.getValue(id)

    fun allProviders(): List<TranslationProvider> = providers.values.toList()

    // ---- Language detection -----------------------------------------------------

    /** Detects the language of [text]; ML Kit first, script heuristic fallback. */
    suspend fun detectLanguage(text: String): String {
        if (text.isBlank()) return "en"
        // ML Kit identification works fully on-device.
        mlKit.detectLanguage(text)?.let { return normalizeDetected(it) }
        return heuristicDetect(text)
    }

    private fun normalizeDetected(tag: String): String =
        tag.lowercase().substringBefore('-').let { short ->
            // Map full names ML Kit sometimes returns ("english") to tags.
            when (short) {
                "english" -> "en"; "arabic" -> "ar"; "french" -> "fr"; "german" -> "de"
                "spanish" -> "es"; "italian" -> "it"; "portuguese" -> "pt"; "russian" -> "ru"
                "turkish" -> "tr"; "persian" -> "fa"; "chinese" -> "zh"; "japanese" -> "ja"
                "korean" -> "ko"; "hindi" -> "hi"; "urdu" -> "ur"
                else -> short
            }
        }

    /** Script-ratio heuristic — reliable for the distinctive scripts. */
    private fun heuristicDetect(text: String): String {
        var arabic = 0; var cyrillic = 0; var han = 0; var hangul = 0; var kana = 0; var latin = 0
        for (ch in text) {
            val block = Character.UnicodeBlock.of(ch) ?: continue
            when {
                block == Character.UnicodeBlock.ARABIC -> arabic++
                block == Character.UnicodeBlock.CYRILLIC -> cyrillic++
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS -> han++
                block == Character.UnicodeBlock.HANGUL_SYLLABLES -> hangul++
                block == Character.UnicodeBlock.HIRAGANA || block == Character.UnicodeBlock.KATAKANA -> kana++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latin++
            }
        }
        val max = listOf(arabic, cyrillic, han, hangul, kana, latin).max()
        return when {
            max == 0 -> "en"
            max == arabic -> "ar"
            max == cyrillic -> "ru"
            max == hangul -> "ko"
            max == kana -> "ja"
            max == han -> "zh"
            else -> "en"
        }
    }

    // ---- Network ----------------------------------------------------------------

    fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // ---- Medical / scientific mode ----------------------------------------------

    /** Abbreviations & units that must survive translation untouched. */
    private val protectedTokens = listOf(
        "mg", "mcg", "ml", "IV", "im", "po", "BP", "HR", "RR", "SpO2", "Na+", "K+", "Ca2+",
        "WBC", "RBC", "Hb", "Hct", "ALT", "AST", "BMI", "CPR", "ECG", "MRI", "CT", "US",
        "qid", "tid", "bid", "qd", "prn", "stat", "NPO", "SOB", "CVA", "MI", "CHF", "CKD"
    )

    internal fun protectMedical(text: String): Pair<String, Map<String, String>> {
        val placeholders = HashMap<String, String>()
        var out = text
        protectedTokens.forEachIndexed { i, tok ->
            val regex = Regex("(?<![\\p{L}])${Regex.escape(tok)}(?![\\p{L}])")
            if (regex.containsMatchIn(out)) {
                val ph = "⟦T$i⟧"
                out = regex.replace(out, ph)
                placeholders[ph] = tok
            }
        }
        // Dictionary terms are protected too (their preferred translation is applied after).
        return out to placeholders
    }

    internal fun restoreProtected(text: String, placeholders: Map<String, String>): String {
        var out = text
        placeholders.forEach { (ph, tok) -> out = out.replace(ph, tok) }
        return out
    }

    // ---- Main entry --------------------------------------------------------------

    /**
     * Translates [text] and emits progress into [onState]. Cancels any
     * previous request. [settings] come from the store (caller reads them so
     * the UI can also show the online-confirmation gate when required).
     */
    suspend fun translate(
        text: String,
        settings: TranslationSettings,
        dictionary: List<DictionaryEntry>,
        sourceOverride: String? = null,
        targetOverride: String? = null,
        onState: (TranslationUiState) -> Unit
    ) {
        // Cancel the previous request if still running.
        jobMutex.withLock { runningJob?.cancel() }
        val job = kotlinx.coroutines.currentCoroutineContext()[Job]
        jobMutex.withLock { runningJob = job }
        try {
            translateCore(text, settings, dictionary, sourceOverride, targetOverride, onState)
        } finally {
            jobMutex.withLock { if (runningJob === job) runningJob = null }
        }
    }

    /**
     * The translation pipeline WITHOUT the per-request job management — used
     * by document translation, which runs many chunks inside ONE coroutine and
     * must never cancel its own job.
     */
    private suspend fun translateCore(
        text: String,
        settings: TranslationSettings,
        dictionary: List<DictionaryEntry>,
        sourceOverride: String? = null,
        targetOverride: String? = null,
        onState: (TranslationUiState) -> Unit
    ) {
        val target = targetOverride ?: settings.targetLanguage
        val sourcePref = sourceOverride ?: if (settings.autoDetect) "auto" else settings.sourceLanguage
        var state = TranslationUiState(
            original = text, source = sourcePref, target = target,
            provider = settings.provider, loading = true, medical = settings.medicalMode
        )
        onState(state)

        val providerId = runCatching { TranslationProviderId.valueOf(settings.provider) }
            .getOrDefault(TranslationProviderId.MLKIT)
        val provider = provider(providerId)

        // Keep provider-config bridges in sync with the settings.
        libreTranslate.instanceUrl = settings.libreUrl
        microsoft.region = settings.microsoftRegion
        MyMemoryEmail.value = settings.myMemoryEmail

        if (provider.requiresNetwork && !isOnline()) {
            onState(state.copy(loading = false, error = "No internet connection — enable Wi-Fi/mobile data or use the on-device provider"))
            return
        }
        if (!provider.isConfigured()) {
            onState(state.copy(loading = false, error = "Provider \"${provider.displayName}\" is not configured yet — open Translation settings"))
            return
        }

        try {
            // 1. Detect the source language.
            val detected = if (sourcePref == "auto") detectLanguage(text) else sourcePref
            state = state.copy(detectedSource = if (sourcePref == "auto") detected else null)
            if (detected == target) {
                onState(state.copy(loading = false, error = "The text is already in ${Languages.nameOf(target)}"))
                return
            }

            // 2. Cache hit?
            val cacheKey = "$providerId|$detected|$target|$text"
            cacheMutex.withLock { cache[cacheKey] }?.let { cached ->
                onState(state.copy(translated = cached, loading = false))
                recordHistory(settings, text, cached, detected, target, providerId)
                return
            }

            // 3. Pre-processing: protect medical tokens and personal-dictionary
            //    terms with placeholders so they survive the provider untouched.
            var toTranslate = text
            var placeholders: Map<String, String> = emptyMap()
            if (settings.medicalMode) {
                val (protectedText, ph) = protectMedical(text)
                toTranslate = protectedText
                placeholders = ph
            }
            var phIndex = placeholders.size
            val glossary = LinkedHashMap<String, String>()
            dictionary.forEach { entry ->
                if (entry.term.isBlank() || entry.translation.isBlank()) return@forEach
                val regex = Regex("(?<![\\p{L}])${Regex.escape(entry.term)}(?![\\p{L}])", RegexOption.IGNORE_CASE)
                if (regex.containsMatchIn(toTranslate)) {
                    val ph = "⟦D$phIndex⟧"
                    toTranslate = regex.replace(toTranslate, ph)
                    placeholders = placeholders + (ph to entry.translation)
                    glossary[entry.term] = entry.translation
                }
            }

            // 4. Provider call.
            val outcome = provider.translate(toTranslate, detected, target)
            when (outcome) {
                is TranslationOutcome.Success -> {
                    var translated = outcome.text
                    // 5. Post-process: restore protected tokens with the
                    //    preferred forms (medical tokens as-is, dictionary terms
                    //    with the user's preferred translations).
                    if (placeholders.isNotEmpty()) translated = restoreProtected(translated, placeholders)
                    // Medical mode: show the original term beside its
                    // translation ("Hypertension — ارتفاع ضغط الدم").
                    if (settings.medicalMode && settings.showOriginalTerms && glossary.isNotEmpty()) {
                        translated += "\n\n" + glossary.entries.joinToString("\n") { "${it.key} — ${it.value}" }
                    }
                    cacheMutex.withLock { cache[cacheKey] = translated }
                    onState(state.copy(translated = translated, loading = false))
                    recordHistory(settings, text, translated, detected, target, providerId)
                }
                is TranslationOutcome.Failure -> {
                    onState(state.copy(loading = false, error = outcome.message))
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            onState(state.copy(loading = false, error = e.message ?: "Translation failed"))
        }
    }

    private suspend fun recordHistory(
        settings: TranslationSettings,
        original: String,
        translated: String,
        source: String,
        target: String,
        provider: TranslationProviderId
    ) {
        if (!settings.saveHistory) return
        store.addHistory(
            TranslationHistoryItem(
                id = System.currentTimeMillis(),
                original = original,
                translated = translated,
                source = source,
                target = target,
                provider = provider.name,
                timestamp = System.currentTimeMillis()
            )
        )
        // Update recent languages.
        val recent = (listOf(target, source) + settings.recentLanguages).distinct().take(6)
        store.updateSettings { it.copy(recentLanguages = recent) }
    }

    /** Translate a whole document chunk list, reporting progress (0..100). */
    suspend fun translateDocument(
        chunks: List<String>,
        settings: TranslationSettings,
        dictionary: List<DictionaryEntry>,
        onProgress: (Int) -> Unit,
        onChunk: (index: Int, translated: String) -> Unit,
        isCancelled: () -> Boolean
    ): Boolean {
        var done = 0
        for ((i, chunk) in chunks.withIndex()) {
            if (isCancelled()) return false
            var result: String? = null
            translateCore(chunk, settings, dictionary, onState = { s ->
                s.translated?.let { result = it }
            })
            if (result == null) return false
            onChunk(i, result!!)
            done++
            onProgress(done * 100 / chunks.size)
        }
        return true
    }
}
