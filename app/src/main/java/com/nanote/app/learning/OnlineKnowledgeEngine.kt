package com.nanote.app.learning

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * One authoritative fact about a medical term, merged from the online
 * sources (Wikidata description, Wikipedia summary, MeSH recognition and a
 * PubMed abstract snippet).
 */
data class KnowledgeFact(
    val term: String,
    val definition: String,
    val summary: String,
    val meshRecognized: Boolean,
    val citations: List<Citation>
)

/**
 * Online Knowledge Engine (v2.3.0) — the optional "Enhanced Online" layer of
 * the NaNote Learning Engine.
 *
 * Privacy by construction: ONLY the extracted medical term is sent to the
 * public APIs (PubMed E-utilities, MeSH, Wikidata, Wikipedia). The source
 * document, its sentences and the generated questions never leave the device.
 * No API keys are used or stored; every request is anonymous and rate-limited.
 *
 * Offline-first: every lookup is cached on disk for [CACHE_TTL_MS]; when no
 * connection is available the caller falls back to the fully offline engine
 * without any interruption.
 */
class OnlineKnowledgeEngine(private val cacheRoot: File) {

    constructor(context: Context) : this(File(context.cacheDir, "knowledge"))

    companion object {
        private const val TIMEOUT_MS = 6000
        private const val CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000
        private const val USER_AGENT = "Nanote/2.3 (offline-first learning engine)"

        /** English + Arabic stopwords ignored by the support-score. */
        private val STOPWORDS = setOf(
            "this", "that", "with", "from", "have", "has", "been", "were",
            "which", "their", "there", "these", "those", "than", "then",
            "when", "where", "will", "would", "could", "should", "into",
            "also", "such", "other", "more", "most", "over", "between",
            "under", "after", "before", "while", "being", "because",
            "من", "على", "في", "الى", "إلى", "عن", "بعد", "قبل", "بين",
            "خلال", "كما", "لكن", "الذي", "التي", "هذا", "هذه", "ذلك",
            "تلك", "يكون", "تكون", "قد", "لم", "لن", "ما", "لا", "او",
            "أو", "ثم", "عند", "عندما", "حتى", "اذا", "إذا", "كل", "بعض"
        )
    }

    private val cacheDir = cacheRoot.apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val memory = HashMap<String, KnowledgeFact>()

    // ------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------

