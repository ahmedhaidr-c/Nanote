package com.nanote.app.translation

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.translationStore by preferencesDataStore(name = "nanote_translation")

/** User-configurable settings of the NaNote Translation Engine. */
@Serializable
data class TranslationSettings(
    /** Default provider id (see [TranslationProviderId]). */
    val provider: String = TranslationProviderId.MLKIT.name,
    /** Default target language tag. */
    val targetLanguage: String = "ar",
    /** Auto-detect the source language (otherwise use [sourceLanguage]). */
    val autoDetect: Boolean = true,
    /** Manual source language when auto-detect is off. */
    val sourceLanguage: String = "en",
    /** Keep a local history of translations (opt-in per privacy). */
    val saveHistory: Boolean = true,
    /** Medical & scientific mode: protect terminology, show original terms. */
    val medicalMode: Boolean = false,
    /** Show the original term beside its translation in medical mode. */
    val showOriginalTerms: Boolean = true,
    /** Ask before text leaves the device (online providers). */
    val confirmOnline: Boolean = true,
    /** LibreTranslate instance URL ("" = not configured). */
    val libreUrl: String = "",
    /** Optional MyMemory contact e-mail (raises the free daily quota). */
    val myMemoryEmail: String = "",
    /** Optional Azure region for Microsoft Translator. */
    val microsoftRegion: String = "",
    /** Recently used language tags (most recent first, capped). */
    val recentLanguages: List<String> = listOf("ar", "en")
)

/** One history entry. */
@Serializable
data class TranslationHistoryItem(
    val id: Long,
    val original: String,
    val translated: String,
    val source: String,
    val target: String,
    val provider: String,
    val timestamp: Long,
    val favorite: Boolean = false
)

/** One personal-dictionary entry. */
@Serializable
data class DictionaryEntry(
    val term: String,
    val translation: String,
    val note: String = "",
    val field: String = "",
    val abbreviation: Boolean = false
)

/**
 * Persistence of the translation engine: settings, history and the personal
 * dictionary live in a DataStore; provider API keys are stored separately in
 * EncryptedSharedPreferences (falling back to normal private prefs when the
 * device keystore is unavailable). Keys never leave the device and are never
 * committed to the repository.
 */
@Singleton
class TranslationStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val SETTINGS = stringPreferencesKey("translation_settings")
        val HISTORY = stringPreferencesKey("translation_history")
        val DICTIONARY = stringPreferencesKey("translation_dictionary")
    }

    private val json = Json { ignoreUnknownKeys = true }

    val settings: Flow<TranslationSettings> = context.translationStore.data.map { p ->
        p[Keys.SETTINGS]?.let { runCatching { json.decodeFromString<TranslationSettings>(it) }.getOrNull() }
            ?: TranslationSettings()
    }

    val history: Flow<List<TranslationHistoryItem>> = context.translationStore.data.map { p ->
        p[Keys.HISTORY]?.let { runCatching { json.decodeFromString<List<TranslationHistoryItem>>(it) }.getOrNull() }
            ?: emptyList()
    }

    val dictionary: Flow<List<DictionaryEntry>> = context.translationStore.data.map { p ->
        p[Keys.DICTIONARY]?.let { runCatching { json.decodeFromString<List<DictionaryEntry>>(it) }.getOrNull() }
            ?: emptyList()
    }

    suspend fun updateSettings(transform: (TranslationSettings) -> TranslationSettings) {
        context.translationStore.edit { p ->
            val cur = p[Keys.SETTINGS]?.let { runCatching { json.decodeFromString<TranslationSettings>(it) }.getOrNull() }
                ?: TranslationSettings()
            p[Keys.SETTINGS] = json.encodeToString(transform(cur))
        }
    }

    suspend fun addHistory(item: TranslationHistoryItem) {
        context.translationStore.edit { p ->
            val cur = p[Keys.HISTORY]?.let { runCatching { json.decodeFromString<List<TranslationHistoryItem>>(it) }.getOrNull() }
                ?: emptyList()
            // Cap the history at 200 entries (oldest dropped).
            p[Keys.HISTORY] = json.encodeToString((listOf(item) + cur).take(200))
        }
    }

    suspend fun toggleHistoryFavorite(id: Long) {
        context.translationStore.edit { p ->
            val cur = p[Keys.HISTORY]?.let { runCatching { json.decodeFromString<List<TranslationHistoryItem>>(it) }.getOrNull() }
                ?: emptyList()
            p[Keys.HISTORY] = json.encodeToString(cur.map { if (it.id == id) it.copy(favorite = !it.favorite) else it })
        }
    }

    suspend fun deleteHistoryItem(id: Long) {
        context.translationStore.edit { p ->
            val cur = p[Keys.HISTORY]?.let { runCatching { json.decodeFromString<List<TranslationHistoryItem>>(it) }.getOrNull() }
                ?: emptyList()
            p[Keys.HISTORY] = json.encodeToString(cur.filterNot { it.id == id })
        }
    }

    suspend fun clearHistory() {
        context.translationStore.edit { it.remove(Keys.HISTORY) }
    }

    suspend fun setDictionary(entries: List<DictionaryEntry>) {
        context.translationStore.edit { it[Keys.DICTIONARY] = json.encodeToString(entries) }
    }

    // ---- Secure API-key storage -------------------------------------------------

    private val securePrefs: SharedPreferences by lazy {
        runCatching {
            val master = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                context, "nanote_translation_keys", master,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            // Keystore unavailable on some ROMs — fall back to private app storage.
            context.getSharedPreferences("nanote_translation_keys_plain", Context.MODE_PRIVATE)
        }
    }

    fun apiKey(provider: TranslationProviderId): String = securePrefs.getString(provider.name, "") ?: ""

    fun setApiKey(provider: TranslationProviderId, key: String) {
        securePrefs.edit().putString(provider.name, key.trim()).apply()
    }

    /** Needed by online providers to decide offline vs. server errors. */
    suspend fun currentSettings(): TranslationSettings = settings.first()
}
