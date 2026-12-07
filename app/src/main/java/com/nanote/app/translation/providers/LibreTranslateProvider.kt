package com.nanote.app.translation.providers

import com.nanote.app.translation.TranslationOutcome
import com.nanote.app.translation.TranslationProvider
import com.nanote.app.translation.TranslationProviderId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LibreTranslate — open-source translation engine. The user configures the
 * instance URL (self-hosted or a public instance) and an optional API key.
 * Only the official REST API is used.
 */
@Singleton
class LibreTranslateProvider @Inject constructor(
    private val store: com.nanote.app.translation.TranslationStore
) : TranslationProvider {
    override val id = TranslationProviderId.LIBRETRANSLATE
    override val displayName = "LibreTranslate"
    override val requiresNetwork = true
    override val requiresApiKey = false

    /** Read from the settings each time (they can change at runtime). */
    @Volatile internal var instanceUrl: String = ""

    override suspend fun isConfigured(): Boolean = instanceUrl.isNotBlank()

    override suspend fun translate(text: String, source: String, target: String): TranslationOutcome {
        val base = instanceUrl.trim().trimEnd('/')
        if (base.isBlank()) {
            return TranslationOutcome.Failure("Set a LibreTranslate instance URL in Translation settings", TranslationOutcome.Cause.CONFIG)
        }
        val key = store.apiKey(TranslationProviderId.LIBRETRANSLATE)
        val body = buildString {
            append("{\"q\":")
            append(Json.encodeToString(kotlinx.serialization.serializer<String>(), text))
            append(",\"source\":\"").append(if (source == "auto") "auto" else source)
            append("\",\"target\":\"").append(target)
            append("\",\"format\":\"text\"")
            if (key.isNotBlank()) append(",\"api_key\":\"").append(key).append("\"")
            append("}")
        }
        return try {
            val (code, resp) = Http.post("$base/translate", body, "application/json")
            when {
                code == 200 -> {
                    val translated = Json.parseToJsonElement(resp).jsonObject["translatedText"]?.jsonPrimitive?.content
                    if (translated.isNullOrBlank()) TranslationOutcome.Failure("LibreTranslate returned no translation")
                    else TranslationOutcome.Success(translated)
                }
                code == 403 || code == 401 -> TranslationOutcome.Failure("LibreTranslate rejected the API key", TranslationOutcome.Cause.BAD_KEY)
                else -> TranslationOutcome.Failure("LibreTranslate error HTTP $code")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            TranslationOutcome.Failure(noNetworkOrMessage(e), TranslationOutcome.Cause.NO_NETWORK)
        }
    }

    /** Fetches the supported languages of the configured instance (settings screen). */
    suspend fun fetchLanguages(): List<String>? = runCatching {
        val (code, body) = Http.get("${instanceUrl.trim().trimEnd('/')}/languages")
        if (code != 200) return null
        Json.parseToJsonElement(body).jsonArray.mapNotNull { it.jsonObject["code"]?.jsonPrimitive?.content }
    }.getOrNull()
}
