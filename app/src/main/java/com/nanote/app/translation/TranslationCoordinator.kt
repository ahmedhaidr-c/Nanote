package com.nanote.app.translation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared coordinator between the editor (which requests translations for the
 * current selection) and the floating translation popup. Being a singleton,
 * any screen can open the popup without owning the translation state.
 */
@Singleton
class TranslationCoordinator @Inject constructor(
    private val engine: TranslationEngine,
    private val store: TranslationStore,
    val tts: TtsSpeaker
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Non-null while the translation popup should be visible. */
    val popup = MutableStateFlow<TranslationPopupRequest?>(null)

    val state = MutableStateFlow(TranslationUiState())

    /** True when the online-confirmation gate is pending for the current request. */
    val confirmOnline = MutableStateFlow(false)

    /** Provider of the current/last request — used to filter offered languages. */
    val currentProvider = MutableStateFlow(TranslationProviderId.MLKIT)

    /** Text pending confirmation (kept for the gated run). */
    private var pendingText: String? = null
    private var pendingSource: String? = null
    private var pendingTarget: String? = null

    fun request(text: String, targetOverride: String? = null) {
        if (text.isBlank()) return
        popup.value = TranslationPopupRequest(original = text)
        state.value = TranslationUiState(original = text, target = targetOverride ?: "")
        prepareAndRun(text, sourceOverride = null, targetOverride = targetOverride)
    }

    /** Opens the popup with only an error message (e.g. nothing recognized). */
    fun showError(message: String) {
        popup.value = TranslationPopupRequest(original = "")
        state.value = TranslationUiState(error = message)
    }

    /** Swap source and target, translating the (possibly user-edited) result. */
    fun swapAndRetranslate(editedOriginal: String? = null, editedResult: String? = null) {
        val s = state.value
        val newTarget = s.detectedSource ?: s.source
        val newText = (editedResult ?: s.translated) ?: return
        prepareAndRun(newText, sourceOverride = s.target, targetOverride = newTarget)
    }

    /**
     * Re-run with explicit languages and (optionally) the user-edited original
     * text — corrections typed into the popup's original field are respected.
     */
    fun retranslate(source: String, target: String, editedOriginal: String? = null) {
        val text = editedOriginal?.takeIf { it.isNotBlank() } ?: state.value.original
        if (text.isBlank()) return
        prepareAndRun(text, sourceOverride = source, targetOverride = target)
    }

    /** User accepted sending text to the online provider. */
    fun acceptOnline() {
        confirmOnline.value = false
        val text = pendingText
        if (text != null) {
            // v2.3.8: snapshot the pending languages before launching — a new
            // request could overwrite them while the coroutine is still starting,
            // sending the old text with the NEW language pair.
            val src = pendingSource
            val tgt = pendingTarget
            scope.launch {
                val settings = store.settings.first().copy(confirmOnline = false)
                val dictionary = store.dictionary.first()
                engine.translate(text, settings, dictionary, src, tgt) { s ->
                    state.value = s
                }
            }
        }
        pendingText = null; pendingSource = null; pendingTarget = null
    }

    fun declineOnline() {
        confirmOnline.value = false
        pendingText = null; pendingSource = null; pendingTarget = null
        state.value = state.value.copy(loading = false, needsOnlineConfirmation = false, error = "Cancelled — text was not sent anywhere")
    }

    /** Readable provider name for the popup footer (never a raw enum). */
    fun providerDisplayName(): String =
        engine.provider(currentProvider.value).displayName

    /** Languages offered by the current provider (capability-honest). */
    fun offeredLanguages(): List<TranslationLanguage> =
        Languages.forProvider(currentProvider.value)

    fun close() {
        popup.value = null
        state.value = TranslationUiState()
        confirmOnline.value = false
        pendingText = null; pendingSource = null; pendingTarget = null
    }

    /**
     * Privacy gate + run. EVERY translation path goes through here, so text
     * can never reach an online provider without the explicit confirmation
     * when the user enabled it.
     */
    private fun prepareAndRun(text: String, sourceOverride: String?, targetOverride: String?) {
        scope.launch {
            val settings = store.settings.first()
            val dictionary = store.dictionary.first()
            val provider = runCatching { TranslationProviderId.valueOf(settings.provider) }
                .getOrDefault(TranslationProviderId.MLKIT)
            currentProvider.value = provider
            val target = targetOverride ?: settings.targetLanguage
            if (settings.confirmOnline && engine.provider(provider).requiresNetwork) {
                // Hold the request until the user accepts — nothing leaves the device.
                pendingText = text; pendingSource = sourceOverride; pendingTarget = target
                confirmOnline.value = true
                state.value = TranslationUiState(
                    original = text, target = target, provider = provider.name,
                    needsOnlineConfirmation = true
                )
            } else {
                engine.translate(text, settings, dictionary, sourceOverride, targetOverride) { s ->
                    state.value = s
                }
            }
        }
    }
}

data class TranslationPopupRequest(val original: String)
