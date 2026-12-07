package com.nanote.app.translation

/**
 * Language catalog of the NaNote Translation Engine.
 *
 * Capability flags are per-provider and intentionally conservative: a language
 * is only offered for a provider when that provider actually supports it.
 * LibreTranslate support depends on the configured instance — the static list
 * covers the languages of the official instances.
 */
data class TranslationLanguage(
    val tag: String,
    val englishName: String,
    val nativeName: String,
    val rtl: Boolean = false
)

object Languages {
    val ARABIC = TranslationLanguage("ar", "Arabic", "العربية", rtl = true)
    val ENGLISH = TranslationLanguage("en", "English", "English")

    val ALL: List<TranslationLanguage> = listOf(
        ARABIC,
        ENGLISH,
        TranslationLanguage("fr", "French", "Français"),
        TranslationLanguage("de", "German", "Deutsch"),
        TranslationLanguage("es", "Spanish", "Español"),
        TranslationLanguage("it", "Italian", "Italiano"),
        TranslationLanguage("pt", "Portuguese", "Português"),
        TranslationLanguage("tr", "Turkish", "Türkçe"),
        TranslationLanguage("fa", "Persian", "فارسی", rtl = true),
        TranslationLanguage("ru", "Russian", "Русский"),
        TranslationLanguage("zh", "Chinese", "中文"),
        TranslationLanguage("ja", "Japanese", "日本語"),
        TranslationLanguage("ko", "Korean", "한국어"),
        TranslationLanguage("hi", "Hindi", "हिन्दी"),
        TranslationLanguage("ur", "Urdu", "اردو", rtl = true)
    )

    private val byTag = ALL.associateBy { it.tag }

    fun byTag(tag: String): TranslationLanguage? = byTag[tag.lowercase()]

    fun nameOf(tag: String): String = byTag[tag.lowercase()]?.englishName ?: tag

    /** Languages offered for a given provider (only actually-supported ones). */
    fun forProvider(provider: TranslationProviderId): List<TranslationLanguage> = when (provider) {
        // ML Kit on-device translation supports all catalog languages.
        TranslationProviderId.MLKIT -> ALL
        TranslationProviderId.MYMEMORY -> ALL
        TranslationProviderId.MICROSOFT -> ALL
        // Official LibreTranslate instances: no Persian / Urdu.
        TranslationProviderId.LIBRETRANSLATE -> ALL.filterNot { it.tag == "fa" || it.tag == "ur" }
        // DeepL: no Turkish / Persian / Hindi / Urdu.
        TranslationProviderId.DEEPL -> ALL.filterNot { it.tag in setOf("tr", "fa", "hi", "ur") }
    }

    fun isRtl(tag: String): Boolean = byTag[tag.lowercase()]?.rtl ?: false
}
