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
        // Build the JSON properly — a key containing " or \ must not break the
        // request body (and gets a clear error instead of a misleading 400).
        fun jsonFor(piece: String): String = buildString {
            append("{\"q\":")
            append(Json.encodeToString(kotlinx.serialization.serializer<String>(), piece))
            append(",\"source\":")
            append(Json.encodeToString(kotlinx.serialization.serializer<String>(), if (source == "auto") "auto" else source))
            append(",\"target\":")
            append(Json.encodeToString(kotlinx.serialization.serializer<String>(), target))
            append(",\"format\":\"text\"")
            if (key.isNotBlank()) {
                append(",\"api_key\":")
                append(Json.encodeToString(kotlinx.serialization.serializer<String>(), key))
            }
            append("}")
        }
        // Official instances cap q around 5k chars — chunk long texts at
        // sentence boundaries (same strategy as MyMemory).
        val pieces = chunk(text, 4800, 40) ?: return TranslationOutcome.Failure("Text too long for LibreTranslate (max ~4800 characters per request)")
        return try {
            val results = ArrayList<String>(pieces.size)
            for (piece in pieces) {
                if (piece.isBlank()) continue
                val (code, resp) = Http.post("$base/translate", jsonFor(piece), "application/json")
                when {
                    code == 200 -> {
                        val translated = Json.parseToJsonElement(resp).jsonObject["translatedText"]?.jsonPrimitive?.content
                        if (translated.isNullOrBlank())
                            return TranslationOutcome.Failure("LibreTranslate returned no translation")
                        results.add(translated)
                    }
                    code == 403 || code == 401 -> return TranslationOutcome.Failure("LibreTranslate rejected the API key", TranslationOutcome.Cause.BAD_KEY)
                    else -> return TranslationOutcome.Failure("LibreTranslate error HTTP $code")
                }
            }
            TranslationOutcome.Success(results.joinToString(" "))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            TranslationOutcome.Failure(noNetworkOrMessage(e), TranslationOutcome.Cause.NO_NETWORK)
        }
    }

    /** Splits [text] into <=[maxLen] pieces at sentence/word boundaries; null if too long. */
    private fun chunk(text: String, maxLen: Int, maxChunks: Int): List<String>? {
        if (text.length <= maxLen) return listOf(text)
        val pieces = ArrayList<String>()
        var remaining = text
        while (remaining.isNotEmpty()) {
            if (remaining.length <= maxLen) { pieces.add(remaining); break }
            val window = remaining.substring(0, maxLen)
            val cut = window.lastIndexOfAny(charArrayOf('.', '!', '?', '،', '۔', '\n'))
                .takeIf { it > maxLen / 3 } ?: window.lastIndexOf(' ').takeIf { it > 0 }
                ?: (maxLen - 1)
            val piece = remaining.substring(0, cut + 1).trim()
            if (piece.isNotEmpty()) pieces.add(piece)
            remaining = remaining.substring(cut + 1).trim()
            if (pieces.size >= maxChunks && remaining.isNotEmpty()) return null
        }
        return pieces
    }

    /** Fetches the supported languages of the configured instance (settings screen). */
    suspend fun fetchLanguages(): List<String>? = runCatching {
        val (code, body) = Http.get("${instanceUrl.trim().trimEnd('/')}/languages")
        if (code != 200) return null
        Json.parseToJsonElement(body).jsonArray.mapNotNull { it.jsonObject["code"]?.jsonPrimitive?.content }
    }.getOrNull()
}
