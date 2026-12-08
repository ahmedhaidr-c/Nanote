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
 * Microsoft Azure Translator (official REST API v3). Requires a key from the
 * Azure portal (free tier: 2 M characters/month); an optional region is
 * needed for regional resources.
 */
@Singleton
class MicrosoftProvider @Inject constructor(
    private val store: com.nanote.app.translation.TranslationStore
) : TranslationProvider {
    override val id = TranslationProviderId.MICROSOFT
    override val displayName = "Microsoft Translator"
    override val requiresNetwork = true
    override val requiresApiKey = true

    /** Optional Azure region, kept up to date by the engine from the settings. */
    @Volatile internal var region: String = ""

    override suspend fun isConfigured(): Boolean = store.apiKey(id).isNotBlank()

    override suspend fun translate(text: String, source: String, target: String): TranslationOutcome {
        val key = store.apiKey(id)
        if (key.isBlank()) {
            return TranslationOutcome.Failure("Add your Microsoft Translator key in Translation settings", TranslationOutcome.Cause.CONFIG)
        }
        val body = buildString {
            append("[{\"Text\":")
            append(Json.encodeToString(kotlinx.serialization.serializer<String>(), text))
            append("}]")
        }
        val headers = buildMap {
            put("Ocp-Apim-Subscription-Key", key)
            // An empty region header makes Azure reject global-resource keys
            // with a 400 — only send it when one is actually configured.
            if (region.isNotBlank()) put("Ocp-Apim-Subscription-Region", region)
        }
        val url = "https://api.cognitive.microsofttranslator.com/translate?api-version=3.0&to=$target" +
            (if (source != "auto") "&from=$source" else "")
        return try {
            val (code, resp) = Http.post(url, body, "application/json", headers)
            when {
                code == 200 -> {
                    val translated = Json.parseToJsonElement(resp).jsonArray.firstOrNull()
                        ?.jsonObject?.get("translations")?.jsonArray?.firstOrNull()
                        ?.jsonObject?.get("text")?.jsonPrimitive?.content
                    if (translated.isNullOrBlank()) TranslationOutcome.Failure("Microsoft Translator returned no translation")
                    else TranslationOutcome.Success(translated)
                }
                code == 401 || code == 403 -> TranslationOutcome.Failure("Microsoft Translator rejected the key", TranslationOutcome.Cause.BAD_KEY)
                else -> TranslationOutcome.Failure("Microsoft Translator error HTTP $code")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            TranslationOutcome.Failure(noNetworkOrMessage(e), TranslationOutcome.Cause.NO_NETWORK)
        }
    }
}
