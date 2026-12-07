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

    fun request(text: String, targetOverride: String? = null) {
        if (text.isBlank()) return
        popup.value = TranslationPopupRequest(original = text)
        state.value = TranslationUiState(original = text, target = targetOverride ?: "")
        scope.launch {
            val settings = store.settings.first()
            val dictionary = store.dictionary.first()
            val provider = runCatching { TranslationProviderId.valueOf(settings.provider) }
                .getOrDefault(TranslationProviderId.MLKIT)
            val target = targetOverride ?: settings.targetLanguage
            // Privacy: never send text to an online service without telling the user.
            if (settings.confirmOnline && engine.provider(provider).requiresNetwork) {
                confirmOnline.value = true
                state.value = TranslationUiState(
                    original = text, target = target, provider = provider.name,
                    needsOnlineConfirmation = true
                )
            } else {
                run(text, settings, dictionary, targetOverride = targetOverride)
            }
        }
    }

    /** Opens the popup with only an error message (e.g. nothing recognized). */
    fun showError(message: String) {
        popup.value = TranslationPopupRequest(original = "")
        state.value = TranslationUiState(error = message)
    }

    /** User accepted sending text to the online provider. */
    fun acceptOnline() {
        confirmOnline.value = false
        scope.launch {
            val settings = store.settings.first().copy(confirmOnline = false)
            val dictionary = store.dictionary.first()
            run(state.value.original, settings, dictionary, targetOverride = state.value.target.ifBlank { null })
        }
    }

    fun declineOnline() {
        confirmOnline.value = false
        state.value = state.value.copy(loading = false, needsOnlineConfirmation = false, error = "Cancelled — text was not sent anywhere")
    }

    /** Swap source and target, re-translate (detected source becomes the target). */
    fun swapAndRetranslate() {
        val s = state.value
        val newTarget = s.detectedSource ?: s.source
        val newText = s.translated ?: return
        scope.launch {
            val settings = store.settings.first()
            val dictionary = store.dictionary.first()
            run(newText, settings, dictionary, sourceOverride = s.target, targetOverride = newTarget)
        }
    }

    /** Re-run with explicit languages (language pickers in the popup). */
    fun retranslate(source: String, target: String) {
        scope.launch {
            val settings = store.settings.first()
            val dictionary = store.dictionary.first()
            run(state.value.original, settings, dictionary, sourceOverride = source, targetOverride = target)
        }
    }

    fun retry() {
        retranslate(state.value.source, state.value.target)
    }

    fun close() {
        popup.value = null
        state.value = TranslationUiState()
        confirmOnline.value = false
    }

    private suspend fun run(
        text: String,
        settings: TranslationSettings,
        dictionary: List<DictionaryEntry>,
        sourceOverride: String? = null,
        targetOverride: String? = null
    ) {
        engine.translate(text, settings, dictionary, sourceOverride, targetOverride) { s ->
            state.value = s
        }
    }
}

data class TranslationPopupRequest(val original: String)
