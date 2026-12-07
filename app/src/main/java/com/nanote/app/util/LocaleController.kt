package com.nanote.app.util

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Applies the user-chosen app language (English / Arabic / system) to the
 * activity context before the UI inflates, and recreates the activity when
 * the choice changes. Uses a tiny synchronous preference mirror so the locale
 * is available already in attachBaseContext (before DataStore loads).
 */
object LocaleController {
    private const val PREFS = "nanote_locale"
    private const val KEY = "app_language"

    fun persisted(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "SYSTEM") ?: "SYSTEM"

    fun persist(context: Context, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, value).apply()
    }

    /** Wraps the given base context with the stored locale (no-op for SYSTEM). */
    fun apply(base: Context): Context {
        val tag = persisted(base)
        if (tag == "SYSTEM") {
            // Reset the JVM default (an earlier forced locale must not leak into
            // libraries that read Locale.getDefault after switching back).
            val system = base.resources.configuration.locales[0]
            Locale.setDefault(system)
            return base
        }
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        // Keep the layout direction in sync so RTL mirroring is correct.
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    /** Called from the settings screen after the stored language changed. */
    fun languageChanged(activity: Activity) {
        activity.recreate()
    }

    /** Current effective locale tag for logging / TTS defaults. */
    fun currentTag(context: Context): String {
        val stored = persisted(context)
        return if (stored != "SYSTEM") stored
        else Locale.getDefault().toLanguageTag().substringBefore('-').ifBlank { "en" }
    }
}
