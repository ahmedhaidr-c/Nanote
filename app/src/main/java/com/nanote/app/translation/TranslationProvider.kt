package com.nanote.app.translation

/** Translation providers integrated into the NaNote Translation Engine. */
enum class TranslationProviderId { MLKIT, MYMEMORY, LIBRETRANSLATE, DEEPL, MICROSOFT }

sealed interface TranslationOutcome {
    data class Success(val text: String, val detectedSource: String? = null) : TranslationOutcome
    data class Failure(val message: String, val cause: Cause = Cause.UNKNOWN) : TranslationOutcome
    enum class Cause { OFFLINE, NO_NETWORK, BAD_KEY, CONFIG, UNSUPPORTED_LANGUAGE, UNKNOWN }
}

/** Progress of an on-device language-pack download. */
sealed interface PackDownloadState {
    data object Idle : PackDownloadState
    data class Downloading(val progress: Int) : PackDownloadState
    data object Done : PackDownloadState
    data class Failed(val message: String) : PackDownloadState
}

/**
 * Unified interface every translation provider implements. The UI and the
 * engine only talk to this contract — adding a provider never touches the UI.
 */
interface TranslationProvider {
    val id: TranslationProviderId
    val displayName: String

    /** True when the provider needs the internet. */
    val requiresNetwork: Boolean

    /** True when a user API key must be configured before use. */
    val requiresApiKey: Boolean

    /** False when mandatory configuration (API key / instance URL) is missing. */
    suspend fun isConfigured(): Boolean

    /**
     * Translates [text] from [source] ("auto" allowed) to [target].
     * Must never throw — return a Failure outcome instead.
     */
    suspend fun translate(text: String, source: String, target: String): TranslationOutcome
}
