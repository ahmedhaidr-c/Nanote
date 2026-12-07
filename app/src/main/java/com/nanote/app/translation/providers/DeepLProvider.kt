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
 * DeepL API (official REST API). Requires a free or paid API key from
 * https://www.deepl.com/pro-api. Free keys end with ":fx" and use the
 * api-free host; paid keys use api.deepl.com.
 */
@Singleton
class DeepLProvider @Inject constructor(
    private val store: com.nanote.app.translation.TranslationStore
) : TranslationProvider {
    override val id = TranslationProviderId.DEEPL
    override val displayName = "DeepL"
    override val requiresNetwork = true
    override val requiresApiKey = true

    override suspend fun isConfigured(): Boolean = store.apiKey(id).isNotBlank()

    override suspend fun translate(text: String, source: String, target: String): TranslationOutcome {
        val key = store.apiKey(id)
        if (key.isBlank()) {
            return TranslationOutcome.Failure("Add your DeepL API key in Translation settings", TranslationOutcome.Cause.CONFIG)
        }
        val host = if (key.trim().endsWith(":fx")) "https://api-free.deepl.com" else "https://api.deepl.com"
        // DeepL expects uppercase target tags for some languages; both work, keep tag as-is.
        val body = buildString {
            append("text=").append(Http.encode(text))
            append("&target_lang=").append(Http.encode(target.uppercase()))
            if (source != "auto") append("&source_lang=").append(Http.encode(source.uppercase()))
        }
        return try {
            // Auth goes in the Authorization header (auth_key query param removed —
            // an empty "?auth_key=" could be rejected by the API).
            val (code, resp) = Http.post(
                "$host/v2/translate", body, "application/x-www-form-urlencoded",
                headers = mapOf("Authorization" to "DeepL-AuthKey $key")
            )
            when {
                code == 200 -> {
                    val translated = Json.parseToJsonElement(resp).jsonObject["translations"]?.jsonArray
                        ?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.content
                    if (translated.isNullOrBlank()) TranslationOutcome.Failure("DeepL returned no translation")
                    else TranslationOutcome.Success(translated)
                }
                code == 403 || code == 401 -> TranslationOutcome.Failure("DeepL rejected the API key", TranslationOutcome.Cause.BAD_KEY)
                code == 456 -> TranslationOutcome.Failure("DeepL character quota exceeded for this key")
                else -> TranslationOutcome.Failure("DeepL error HTTP $code")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            TranslationOutcome.Failure(noNetworkOrMessage(e), TranslationOutcome.Cause.NO_NETWORK)
        }
    }
}
