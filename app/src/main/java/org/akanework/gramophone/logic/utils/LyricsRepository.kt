package org.akanework.gramophone.logic.utils

import android.content.Context
import android.util.Base64
import android.util.LruCache
import androidx.media3.common.Metadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

enum class LyricsSource(val displayName: String) {
    ALL("Все агрегаторы"),
    LRCLIB("LRCLIB"),
    NETEASE("NetEase Music"),
    KUGOU("Kugou Music")
}

data class LyricsResult(
    val lyrics: SemanticLyrics?,
    val sourceName: String,
    val isSynced: Boolean,
    val isInstrumental: Boolean = false,
    val isTranslatedToRussian: Boolean = false
)

object LyricsRepository {
    private const val DISK_CACHE_DIR = "lyrics_cache_v3"
    private const val MAX_DISK_CACHE_FILES = 200
    private const val HEDGE_DELAY_MS = 300L
    private const val TRANSLATION_CHUNK_SIZE = 30
    private const val MAX_PARALLEL_TRANSLATION_CHUNKS = 4
    private const val TRANSLATION_WALL_TIMEOUT_MS = 6000L

    private val lyricsCache = LruCache<String, LyricsResult>(200)
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightFetches = ConcurrentHashMap<String, Deferred<LyricsResult?>>()

    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 32
        maxRequestsPerHost = 12
    }

    private val sharedConnectionPool = ConnectionPool(8, 5, TimeUnit.MINUTES)

    private val ipv4FirstDns = object : Dns {
        override fun lookup(hostname: String) =
            Dns.SYSTEM.lookup(hostname).sortedBy { if (it is Inet4Address) 0 else 1 }
    }

    private val searchClient = OkHttpClient.Builder()
        .dispatcher(sharedDispatcher)
        .connectionPool(sharedConnectionPool)
        .dns(ipv4FirstDns)
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val translateClient = OkHttpClient.Builder()
        .dispatcher(sharedDispatcher)
        .connectionPool(sharedConnectionPool)
        .dns(ipv4FirstDns)
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(3500, TimeUnit.MILLISECONDS)
        .callTimeout(4500, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val bracketNoiseRegex = Regex("(?i)\\s*[-\\(\\[]?\\s*\\d{4}\\s*(digital|stereo|mono)?\\s*remaster(ed)?\\s*[\\]\\)]?")
    private val remasterNoiseRegex = Regex("(?i)\\s*[-\\(\\[]?\\s*remaster(ed)?\\s*[\\]\\)]?")
    private val editionNoiseRegex = Regex("(?i)\\s*[-\\(\\[]?\\s*(deluxe|edition|version|bonus track|official|audio|video|lyric video|hd|4k)\\s*[\\]\\)]?")
    private val featNoiseRegex = Regex("(?i)\\s*[-\\(\\[]?\\s*(feat|ft)\\..*[\\]\\)]?")
    private val artistFeatRegex = Regex("(?i)\\s*(feat|ft)\\..*")
    private val bracketsRegex = Regex("[\\(\\)\\[\\]]")
    private val multiSpaceRegex = Regex("\\s+")
    private val splitTokensRegex = Regex("[^\\s\\p{Punct}]+")

    private val invalidErrorPhrases = listOf(
        "mymemory warning",
        "invalid source language",
        "query length limit",
        "please select two distinct",
        "too many requests",
        "langpair=",
        "quota exceeded",
        "service unavailable",
        "bad request",
        "error 4",
        "error 5",
        "you used all available"
    )

    private fun sanitizeTitle(rawTitle: String): String {
        return rawTitle
            .replace(bracketNoiseRegex, "")
            .replace(remasterNoiseRegex, "")
            .replace(editionNoiseRegex, "")
            .replace(featNoiseRegex, "")
            .replace(bracketsRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    private fun sanitizeArtist(rawArtist: String): String {
        return rawArtist
            .replace(artistFeatRegex, "")
            .replace(bracketsRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    private fun buildCacheKeys(
        cleanArtist: String,
        cleanTitle: String,
        durationMs: Long,
        preferredSource: LyricsSource
    ): Pair<String, String> {
        val baseKey = "${cleanArtist.lowercase()}|${cleanTitle.lowercase()}|${preferredSource.name}"
        val bucketKey = if (durationMs > 0L) "$baseKey|${durationMs / 2000L}" else baseKey
        return bucketKey to baseKey
    }

    private fun isCyrillicChar(ch: Char): Boolean =
        ch in 'а'..'я' || ch in 'А'..'Я' || ch == 'ё' || ch == 'Ё'

    private fun isPredominantlyCyrillic(text: String): Boolean {
        val letterCount = text.count { it.isLetter() }
        if (letterCount == 0) return false
        val cyrillicCount = text.count(::isCyrillicChar)
        return (cyrillicCount.toFloat() / letterCount.toFloat()) >= 0.45f
    }

    private fun needsTranslationForLine(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isBlank() || trimmed == "null") return false
        val letterCount = trimmed.count { it.isLetter() }
        if (letterCount < 2) return false
        return !isPredominantlyCyrillic(trimmed)
    }

    fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        return input
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
    }

    fun isValidRussianTranslation(original: String, candidate: String?): Boolean {
        if (candidate.isNullOrBlank()) return false
        val decoded = decodeHtmlEntities(candidate).trim()
        if (decoded.isBlank() || decoded.equals("null", ignoreCase = true)) return false

        val lower = decoded.lowercase()
        if (lower.contains("<html") || lower.contains("<!doctype") || lower.contains("<div") || lower.contains("<body")) {
            return false
        }
        if (lower.contains("http://") || lower.contains("https://")) {
            return false
        }
        for (phrase in invalidErrorPhrases) {
            if (lower.contains(phrase)) return false
        }

        val origTrimmed = original.trim()
        if (decoded.length > origTrimmed.length * 4 + 48) return false

        val nonCyrillicLetters = origTrimmed.count { it.isLetter() && !isCyrillicChar(it) }
        if (nonCyrillicLetters >= 2 && decoded.equals(origTrimmed, ignoreCase = true)) {
            return false
        }
        if (nonCyrillicLetters >= 4 && decoded.none(::isCyrillicChar)) {
            return false
        }
        return true
    }

    private fun detectScriptBucket(text: String): String {
        var hasKana = false
        var hasHangul = false
        var hasCjk = false
        var hasArabic = false
        var hasHebrew = false
        var hasGreek = false
        var hasThai = false
        var hasDevanagari = false

        for (ch in text) {
            val code = ch.code
            when {
                code in 0x3040..0x30FF || code in 0x31F0..0x31FF -> hasKana = true
                code in 0xAC00..0xD7AF || code in 0x1100..0x11FF -> hasHangul = true
                code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF -> hasCjk = true
                code in 0x0600..0x06FF -> hasArabic = true
                code in 0x0590..0x05FF -> hasHebrew = true
                code in 0x0370..0x03FF -> hasGreek = true
                code in 0x0E00..0x0E7F -> hasThai = true
                code in 0x0900..0x097F -> hasDevanagari = true
            }
        }
        return when {
            hasKana -> "ja"
            hasHangul -> "ko"
            hasCjk -> "zh"
            hasArabic -> "ar"
            hasHebrew -> "he"
            hasGreek -> "el"
            hasThai -> "th"
            hasDevanagari -> "hi"
            else -> "latin"
        }
    }

    fun needsRussianTranslation(result: LyricsResult?): Boolean {
        val synced = result?.lyrics as? SemanticLyrics.SyncedLyrics ?: return false
        return synced.text.any { line ->
            needsTranslationForLine(line.text) && !isValidRussianTranslation(line.text, line.translation)
        }
    }

    private fun sanitizeExistingTranslations(result: LyricsResult): LyricsResult {
        val synced = result.lyrics as? SemanticLyrics.SyncedLyrics ?: return result
        var changed = false
        val cleaned = synced.text.map { line ->
            val currentTrans = line.translation
            if (!currentTrans.isNullOrBlank()) {
                val decoded = decodeHtmlEntities(currentTrans).trim()
                if (!isValidRussianTranslation(line.text, decoded)) {
                    changed = true
                    line.copy(translation = null)
                } else if (decoded != currentTrans) {
                    changed = true
                    line.copy(translation = decoded)
                } else {
                    line
                }
            } else {
                line
            }
        }
        return if (changed) {
            result.copy(lyrics = SemanticLyrics.SyncedLyrics(cleaned))
        } else {
            result
        }
    }

    suspend fun fetchLyrics(
        context: Context,
        file: File?,
        mimeType: String?,
        sampleRate: Int,
        metadata: Metadata?,
        artist: String?,
        title: String?,
        durationMs: Long,
        preferredSource: LyricsSource = LyricsSource.ALL,
        options: LrcUtils.LrcParserOptions,
        includeTranslation: Boolean = true,
        forceRefresh: Boolean = false
    ): LyricsResult? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val rawTitle = title?.trim().orEmpty()
        val rawArtist = artist?.trim().orEmpty()
        val cleanTitle = sanitizeTitle(rawTitle).ifEmpty { rawTitle }
        val cleanArtist = sanitizeArtist(rawArtist).ifEmpty { rawArtist }

        if (cleanTitle.isEmpty() && cleanArtist.isEmpty()) {
            return@withContext null
        }

        val (bucketKey, baseKey) = buildCacheKeys(cleanArtist, cleanTitle, durationMs, preferredSource)

        if (!forceRefresh) {
            val memHit = lyricsCache.get(bucketKey) ?: if (durationMs <= 0L) lyricsCache.get(baseKey) else null
            if (memHit != null) {
                val cleanHit = sanitizeExistingTranslations(memHit)
                if (includeTranslation && needsRussianTranslation(cleanHit)) {
                    return@withContext translateLyricsToRussian(
                        appContext,
                        cleanHit,
                        artist = cleanArtist,
                        title = cleanTitle,
                        durationMs = durationMs,
                        preferredSource = preferredSource
                    )
                }
                return@withContext cleanHit
            }

            val diskHit = readFromDiskCache(appContext, bucketKey)
                ?: if (durationMs <= 0L) readFromDiskCache(appContext, baseKey) else null
            if (diskHit != null) {
                val cleanHit = sanitizeExistingTranslations(diskHit)
                lyricsCache.put(bucketKey, cleanHit)
                if (includeTranslation && needsRussianTranslation(cleanHit)) {
                    return@withContext translateLyricsToRussian(
                        appContext,
                        cleanHit,
                        artist = cleanArtist,
                        title = cleanTitle,
                        durationMs = durationMs,
                        preferredSource = preferredSource
                    )
                }
                return@withContext cleanHit
            }
        }

        val flightKey = "$bucketKey|tr=$includeTranslation|fr=$forceRefresh"
        val deferred = if (forceRefresh) {
            repositoryScope.async {
                performFetch(appContext, rawArtist, rawTitle, cleanArtist, cleanTitle, durationMs, preferredSource, options, includeTranslation, bucketKey, baseKey)
            }
        } else {
            inFlightFetches.computeIfAbsent(flightKey) {
                repositoryScope.async {
                    try {
                        performFetch(appContext, rawArtist, rawTitle, cleanArtist, cleanTitle, durationMs, preferredSource, options, includeTranslation, bucketKey, baseKey)
                    } finally {
                        inFlightFetches.remove(flightKey)
                    }
                }
            }
        }

        return@withContext try {
            deferred.await()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun prefetchLyrics(
        context: Context,
        artist: String?,
        title: String?,
        durationMs: Long,
        options: LrcUtils.LrcParserOptions
    ) {
        try {
            fetchLyrics(
                context = context,
                file = null,
                mimeType = null,
                sampleRate = 0,
                metadata = null,
                artist = artist,
                title = title,
                durationMs = durationMs,
                preferredSource = LyricsSource.ALL,
                options = options,
                includeTranslation = true,
                forceRefresh = false
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Silent prefetch
        }
    }

    private suspend fun performFetch(
        appContext: Context,
        rawArtist: String,
        rawTitle: String,
        cleanArtist: String,
        cleanTitle: String,
        durationMs: Long,
        preferredSource: LyricsSource,
        options: LrcUtils.LrcParserOptions,
        includeTranslation: Boolean,
        bucketKey: String,
        baseKey: String
    ): LyricsResult? {
        var result: LyricsResult? = when (preferredSource) {
            LyricsSource.LRCLIB -> fetchLrclibCombined(rawArtist, rawTitle, cleanArtist, cleanTitle, durationMs, options)
            LyricsSource.NETEASE -> fetchFromNetease(cleanArtist, cleanTitle, durationMs, options)
            LyricsSource.KUGOU -> fetchFromKugou(cleanArtist, cleanTitle, durationMs, options)
            LyricsSource.ALL -> raceAllSources(rawArtist, rawTitle, cleanArtist, cleanTitle, durationMs, options)
        }

        if (result == null) return null

        // Convert UnsyncedLyrics to SyncedLyrics container (isSynced stays false!) so Russian translations attach cleanly
        result = normalizeUnsyncedContainer(result, options)
        result = sanitizeExistingTranslations(result)

        if (includeTranslation && needsRussianTranslation(result)) {
            result = translateLyricsInternal(appContext, result, bucketKey, baseKey)
        } else {
            val finalized = if (!needsRussianTranslation(result) && result.lyrics is SemanticLyrics.SyncedLyrics) {
                result.copy(isTranslatedToRussian = true)
            } else {
                result
            }
            result = finalized
            cacheResult(appContext, bucketKey, baseKey, result)
        }

        return result
    }

    private fun normalizeUnsyncedContainer(result: LyricsResult, options: LrcUtils.LrcParserOptions): LyricsResult {
        val unsynced = result.lyrics as? SemanticLyrics.UnsyncedLyrics ?: return result
        val rawLines = unsynced.unsyncedText.filter { it.first.trim().isNotBlank() && it.first.trim() != "null" }
        if (rawLines.isEmpty()) return result
        val convertedLines = rawLines.mapIndexed { idx, (text, speaker) ->
            val syntheticStamp = (idx.toULong() * 1000u)
            SemanticLyrics.LyricLine(
                text = text.trim(),
                start = syntheticStamp,
                end = syntheticStamp,
                endIsImplicit = true,
                words = null,
                speaker = speaker,
                isTranslated = false,
                translation = null
            )
        }
        return result.copy(
            lyrics = SemanticLyrics.SyncedLyrics(convertedLines),
            isSynced = false
        )
    }

    private suspend fun raceAllSources(
        rawArtist: String,
        rawTitle: String,
        cleanArtist: String,
        cleanTitle: String,
        durationMs: Long,
        options: LrcUtils.LrcParserOptions
    ): LyricsResult? = coroutineScope {
        val wave1Winner = CompletableDeferred<LyricsResult?>()
        val channel = Channel<LyricsResult?>(capacity = 8)

        val wave1Job = launch {
            val best = fetchLrclibCombined(rawArtist, rawTitle, cleanArtist, cleanTitle, durationMs, options)
            if (!wave1Winner.isCompleted) wave1Winner.complete(best)
            channel.trySend(best)
        }

        val wave2Started = CompletableDeferred<Unit>()
        val wave2Job = launch {
            // Hedge: wait up to HEDGE_DELAY_MS for Wave 1; start immediately if Wave 1 returned no synced lyrics
            val w1 = withTimeoutOrNull(HEDGE_DELAY_MS) { wave1Winner.await() }
            if (w1 != null && (w1.isSynced || w1.isInstrumental)) {
                wave2Started.complete(Unit)
                return@launch
            }
            wave2Started.complete(Unit)

            val neteaseJob = launch {
                val res = fetchFromNetease(cleanArtist, cleanTitle, durationMs, options)
                channel.trySend(res)
            }
            val kugouJob = launch {
                val res = fetchFromKugou(cleanArtist, cleanTitle, durationMs, options)
                channel.trySend(res)
            }
            neteaseJob.join()
            kugouJob.join()
        }

        // Wait for wave1 or wave2 winner
        var bestPlain: LyricsResult? = null
        var winner: LyricsResult? = null

        val collector = launch {
            var remaining = 3 // wave1 + netease + kugou
            val w1Early = withTimeoutOrNull(HEDGE_DELAY_MS) { wave1Winner.await() }
            if (w1Early != null && (w1Early.isSynced || w1Early.isInstrumental)) {
                winner = w1Early
                return@launch
            }
            while (remaining > 0) {
                val res = channel.receive()
                remaining--
                if (res != null) {
                    if (res.isSynced || res.isInstrumental) {
                        winner = res
                        return@launch
                    } else if (bestPlain == null) {
                        bestPlain = res
                    }
                }
            }
        }

        // Ensure wave2 exits early if wave1 wins with synced lyrics
        launch {
            collector.join()
            wave1Job.cancel()
            wave2Job.cancel()
        }

        collector.join()
        wave2Started.complete(Unit)
        channel.close()
        return@coroutineScope winner ?: bestPlain
    }

    private suspend fun fetchLrclibCombined(
        rawArtist: String,
        rawTitle: String,
        cleanArtist: String,
        cleanTitle: String,
        durationMs: Long,
        options: LrcUtils.LrcParserOptions
    ): LyricsResult? = coroutineScope {
        val getDeferred = async {
            if (cleanTitle.isNotEmpty()) fetchLrclibGet(cleanArtist, cleanTitle, durationMs, options) else null
        }
        val searchDeferred = async {
            if (cleanTitle.isNotEmpty()) fetchLrclibSearch(cleanArtist, cleanTitle, durationMs, options) else null
        }

        val getRes = getDeferred.await()
        if (getRes != null && (getRes.isSynced || getRes.isInstrumental)) {
            searchDeferred.cancel()
            return@coroutineScope getRes
        }

        val searchRes = searchDeferred.await()
        if (searchRes != null && (searchRes.isSynced || searchRes.isInstrumental)) {
            return@coroutineScope searchRes
        }

        val bestClean = getRes ?: searchRes
        if (bestClean == null && rawTitle != cleanTitle && rawTitle.isNotEmpty()) {
            val rawGet = fetchLrclibGet(rawArtist.ifEmpty { cleanArtist }, rawTitle, durationMs, options)
            if (rawGet != null) return@coroutineScope rawGet
            return@coroutineScope fetchLrclibSearch(rawArtist.ifEmpty { cleanArtist }, rawTitle, durationMs, options)
        }
        return@coroutineScope bestClean
    }

    private fun scoreTrackMatch(
        queryArtist: String,
        queryTitle: String,
        queryDurationMs: Long,
        candArtist: String,
        candTitle: String,
        candDurationMs: Long,
        isSynced: Boolean
    ): Int {
        var score = 0
        if (isSynced) score += 100

        if (queryDurationMs > 0L && candDurationMs > 0L) {
            val diffMs = abs(queryDurationMs - candDurationMs)
            when {
                diffMs <= 3000L -> score += 45
                diffMs <= 8000L -> score += 25
                diffMs <= 15000L -> score += 5
                else -> score -= 120
            }
        }

        val qTitleNorm = queryTitle.lowercase()
        val cTitleNorm = candTitle.lowercase()
        if (qTitleNorm.isNotEmpty() && cTitleNorm.isNotEmpty()) {
            if (cTitleNorm == qTitleNorm) score += 35
            else if (cTitleNorm.contains(qTitleNorm) || qTitleNorm.contains(cTitleNorm)) score += 20
            else {
                val qTokens = splitTokensRegex.findAll(qTitleNorm).map { it.value }.toSet()
                val cTokens = splitTokensRegex.findAll(cTitleNorm).map { it.value }.toSet()
                if (qTokens.isNotEmpty() && cTokens.isNotEmpty()) {
                    val overlap = qTokens.intersect(cTokens).size
                    if (overlap > 0) score += (overlap * 15 / qTokens.size)
                }
            }
        }

        val qArtistNorm = queryArtist.lowercase()
        val cArtistNorm = candArtist.lowercase()
        if (qArtistNorm.isNotEmpty() && cArtistNorm.isNotEmpty()) {
            if (cArtistNorm == qArtistNorm) score += 30
            else if (cArtistNorm.contains(qArtistNorm) || qArtistNorm.contains(cArtistNorm)) score += 18
        }

        return score
    }

    private fun fetchLrclibGet(
        artist: String,
        title: String,
        durationMs: Long,
        options: LrcUtils.LrcParserOptions
    ): LyricsResult? {
        return try {
            val durationSec = if (durationMs > 0L) durationMs / 1000L else 0L
            val encodedArtist = URLEncoder.encode(artist, "UTF-8")
            val encodedTitle = URLEncoder.encode(title, "UTF-8")
            var url = "https://lrclib.net/api/get?artist_name=$encodedArtist&track_name=$encodedTitle"
            if (durationSec > 0L) {
                url += "&duration=$durationSec"
            }

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "SalvationMusicApp/1.0")
                .build()

            searchClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val jsonStr = response.body?.string() ?: return null
                val json = JSONObject(jsonStr)
                val candDurMs = (json.optDouble("duration", 0.0) * 1000.0).toLong()
                if (durationMs > 0L && candDurMs > 0L && abs(durationMs - candDurMs) > 15_000L) {
                    return null
                }
                parseLrclibItem(json, options)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchLrclibSearch(
        artist: String,
        title: String,
        durationMs: Long,
        options: LrcUtils.LrcParserOptions
    ): LyricsResult? {
        return try {
            val query = "$artist $title".trim()
            val searchUrl = "https://lrclib.net/api/search?q=${URLEncoder.encode(query, "UTF-8")}"
            val searchReq = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "SalvationMusicApp/1.0")
                .build()

            searchClient.newCall(searchReq).execute().use { searchResp ->
                if (!searchResp.isSuccessful) return null
                val arrStr = searchResp.body?.string() ?: return null
                val jsonArray = JSONArray(arrStr)
                if (jsonArray.length() == 0) return null

                var bestItem: JSONObject? = null
                var bestScore = Int.MIN_VALUE

                for (i in 0 until jsonArray.length()) {
                    val item = jsonArray.optJSONObject(i) ?: continue
                    val syncedLrc = item.optString("syncedLyrics", "").trim()
                    val plainLrc = item.optString("plainLyrics", "").trim()
                    val hasSynced = syncedLrc.isNotEmpty() && syncedLrc != "null"
                    val hasPlain = plainLrc.isNotEmpty() && plainLrc != "null"
                    if (!hasSynced && !hasPlain && !item.optBoolean("instrumental", false)) continue

                    val candArtist = item.optString("artistName", "")
                    val candTitle = item.optString("trackName", "")
                    val candDurMs = (item.optDouble("duration", 0.0) * 1000.0).toLong()
                    val score = scoreTrackMatch(artist, title, durationMs, candArtist, candTitle, candDurMs, hasSynced)
                    if (score > bestScore) {
                        bestScore = score
                        bestItem = item
                    }
                }

                if (bestItem != null) parseLrclibItem(bestItem, options) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseLrclibItem(json: JSONObject, options: LrcUtils.LrcParserOptions): LyricsResult? {
        if (json.optBoolean("instrumental", false)) {
            return LyricsResult(
                lyrics = null,
                sourceName = "LRCLIB (Инструментал)",
                isSynced = false,
                isInstrumental = true
            )
        }
        val syncedLrc = json.optString("syncedLyrics", "").trim()
        val plainLrc = json.optString("plainLyrics", "").trim()
        val rawLyrics = if (syncedLrc.isNotEmpty() && syncedLrc != "null") syncedLrc else plainLrc
        if (rawLyrics.isNotEmpty() && rawLyrics != "null") {
            val parsed = parseLrc(rawLyrics, options.trim, options.multiLine)
            if (parsed != null) {
                return LyricsResult(
                    lyrics = parsed,
                    sourceName = "LRCLIB",
                    isSynced = parsed is SemanticLyrics.SyncedLyrics
                )
            }
        }
        return null
    }

    private suspend fun fetchFromNetease(
        artist: String,
        title: String,
        durationMs: Long,
        options: LrcUtils.LrcParserOptions
    ): LyricsResult? = coroutineScope {
        try {
            val query = "$artist $title".trim()
            val searchUrl = "https://music.163.com/api/search/get/web?s=${URLEncoder.encode(query, "UTF-8")}&type=1&limit=6"

            val searchRequest = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .header("Referer", "https://music.163.com/")
                .build()

            val rankedIds = searchClient.newCall(searchRequest).execute().use { searchResp ->
                if (!searchResp.isSuccessful) return@coroutineScope null
                val searchJsonStr = searchResp.body?.string() ?: return@coroutineScope null
                val searchJson = JSONObject(searchJsonStr)
                val songsArray = searchJson.optJSONObject("result")?.optJSONArray("songs") ?: return@coroutineScope null

                val scored = mutableListOf<Pair<Long, Int>>()
                for (i in 0 until songsArray.length()) {
                    val songObj = songsArray.optJSONObject(i) ?: continue
                    val id = songObj.optLong("id", 0L)
                    if (id == 0L) continue
                    val candTitle = songObj.optString("name", "")
                    val artistsArr = songObj.optJSONArray("artists")
                    val candArtist = buildString {
                        if (artistsArr != null) {
                            for (a in 0 until artistsArr.length()) {
                                if (a > 0) append(' ')
                                append(artistsArr.optJSONObject(a)?.optString("name", "").orEmpty())
                            }
                        }
                    }
                    val candDurMs = songObj.optLong("duration", 0L)
                    val score = scoreTrackMatch(artist, title, durationMs, candArtist, candTitle, candDurMs, isSynced = false)
                    scored.add(id to score)
                }
                scored.sortedByDescending { it.second }.take(2).map { it.first }
            }

            if (rankedIds.isEmpty()) return@coroutineScope null

            val results = rankedIds.map { songId ->
                async { fetchNeteaseLyricById(songId, options) }
            }.awaitAll().filterNotNull()

            results.firstOrNull { it.isSynced } ?: results.firstOrNull()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchNeteaseLyricById(songId: Long, options: LrcUtils.LrcParserOptions): LyricsResult? {
        return try {
            val lyricUrl = "https://music.163.com/api/song/lyric?id=$songId&lv=1&kv=1&tv=-1"
            val lyricRequest = Request.Builder()
                .url(lyricUrl)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .header("Referer", "https://music.163.com/")
                .build()

            searchClient.newCall(lyricRequest).execute().use { lyricResp ->
                if (!lyricResp.isSuccessful) return null
                val lyricJsonStr = lyricResp.body?.string() ?: return null
                val lyricJson = JSONObject(lyricJsonStr)

                val lyricText = lyricJson.optJSONObject("lrc")?.optString("lyric", "")?.trim().orEmpty()
                val tlyricText = lyricJson.optJSONObject("tlyric")?.optString("lyric", "")?.trim().orEmpty()

                if (lyricText.isEmpty() || lyricText == "null") return null
                val parsed = parseLrc(lyricText, options.trim, options.multiLine) ?: return null

                // Only attach NetEase tlyric if it is actually Russian/Cyrillic (never attach Chinese translations!)
                if (parsed is SemanticLyrics.SyncedLyrics && tlyricText.isNotEmpty() && tlyricText != "null") {
                    val parsedTranslation = parseLrc(tlyricText, options.trim, options.multiLine)
                    if (parsedTranslation is SemanticLyrics.SyncedLyrics) {
                        val transMap = parsedTranslation.text.associateBy { it.start }
                        val mappedLines = parsed.text.map { origLine ->
                            val match = transMap[origLine.start]
                                ?: parsedTranslation.text.find { abs(it.start.toLong() - origLine.start.toLong()) < 1200L }
                            if (match != null && match.text.isNotBlank() && isPredominantlyCyrillic(match.text)) {
                                origLine.copy(translation = match.text.trim())
                            } else {
                                origLine
                            }
                        }
                        return LyricsResult(
                            lyrics = SemanticLyrics.SyncedLyrics(mappedLines),
                            sourceName = "NetEase Music",
                            isSynced = true
                        )
                    }
                }

                LyricsResult(
                    lyrics = parsed,
                    sourceName = "NetEase Music",
                    isSynced = parsed is SemanticLyrics.SyncedLyrics
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchFromKugou(
        artist: String,
        title: String,
        durationMs: Long,
        options: LrcUtils.LrcParserOptions
    ): LyricsResult? = coroutineScope {
        try {
            val query = "$artist $title".trim()
            val searchUrl = "http://mobilecdn.kugou.com/api/v3/search/song?keyword=${URLEncoder.encode(query, "UTF-8")}&page=1&pagesize=5"

            val searchRequest = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "Android")
                .build()

            val topHashes = searchClient.newCall(searchRequest).execute().use { searchResp ->
                if (!searchResp.isSuccessful) return@coroutineScope null
                val searchJsonStr = searchResp.body?.string() ?: return@coroutineScope null
                val infoArray = JSONObject(searchJsonStr).optJSONObject("data")?.optJSONArray("info") ?: return@coroutineScope null

                val scored = mutableListOf<Pair<String, Int>>()
                for (i in 0 until infoArray.length()) {
                    val obj = infoArray.optJSONObject(i) ?: continue
                    val hash = obj.optString("hash", "")
                    if (hash.isEmpty()) continue
                    val candTitle = obj.optString("songname", "")
                    val candArtist = obj.optString("singername", "")
                    val candDurMs = obj.optLong("duration", 0L) * 1000L
                    val score = scoreTrackMatch(artist, title, durationMs, candArtist, candTitle, candDurMs, isSynced = false)
                    scored.add(hash to score)
                }
                scored.sortedByDescending { it.second }.take(2).map { it.first }
            }

            if (topHashes.isEmpty()) return@coroutineScope null

            val results = topHashes.map { hash ->
                async { fetchKugouByHash(query, durationMs, hash, options) }
            }.awaitAll().filterNotNull()

            results.firstOrNull { it.isSynced } ?: results.firstOrNull()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchKugouByHash(
        query: String,
        durationMs: Long,
        songHash: String,
        options: LrcUtils.LrcParserOptions
    ): LyricsResult? {
        return try {
            val lrcUrl = "http://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=${URLEncoder.encode(query, "UTF-8")}&duration=$durationMs&hash=$songHash"
            val lrcRequest = Request.Builder()
                .url(lrcUrl)
                .header("User-Agent", "Android")
                .build()

            val candidates = searchClient.newCall(lrcRequest).execute().use { lrcResp ->
                if (!lrcResp.isSuccessful) return null
                val lrcJsonStr = lrcResp.body?.string() ?: return null
                val arr = JSONObject(lrcJsonStr).optJSONArray("candidates") ?: return null
                val list = mutableListOf<Pair<String, String>>()
                for (j in 0 until arr.length().coerceAtMost(3)) {
                    val candidate = arr.optJSONObject(j) ?: continue
                    val id = candidate.optString("id", "")
                    val accesskey = candidate.optString("accesskey", "")
                    if (id.isNotEmpty() && accesskey.isNotEmpty()) {
                        list.add(id to accesskey)
                    }
                }
                list
            }

            for ((id, accesskey) in candidates) {
                val downloadUrl = "http://krcs.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$accesskey&fmt=lrc&charset=utf8"
                val downloadReq = Request.Builder().url(downloadUrl).build()
                val parsedResult = searchClient.newCall(downloadReq).execute().use { downloadResp ->
                    if (!downloadResp.isSuccessful) return@use null
                    val contentJsonStr = downloadResp.body?.string() ?: return@use null
                    val base64Content = JSONObject(contentJsonStr).optString("content", "")
                    if (base64Content.isEmpty()) return@use null
                    val decodedBytes = Base64.decode(base64Content, Base64.DEFAULT)
                    val lrcText = String(decodedBytes, Charsets.UTF_8).trim()
                    if (lrcText.isEmpty() || lrcText == "null") return@use null
                    val parsed = parseLrc(lrcText, options.trim, options.multiLine) ?: return@use null
                    LyricsResult(
                        lyrics = parsed,
                        sourceName = "Kugou Music",
                        isSynced = parsed is SemanticLyrics.SyncedLyrics
                    )
                }
                if (parsedResult != null) return parsedResult
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    // ─── Bulletproof Parallel Russian Translation Pipeline ───

    suspend fun translateLyricsToRussian(
        context: Context,
        result: LyricsResult,
        artist: String? = null,
        title: String? = null,
        durationMs: Long = 0L,
        preferredSource: LyricsSource = LyricsSource.ALL
    ): LyricsResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val rawTitle = title?.trim().orEmpty()
        val rawArtist = artist?.trim().orEmpty()
        val cleanTitle = sanitizeTitle(rawTitle).ifEmpty { rawTitle }
        val cleanArtist = sanitizeArtist(rawArtist).ifEmpty { rawArtist }
        val (bucketKey, baseKey) = if (cleanTitle.isNotEmpty() || cleanArtist.isNotEmpty()) {
            buildCacheKeys(cleanArtist, cleanTitle, durationMs, preferredSource)
        } else {
            "" to ""
        }
        translateLyricsInternal(appContext, result, bucketKey, baseKey)
    }

    private suspend fun translateLyricsInternal(
        appContext: Context,
        input: LyricsResult,
        bucketKey: String,
        baseKey: String
    ): LyricsResult = coroutineScope {
        val sanitized = sanitizeExistingTranslations(input)
        val synced = sanitized.lyrics as? SemanticLyrics.SyncedLyrics ?: return@coroutineScope sanitized

        // Deduplicate unique lines that still need a valid Russian translation
        val uniqueLines = LinkedHashSet<String>()
        for (line in synced.text) {
            val trimmed = line.text.trim()
            if (needsTranslationForLine(trimmed) && !isValidRussianTranslation(trimmed, line.translation)) {
                uniqueLines.add(trimmed)
            }
        }

        if (uniqueLines.isEmpty()) {
            val done = sanitized.copy(isTranslatedToRussian = true)
            if (bucketKey.isNotEmpty()) cacheResult(appContext, bucketKey, baseKey, done)
            return@coroutineScope done
        }

        val translations = ConcurrentHashMap<String, String>()
        val semaphore = Semaphore(MAX_PARALLEL_TRANSLATION_CHUNKS)

        // Group by script bucket so mixed-language tracks (e.g. K-Pop/J-Pop + English hooks)
        // are sent in homogeneous 1-to-1 batches with accurate language detection.
        val chunks = uniqueLines
            .groupBy(::detectScriptBucket)
            .values
            .flatMap { bucket -> bucket.chunked(TRANSLATION_CHUNK_SIZE) }

        withTimeoutOrNull(TRANSLATION_WALL_TIMEOUT_MS) {
            chunks.map { chunk ->
                async {
                    semaphore.withPermit {
                        translateChunkFast(chunk, translations)
                    }
                }
            }.awaitAll()
        }

        // Produce a brand-new List<LyricLine> copy so Compose ALWAYS recomposes cleanly
        val updatedLines = synced.text.map { line ->
            val key = line.text.trim()
            val validNew = translations[key]
            when {
                validNew != null -> line.copy(translation = validNew)
                !line.translation.isNullOrBlank() && isValidRussianTranslation(key, line.translation) -> {
                    line.copy(translation = decodeHtmlEntities(line.translation!!).trim())
                }
                else -> line.copy(translation = null)
            }
        }

        val finalResult = sanitized.copy(
            lyrics = SemanticLyrics.SyncedLyrics(updatedLines),
            isTranslatedToRussian = translations.isNotEmpty()
        )

        if (bucketKey.isNotEmpty()) {
            cacheResult(appContext, bucketKey, baseKey, finalResult)
        }

        return@coroutineScope finalResult
    }

    private fun translateChunkFast(chunk: List<String>, out: ConcurrentHashMap<String, String>) {
        if (chunk.isEmpty()) return

        // Primary: Yandex Browser NMT (240–770ms, guaranteed 1-to-1 JSON array, native RU quality)
        val yandexRes = tryYandexBrowserNmt(chunk)
        if (yandexRes != null) {
            for (i in chunk.indices) {
                val orig = chunk[i]
                val cand = decodeHtmlEntities(yandexRes[i]).trim()
                if (isValidRussianTranslation(orig, cand)) {
                    out[orig] = cand
                }
            }
            // At most ONE single multi-q fallback call for any lines Yandex left untranslated
            val missing = chunk.filter { !out.containsKey(it) }
            if (missing.isNotEmpty()) {
                val fallback = tryGoogleTranslateMultiQ("dict-chrome-ex", missing)
                    ?: tryGoogleTranslateMultiQ("gtx", missing)
                if (fallback != null) {
                    for (i in missing.indices) {
                        val orig = missing[i]
                        val cand = decodeHtmlEntities(fallback[i]).trim()
                        if (isValidRussianTranslation(orig, cand)) {
                            out[orig] = cand
                        }
                    }
                }
            }
            return
        }

        // Fallback 1 & 2: Google Translate translate_a/t multi-q (guaranteed 1-to-1 JSON array)
        val googleRes = tryGoogleTranslateMultiQ("dict-chrome-ex", chunk)
            ?: tryGoogleTranslateMultiQ("gtx", chunk)
        if (googleRes != null) {
            for (i in chunk.indices) {
                val orig = chunk[i]
                val cand = decodeHtmlEntities(googleRes[i]).trim()
                if (isValidRussianTranslation(orig, cand)) {
                    out[orig] = cand
                }
            }
        }
    }

    private fun tryYandexBrowserNmt(chunk: List<String>): List<String>? {
        return try {
            val formBuilder = FormBody.Builder()
            for (line in chunk) {
                formBuilder.add("text", line)
            }
            val url = "https://browser.translate.yandex.net/api/v1/tr.json/translate?lang=ru&srv=browser_video_translation"
            val request = Request.Builder()
                .url(url)
                .post(formBuilder.build())
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                .build()

            translateClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val jsonStr = response.body?.string() ?: return null
                if (jsonStr.isBlank() || jsonStr.trimStart().startsWith("<")) return null

                val obj = JSONObject(jsonStr)
                if (obj.optInt("code", 0) != 200) return null
                val arr = obj.optJSONArray("text") ?: return null
                if (arr.length() != chunk.size) return null

                ArrayList<String>(chunk.size).apply {
                    for (i in 0 until arr.length()) {
                        add(arr.optString(i, ""))
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun tryGoogleTranslateMultiQ(clientName: String, chunk: List<String>): List<String>? {
        return try {
            val formBuilder = FormBody.Builder()
            for (line in chunk) {
                formBuilder.add("q", line)
            }
            val url = "https://translate.googleapis.com/translate_a/t?client=$clientName&sl=auto&tl=ru"
            val request = Request.Builder()
                .url(url)
                .post(formBuilder.build())
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                .build()

            translateClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val jsonStr = response.body?.string() ?: return null
                val trimmed = jsonStr.trimStart()
                if (trimmed.isEmpty() || trimmed.startsWith("<")) return null

                val arr = JSONArray(trimmed)
                if (arr.length() != chunk.size) return null

                ArrayList<String>(chunk.size).apply {
                    for (i in 0 until arr.length()) {
                        val item = arr.opt(i)
                        val translated = when (item) {
                            is JSONArray -> item.optString(0, "")
                            is String -> item
                            else -> ""
                        }
                        add(translated)
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    // ─── Lightweight Disk JSON Cache (lyrics_cache_v2) ───

    private fun cacheResult(context: Context, bucketKey: String, baseKey: String, result: LyricsResult) {
        lyricsCache.put(bucketKey, result)
        if (baseKey != bucketKey) {
            // Only overwrite baseKey if it's empty or this result is better (synced or translated)
            val existingBase = lyricsCache.get(baseKey)
            if (existingBase == null || (!existingBase.isSynced && result.isSynced) || (!existingBase.isTranslatedToRussian && result.isTranslatedToRussian)) {
                lyricsCache.put(baseKey, result)
            }
        }
        writeToDiskCache(context, bucketKey, result)
        if (baseKey != bucketKey) {
            writeToDiskCache(context, baseKey, result)
        }
    }

    private fun cacheFileFor(context: Context, key: String): File {
        val dir = File(context.cacheDir, DISK_CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(28)
        return File(dir, "$hash.json")
    }

    private fun writeToDiskCache(context: Context, key: String, result: LyricsResult) {
        try {
            val file = cacheFileFor(context, key)
            val root = JSONObject().apply {
                put("sourceName", result.sourceName)
                put("isSynced", result.isSynced)
                put("isInstrumental", result.isInstrumental)
                put("isTranslatedToRussian", result.isTranslatedToRussian)

                val synced = result.lyrics as? SemanticLyrics.SyncedLyrics
                if (synced != null) {
                    val linesArr = JSONArray()
                    for (line in synced.text) {
                        val obj = JSONObject().apply {
                            put("t", line.text)
                            put("s", line.start.toLong())
                            put("e", line.end.toLong())
                            put("ei", line.endIsImplicit)
                            if (!line.translation.isNullOrBlank()) {
                                put("tr", line.translation)
                            }
                            if (!line.words.isNullOrEmpty()) {
                                val wArr = JSONArray()
                                for (w in line.words) {
                                    wArr.put(JSONObject().apply {
                                        put("b", w.begin.toLong())
                                        put("e", (w.endInclusive ?: w.begin).toLong())
                                        put("f", w.charRange.first)
                                        put("l", w.charRange.last)
                                        put("r", w.isRtl)
                                    })
                                }
                                put("w", wArr)
                            }
                        }
                        linesArr.put(obj)
                    }
                    put("lines", linesArr)
                }
            }
            file.writeText(root.toString(), Charsets.UTF_8)

            // Prune oldest files if cache exceeds limit
            val dir = file.parentFile ?: return
            val files = dir.listFiles() ?: return
            if (files.size > MAX_DISK_CACHE_FILES) {
                files.sortedBy { it.lastModified() }
                    .take(files.size - MAX_DISK_CACHE_FILES)
                    .forEach { it.delete() }
            }
        } catch (_: Exception) {
            // Disk cache is best-effort
        }
    }

    private fun readFromDiskCache(context: Context, key: String): LyricsResult? {
        val file = try {
            cacheFileFor(context, key)
        } catch (_: Exception) {
            return null
        }
        if (!file.exists()) return null
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val sourceName = root.optString("sourceName", "Cache")
            val isSynced = root.optBoolean("isSynced", false)
            val isInstrumental = root.optBoolean("isInstrumental", false)
            val isTranslatedToRussian = root.optBoolean("isTranslatedToRussian", false)

            if (isInstrumental) {
                return LyricsResult(null, sourceName, isSynced = false, isInstrumental = true, isTranslatedToRussian = true)
            }

            val linesArr = root.optJSONArray("lines") ?: return null
            val lines = ArrayList<SemanticLyrics.LyricLine>(linesArr.length())
            for (i in 0 until linesArr.length()) {
                val obj = linesArr.optJSONObject(i) ?: continue
                val text = obj.optString("t", "")
                val start = obj.optLong("s", 0L).coerceAtLeast(0L).toULong()
                val end = obj.optLong("e", start.toLong()).coerceAtLeast(start.toLong()).toULong()
                val endIsImplicit = obj.optBoolean("ei", true)
                val tr = obj.optString("tr", "").takeIf { it.isNotBlank() && it != "null" }

                val wArr = obj.optJSONArray("w")
                val words = if (wArr != null && wArr.length() > 0) {
                    ArrayList<SemanticLyrics.Word>(wArr.length()).apply {
                        for (j in 0 until wArr.length()) {
                            val wObj = wArr.optJSONObject(j) ?: continue
                            val begin = wObj.optLong("b", 0L).coerceAtLeast(0L).toULong()
                            val endInc = wObj.optLong("e", begin.toLong()).coerceAtLeast(begin.toLong()).toULong()
                            val f = wObj.optInt("f", 0)
                            val l = wObj.optInt("l", 0)
                            val rtl = wObj.optBoolean("r", false)
                            if (l >= f && f >= 0) {
                                add(SemanticLyrics.Word(begin, endInc, f..l, rtl))
                            }
                        }
                    }
                } else null

                lines.add(
                    SemanticLyrics.LyricLine(
                        text = text,
                        start = start,
                        end = end,
                        endIsImplicit = endIsImplicit,
                        words = words,
                        speaker = SpeakerEntity.Voice,
                        isTranslated = false,
                        translation = tr
                    )
                )
            }

            if (lines.isEmpty()) return null
            LyricsResult(
                lyrics = SemanticLyrics.SyncedLyrics(lines),
                sourceName = sourceName,
                isSynced = isSynced,
                isInstrumental = false,
                isTranslatedToRussian = isTranslatedToRussian
            )
        } catch (_: Exception) {
            try { file.delete() } catch (_: Exception) {}
            null
        }
    }
}
