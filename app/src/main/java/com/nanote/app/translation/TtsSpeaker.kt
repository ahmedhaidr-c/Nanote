package com.nanote.app.translation

import android.content.Context
import android.speech.tts.TextToSpeech
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Speaks translations with the device's Text-to-Speech engine (if available). */
@Singleton
class TtsSpeaker @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var tts: TextToSpeech? = null
    // Written from the TTS init callback (binder thread), read from the UI
    // thread — must be volatile to be visible.
    @Volatile private var ready = false

    private fun ensure() {
        if (tts != null) return
        tts = TextToSpeech(context) { status -> ready = status == TextToSpeech.SUCCESS }
    }

    /** True when the device can speak the given language. */
    fun isAvailable(languageTag: String): Boolean {
        ensure()
        if (!ready) return false
        val loc = Locale.forLanguageTag(languageTag)
        return runCatching { tts!!.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
    }

    fun speak(text: String, languageTag: String) {
        ensure()
        val engine = tts ?: return
        engine.stop()
        engine.language = Locale.forLanguageTag(languageTag)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nanote-translation")
    }

    fun stop() {
        runCatching { tts?.stop() }
    }
}
