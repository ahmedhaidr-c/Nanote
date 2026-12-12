package com.nanote.app.translation.providers

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.nanote.app.translation.TranslationOutcome
import com.nanote.app.translation.TranslationProvider
import com.nanote.app.translation.TranslationProviderId
import com.nanote.app.util.runCatchingCancellable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fully on-device translation via ML Kit. Language packs (~30 MB each) are
 * downloaded on demand and then work with no internet at all. Text never
 * leaves the device with this provider.
 */
@Singleton
class MlKitProvider @Inject constructor(
    @ApplicationContext private val context: Context
) : TranslationProvider {

    override val id = TranslationProviderId.MLKIT
    override val displayName = "On-device (ML Kit)"
    override val requiresNetwork = false
    override val requiresApiKey = false

    /** ML Kit needs Play Services; without it the provider reports not configured. */
    override suspend fun isConfigured(): Boolean {
        // Opening a throw-away client is the cheap capability probe; it is
        // always closed again (no dangling native resources).
        return runCatching {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(TranslateLanguage.ENGLISH)
                    .setTargetLanguage(TranslateLanguage.ARABIC)
                    .build()
            ).use { true }
        }.getOrDefault(false)
    }

    override suspend fun translate(text: String, source: String, target: String): TranslationOutcome {
        val srcTag = if (source == "auto") "en" else source
        val src = TranslateLanguage.fromLanguageTag(srcTag)
        val tgt = TranslateLanguage.fromLanguageTag(target)
        if (src == null || tgt == null) {
            return TranslationOutcome.Failure("Language not supported on-device", TranslationOutcome.Cause.UNSUPPORTED_LANGUAGE)
        }
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(src)
            .setTargetLanguage(tgt)
            .build()
        val translator = Translation.getClient(options)
        return try {
            // Downloads the language pack on first use (needs internet once),
            // then everything runs offline.
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            val result = translator.translate(text).await()
            TranslationOutcome.Success(result)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val offline = e.message?.contains("offline", ignoreCase = true) == true
            TranslationOutcome.Failure(
                if (offline) "Language pack not downloaded yet — connect once to download it, or choose an online provider"
                else (e.message ?: "On-device translation failed"),
                if (offline) TranslationOutcome.Cause.OFFLINE else TranslationOutcome.Cause.UNKNOWN
            )
        } finally {
            translator.close()
        }
    }

    /** On-device language identification (used for auto-detect). */
    // v2.3.8: runCatchingCancellable — plain runCatching swallowed
    // CancellationException, so cancelling the identification left the
    // popup reporting a bogus "detection failed" error.
    suspend fun detectLanguage(text: String): String? = runCatchingCancellable {
        val client = LanguageIdentification.getClient()
        try {
            client.identifyLanguage(text).await().takeIf { it != "und" }
        } finally {
            client.close()
        }
    }.getOrNull()

    /** Pre-downloads a language pack for offline use (settings > offline packs). */
    suspend fun downloadPack(sourceTag: String, targetTag: String): Boolean {
        val src = TranslateLanguage.fromLanguageTag(sourceTag) ?: return false
        val tgt = TranslateLanguage.fromLanguageTag(targetTag) ?: return false
        val translator = Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(tgt).build()
        )
        return try {
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        } finally {
            translator.close()
        }
    }
}