    /** Quick reachability probe (short timeout, cached by the caller). */
    suspend fun isReachable(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = URL("https://eutils.ncbi.nlm.nih.gov/entrez/eutils/einfo.fcgi?retmode=json")
                .openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 3500
                conn.readTimeout = 3500
                conn.setRequestProperty("User-Agent", USER_AGENT)
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    /**
     * Looks a medical term up across the authoritative sources. Returns null
     * when the term is unknown everywhere or the network is unavailable.
     */
    suspend fun lookup(term: String): KnowledgeFact? = withContext(Dispatchers.IO) {
        val t = term.trim()
        if (t.length < 3 || t.length > 120) return@withContext null
        val key = t.lowercase()
        synchronized(memory) { memory[key] }?.let { return@withContext it }
        readCache(t)?.let {
            synchronized(memory) { memory[key] = it }
            return@withContext it
        }

        val now = System.currentTimeMillis()
        val citations = ArrayList<Citation>()

        // 1) Wikidata — authoritative entity + short description.
        var definition = ""
        runCatching {
            val url = "https://www.wikidata.org/w/api.php?action=wbsearchentities&search=" +
                URLEncoder.encode(t, "UTF-8") + "&language=en&format=json&limit=1"
            val obj = JSONObject(get(url))
            val first = obj.optJSONArray("search")?.optJSONObject(0)
            if (first != null) {
                val desc = first.optString("description", "")
                if (desc.isNotBlank()) {
                    definition = desc
                    val id = first.optString("id", "")
                    citations += Citation(
                        source = "Wikidata",
                        url = if (id.isNotBlank()) "https://www.wikidata.org/wiki/$id" else "https://www.wikidata.org",
                        retrievedAt = now,
                        snippet = desc
                    )
                }
            }
        }

        // 2) Wikipedia summary — encyclopedic definition (AR terms -> arwiki).
        var summary = ""
        runCatching {
            val lang = if (isArabic(t)) "ar" else "en"
            val title = URLEncoder.encode(t.replace(' ', '_'), "UTF-8")
            val obj = JSONObject(get("https://$lang.wikipedia.org/api/rest_v1/page/summary/$title"))
            val extract = obj.optString("extract", "")
            if (extract.isNotBlank() && obj.optString("type", "") != "disambiguation") {
                summary = extract
                if (definition.isBlank()) definition = extract
                citations += Citation(
                    source = "Wikipedia",
                    url = "https://$lang.wikipedia.org/wiki/$title",
                    retrievedAt = now,
                    snippet = extract.take(240)
                )
            }
        }

        // 3) MeSH — is this a recognized medical heading?
        var meshRecognized = false
        runCatching {
            val url = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi?db=mesh&retmode=json&tool=nanote&term=" +
                URLEncoder.encode("\"$t\"[MeSH Terms]", "UTF-8")
            val obj = JSONObject(get(url))
            val count = obj.optJSONObject("esearchresult")?.optInt("count", 0) ?: 0
            meshRecognized = count > 0
            if (meshRecognized) {
                citations += Citation(
                    source = "MeSH",
                    url = "https://meshb.nlm.nih.gov/search?searchInField=anyField&searchTerm=" +
                        URLEncoder.encode(t, "UTF-8"),
                    retrievedAt = now,
                    snippet = "Recognized MeSH heading"
                )
            }
        }

        // 4) PubMed — one abstract snippet as scientific evidence.
        runCatching {
            delay(360) // NCBI etiquette: at most ~3 requests/second without a key
            val sUrl = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi?db=pubmed&retmode=json&retmax=1&tool=nanote&term=" +
                URLEncoder.encode(t, "UTF-8")
            val sObj = JSONObject(get(sUrl))
            val idList = sObj.optJSONObject("esearchresult")?.optJSONArray("idlist")
            val pmid = if (idList != null && idList.length() > 0) idList.optString(0) else ""
            if (pmid.isNotBlank()) {
                delay(360)
                val abstract = get(
                    "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi?db=pubmed&id=$pmid&rettype=abstract&retmode=text"
                )
                if (abstract.isNotBlank()) {
                    summary = if (summary.isBlank()) abstract.take(400) else summary
                    citations += Citation(
                        source = "PubMed",
                        url = "https://pubmed.ncbi.nlm.nih.gov/$pmid/",
                        retrievedAt = now,
                        snippet = abstract.take(240)
                    )
                }
            }
        }

        if (definition.isBlank() && summary.isBlank() && !meshRecognized) return@withContext null
        val fact = KnowledgeFact(t, definition, summary, meshRecognized, citations)
        writeCache(t, fact)
        synchronized(memory) { memory[key] = fact }
        fact
    }

    /**
     * Verifies one extracted statement against the online sources. Never
     * throws: any failure degrades to [VerificationStatus.UNVERIFIED].
     */
    suspend fun verify(statement: String, concept: String): VerificationResult {
        val conceptClean = concept.trim()
        if (conceptClean.length < 2) {
            return VerificationResult(VerificationStatus.UNVERIFIED, note = "Empty concept")
        }
        val fact = lookup(conceptClean)
            ?: return VerificationResult(
                VerificationStatus.UNVERIFIED,
                note = "No authoritative source found for this concept (offline or unknown term)"
            )

        val statementTokens = significantTokens(statement)
        val sourceText = fact.definition + " " + fact.summary
        val sourceTokens = significantTokens(sourceText)
        val sim = overlap(statementTokens, sourceTokens)

        // Numeric conflict: both sides state numbers for the same fact but
        // none of them agree — reported honestly as a contradiction.
        val numsStatement = numbersIn(statement)
        val numsSource = numbersIn(sourceText)
        val numericConflict = numsStatement.isNotEmpty() && numsSource.isNotEmpty() &&
            numsStatement.none { it in numsSource } && sim >= 0.15

        val status = when {
            numericConflict -> VerificationStatus.CONTRADICTED
            sim >= 0.34 -> VerificationStatus.VERIFIED
            sim >= 0.12 -> VerificationStatus.PARTIALLY_VERIFIED
            fact.meshRecognized -> VerificationStatus.NEEDS_REVIEW
            else -> VerificationStatus.UNVERIFIED
        }
        val note = when (status) {
            VerificationStatus.CONTRADICTED ->
                "The sources state different numeric values for the same fact — check the original text."
            VerificationStatus.VERIFIED ->
                "Supported by " + (fact.citations.joinToString(" + ") { it.source }.ifBlank { "authoritative sources" })
            VerificationStatus.PARTIALLY_VERIFIED ->
                "Partially supported — some claims are not confirmed by the retrieved sources."
            VerificationStatus.NEEDS_REVIEW ->
                "The term is a recognized medical concept but the sources do not confirm this exact statement."
            VerificationStatus.UNVERIFIED -> "No supporting authoritative source found."
        }
        return VerificationResult(status, fact.citations, note)
    }

    // ------------------------------------------------------------------
    // Scoring helpers (pure functions)
    // ------------------------------------------------------------------

    private fun isArabic(s: String): Boolean = s.any { it in '\u0600'..'\u06FF' }

    private fun significantTokens(s: String): Set<String> =
        s.lowercase().split(Regex("[^\\p{L}\\p{Nd}']+"))
            .filter { it.length >= 4 && it !in STOPWORDS }
            .toSet()

    private fun overlap(a: Set<String>, b: Set<String>): Double =
        if (a.isEmpty() || b.isEmpty()) 0.0
        else a.intersect(b).size.toDouble() / minOf(a.size, b.size)

    private fun numbersIn(s: String): Set<String> =
        Regex("\\d+(?:\\.\\d+)?").findAll(s).map { it.value }.toSet()

    // ------------------------------------------------------------------
    // Disk cache (7 days, sha256 of the lowercased term)
    // ------------------------------------------------------------------

    @Serializable
    private data class CachedCitation(
        val source: String,
        val url: String,
        val retrievedAt: Long,
        val snippet: String
    )

    @Serializable
    private data class CachedFact(
        val term: String,
        val definition: String,
        val summary: String,
        val meshRecognized: Boolean,
        val citations: List<CachedCitation>,
        val savedAt: Long
    )

    private fun cacheKey(term: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(term.lowercase().toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun readCache(term: String): KnowledgeFact? = runCatching {
        val f = File(cacheDir, cacheKey(term) + ".json")
        if (!f.exists()) return null
        val c = json.decodeFromString(CachedFact.serializer(), f.readText())
        if (System.currentTimeMillis() - c.savedAt > CACHE_TTL_MS) {
            f.delete()
            return null
        }
        KnowledgeFact(
            c.term, c.definition, c.summary, c.meshRecognized,
            c.citations.map { Citation(it.source, it.url, it.retrievedAt, it.snippet) }
        )
    }.getOrNull()

    private fun writeCache(term: String, fact: KnowledgeFact) = runCatching {
        File(cacheDir, cacheKey(term) + ".json").writeText(
            json.encodeToString(
                CachedFact.serializer(),
                CachedFact(
                    fact.term, fact.definition, fact.summary, fact.meshRecognized,
                    fact.citations.map { CachedCitation(it.source, it.url, it.retrievedAt, it.snippet) },
                    System.currentTimeMillis()
                )
            )
        )
    }

    // ------------------------------------------------------------------
    // HTTP
    // ------------------------------------------------------------------

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("User-Agent", USER_AGENT)
            if (conn.responseCode !in 200..299) return ""
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
