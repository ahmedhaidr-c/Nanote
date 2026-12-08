package com.nanote.app.translation.providers

import com.nanote.app.translation.TranslationOutcome
import com.nanote.app.translation.TranslationProvider
import com.nanote.app.translation.TranslationProviderId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/** Shared HTTPS helper for the online providers (no extra network dependency). */
internal object Http {
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            try {
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                code to body
            } finally {
                conn.disconnect()
            }
        }

    suspend fun post(url: String, body: String, contentType: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.setRequestProperty("Content-Type", contentType)
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            try {
                conn.outputStream.use { it.write(body.toByteArray()) }
                val code = conn.responseCode
                val stream = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                code to stream
            } finally {
                conn.disconnect()
            }
        }

    fun encode(s: String) = URLEncoder.encode(s, "UTF-8")
}

internal fun noNetworkOrMessage(e: Exception): String =
    if (e is java.io.IOException) "No internet connection" else (e.message ?: "Network request failed")

/**
 * MyMemory (https://mymemory.translated.net) — a free public translation API
 * with a documented, keyless anonymous quota (~5 000 chars/day; an optional
 * contact e-mail raises it). Used through its official REST API only.
 */
@Singleton
class MyMemoryProvider @Inject constructor() : TranslationProvider {
    override val id = TranslationProviderId.MYMEMORY
    override val displayName = "MyMemory (free)"
    override val requiresNetwork = true
    override val requiresApiKey = false

    override suspend fun isConfigured(): Boolean = true

    override suspend fun translate(text: String, source: String, target: String): TranslationOutcome {
        if (text.isBlank()) return TranslationOutcome.Failure("Nothing to translate")
        // The free API accepts max 500 chars per request — long selections are
        // chunked on sentence/word boundaries and translated sequentially.
        val chunks = chunk(text, maxLen = 450, maxChunks = 10)
        if (chunks == null) {
            return TranslationOutcome.Failure(
                "Text too long for the free MyMemory quota (about 4 500 characters per request) — use an online provider with higher limits"
            )
        }
        val src = if (source == "auto") "autodetect" else source
        val email = MyMemoryEmail.value
        val results = ArrayList<String>(chunks.size)
        for (chunkText in chunks) {
            val url = buildString {
                append("https://api.mymemory.translated.net/get?q=")
                append(Http.encode(chunkText))
                append("&langpair=").append(src).append("|").append(target)
                if (email.isNotBlank()) append("&de=").append(Http.encode(email))
            }
            val translated: String?
            try {
                val (code, body) = Http.get(url)
                if (code != 200) return TranslationOutcome.Failure("MyMemory error HTTP $code")
                val obj = Json.parseToJsonElement(body).jsonObject
                val status = obj["responseStatus"]?.jsonPrimitive?.content
                if (status != null && status != "200") {
                    return TranslationOutcome.Failure(
                        "MyMemory refused the request (status $status) — the free daily quota may be exhausted"
                    )
                }
                translated = obj["responseData"]?.jsonObject?.get("translatedText")?.jsonPrimitive?.content
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                return TranslationOutcome.Failure(noNetworkOrMessage(e), TranslationOutcome.Cause.NO_NETWORK)
            }
            if (translated.isNullOrBlank()) return TranslationOutcome.Failure("MyMemory returned no translation")
            results.add(translated)
        }
        return TranslationOutcome.Success(results.joinToString(" "))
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
            // A window of only spaces would send an empty q and fail the whole
            // request with a confusing API error — skip it.
            if (piece.isNotEmpty()) pieces.add(piece)
            remaining = remaining.substring(cut + 1).trim()
            if (pieces.size >= maxChunks && remaining.isNotEmpty()) return null
        }
        return pieces
    }
}

/** The engine keeps the optional contact e-mail here (raised free quota). */
internal object MyMemoryEmail {
    @Volatile var value: String = ""
}
