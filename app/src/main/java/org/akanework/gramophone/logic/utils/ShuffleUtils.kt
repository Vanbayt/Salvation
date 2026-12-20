package org.akanework.gramophone.logic.utils

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import org.akanework.gramophone.logic.api.TrackAudioFeature
import org.akanework.gramophone.logic.stats.AffinityProfile
import org.akanework.gramophone.logic.stats.PlaybackStatsDatabase
import org.akanework.gramophone.logic.stats.StatsTracker
import java.security.SecureRandom
import kotlin.math.abs
import kotlin.math.ln

/**
 * Dual-mode Shuffle Engine:
 * 1. Standard Shuffle (`affinityProfile == null`):
 *    Fair uniform dispersion across the whole collection using normalized primary-artist/album
 *    bucketing with jittered uniform spacing, soft 8-hour recently-played cooldown, and
 *    sliding-window artist/album anti-clustering.
 * 2. My Mix (`affinityProfile != null`):
 *    Smooth Efraimidis-Spirakis weighted random ordering biased gently toward user affinity,
 *    with skip penalties, 8-hour recency damping, and sliding-window dispersion.
 * 3. Zero-stutter queue updates:
 *    Preserves the active playing MediaItem and splices surrounding items via
 *    `removeMediaItems` / `addMediaItems` without re-opening the active stream.
 */
object ShuffleUtils {

    private val secureRandom = SecureRandom()
    private const val MAX_HISTORY_PER_COLLECTION = 6
    private const val AFFINITY_CACHE_TTL_MS = 60 * 1000L
    private const val RECENT_COOLDOWN_CACHE_TTL_MS = 30 * 1000L

    private val featRegex = Regex("""(?i)\s*[\(\[]?\s*(feat\.?|ft\.?|featuring)\b.*$""")
    private val artistSplitRegex = Regex("""\s*(?:;|,|&|/|\s+x\s+|\s+vs\.?\s+)\s*""", RegexOption.IGNORE_CASE)
    private val albumEditionRegex = Regex("""(?i)\s*[\(\[]\s*(?:\d{4}\s*)?(?:remaster(?:ed)?|deluxe|expanded|anniversary|collector'?s|special|bonus|mono|stereo)[^\)\]]*[\)\]]""")
    private val titleSuffixParenRegex = Regex("""(?i)\s*[\(\[]\s*(?:\d{4}\s*)?(?:remaster(?:ed)?|live(?:\s+at|\s+in|\s+from|\s+on|\s+@)?|acoustic|unplugged|demo|radio\s+edit|single\s+version|album\s+version|explicit|clean|bonus\s+track|deluxe|instrumental|karaoke|mono|stereo|feat\.?|ft\.?|featuring)[^\)\]]*[\)\]]""")
    private val titleDashSuffixRegex = Regex("""(?i)\s*[-–—]\s*(?:\d{4}\s*)?(?:remaster(?:ed)?|live(?:\s+at|\s+in|\s+from|\s+on)?|acoustic|unplugged|demo|radio\s+edit|single\s+version|album\s+version|mono|stereo).*$""")
    private val whitespaceRegex = Regex("""\s+""")

    private val shuffleHistoryCache = object : LinkedHashMap<String, ArrayDeque<List<String>>>(20, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArrayDeque<List<String>>>?): Boolean {
            return size > 30
        }
    }

    @Volatile
    private var originalQueue: List<MediaItem>? = null

    @Volatile
    private var cachedAffinityProfile: Pair<Long, AffinityProfile>? = null

    @Volatile
    private var cachedRecentlyPlayed: Pair<Long, Set<String>>? = null

    @Volatile
    private var cachedLastPlayedMap: Pair<Long, Map<String, Long>>? = null

    private fun logInfo(msg: String) {
        try {
            android.util.Log.i("ShuffleUtils", msg)
        } catch (_: Throwable) {
        }
    }

    private fun logWarn(msg: String) {
        try {
            android.util.Log.w("ShuffleUtils", msg)
        } catch (_: Throwable) {
        }
    }

    fun extractPrimaryArtist(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val withoutFeat = featRegex.replace(trimmed, "").trim()
        val first = artistSplitRegex.split(withoutFeat).firstOrNull()?.trim().orEmpty()
        return whitespaceRegex.replace(first.ifEmpty { trimmed }, " ").lowercase()
    }

    fun normalizeAlbumKey(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val stripped = albumEditionRegex.replace(trimmed, "").trim()
        return whitespaceRegex.replace(stripped.ifEmpty { trimmed }, " ").lowercase()
    }

    fun normalizeTitleKey(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        var stripped = featRegex.replace(trimmed, "")
        stripped = titleSuffixParenRegex.replace(stripped, "")
        stripped = titleDashSuffixRegex.replace(stripped, "")
        stripped = whitespaceRegex.replace(stripped.trim(), " ").lowercase()
        return stripped.ifEmpty { whitespaceRegex.replace(trimmed, " ").lowercase() }
    }

    fun getAffinityProfile(context: Context?): AffinityProfile {
        if (context == null) return AffinityProfile()
        val now = System.currentTimeMillis()
        cachedAffinityProfile?.let { (timestamp, profile) ->
            if (now - timestamp < AFFINITY_CACHE_TTL_MS) {
                return profile
            }
        }
        return try {
            val userId = StatsTracker.getUserId(context)
            val profile = PlaybackStatsDatabase.getInstance(context).getRecentAffinityProfile(userId, days = 14)
            cachedAffinityProfile = now to profile
            profile
        } catch (e: Throwable) {
            logWarn("getAffinityProfile error: ${e.message}")
            AffinityProfile()
        }
    }

    fun getRecentlyPlayedIds(context: Context?, hours: Int = 8): Set<String> {
        if (context == null) return emptySet()
        val now = System.currentTimeMillis()
        cachedRecentlyPlayed?.let { (ts, ids) ->
            if (now - ts < RECENT_COOLDOWN_CACHE_TTL_MS) {
                return ids
            }
        }
        return try {
            val userId = StatsTracker.getUserId(context)
            val ids = PlaybackStatsDatabase.getInstance(context).getRecentlyPlayedTrackIds(userId, hours = hours)
            cachedRecentlyPlayed = now to ids
            ids
        } catch (e: Throwable) {
            logWarn("getRecentlyPlayedIds error: ${e.message}")
            emptySet()
        }
    }

    fun getLastPlayedMap(context: Context?, days: Int = 30): Map<String, Long> {
        if (context == null) return emptyMap()
        val now = System.currentTimeMillis()
        cachedLastPlayedMap?.let { (ts, map) ->
            if (now - ts < RECENT_COOLDOWN_CACHE_TTL_MS) {
                return map
            }
        }
        return try {
            val userId = StatsTracker.getUserId(context)
            val map = PlaybackStatsDatabase.getInstance(context).getTrackLastPlayedMap(userId, days = days)
            cachedLastPlayedMap = now to map
            map
        } catch (e: Throwable) {
            logWarn("getLastPlayedMap error: ${e.message}")
            emptyMap()
        }
    }

    fun isSmartShuffleActive(context: Context?): Boolean {
        return getAffinityProfile(context).isSmart
    }

    fun <T> smartShuffle(
        items: List<T>,
        getArtist: (T) -> String,
        getAlbum: (T) -> String = { "" },
        getId: (T) -> String = { it.hashCode().toString() },
        getTitle: (T) -> String = { "" },
        collectionKey: String? = null,
        affinityProfile: AffinityProfile? = null,
        recentlyPlayedIds: Set<String> = emptySet(),
        lastPlayedMsMap: Map<String, Long> = emptyMap(),
        audioFeatures: Map<String, TrackAudioFeature> = emptyMap()
    ): List<T> {
        if (items.size <= 1) return items.toList()
        if (items.size == 2) {
            return if (secureRandom.nextBoolean()) items.reversed() else items.toList()
        }

        val total = items.size
        val effectiveKey = resolveCollectionKey(items, getId, collectionKey)

        val pastFirstTracks: Set<String>
        val lastOrder: List<String>?
        synchronized(shuffleHistoryCache) {
            val history = shuffleHistoryCache.getOrPut(effectiveKey) { ArrayDeque(MAX_HISTORY_PER_COLLECTION) }
            pastFirstTracks = history.takeLast(4).mapNotNull { it.firstOrNull() }.toSet()
            lastOrder = history.lastOrNull()
        }

        val activeAffinity = affinityProfile
        val useWeightedMix = activeAffinity != null && (
            activeAffinity.megaRepeatTrackIds.isNotEmpty() ||
                activeAffinity.hotTrackIds.isNotEmpty() ||
                activeAffinity.hotArtists.isNotEmpty() ||
                activeAffinity.hotAlbums.isNotEmpty() ||
                activeAffinity.penalizedTrackIds.isNotEmpty()
            )

        val ordered = if (useWeightedMix && activeAffinity != null) {
            weightedMixShuffle(items, getArtist, getAlbum, getId, activeAffinity, recentlyPlayedIds, lastPlayedMsMap)
        } else {
            balancedUniformShuffle(items, getArtist, getAlbum, getId, recentlyPlayedIds, lastPlayedMsMap)
        }

        // Break starting track repeats against recent runs
        if (ordered.size > 5 && pastFirstTracks.contains(getId(ordered[0]))) {
            val searchLimit = minOf(ordered.size, 30)
            for (idx in 1 until searchLimit) {
                val candId = getId(ordered[idx])
                if (!pastFirstTracks.contains(candId) && !recentlyPlayedIds.contains(candId)) {
                    swap(ordered, 0, idx)
                    break
                }
            }
        }

        // Break strict identical slot matches with the immediately preceding run
        if (lastOrder != null && lastOrder.size == ordered.size && ordered.size >= 8) {
            for (i in 1 until ordered.size - 1) {
                if (getId(ordered[i]) == lastOrder[i]) {
                    val alt = (i + 2 + secureRandom.nextInt(minOf(8, ordered.size - 2))).coerceAtMost(ordered.size - 1)
                    if (alt != i) swap(ordered, i, alt)
                }
            }
        }

        // Smooth transitions locally across a 6-track lookahead using cached BPM/energy/tags
        if (audioFeatures.isNotEmpty() && ordered.size >= 8) {
            optimizeLocalMicroFlow(ordered, getId, getArtist, getAlbum, getTitle, audioFeatures)
        }

        // Final sliding-window dispersion across normalized primary artists, albums, and canonical titles
        disperseByArtistAndAlbum(ordered, getArtist, getAlbum, getTitle)

        val idOrder = ordered.map(getId)
        synchronized(shuffleHistoryCache) {
            val history = shuffleHistoryCache.getOrPut(effectiveKey) { ArrayDeque(MAX_HISTORY_PER_COLLECTION) }
            if (history.size >= MAX_HISTORY_PER_COLLECTION) {
                history.removeFirst()
            }
            history.add(idOrder)
        }

        val modeLabel = if (useWeightedMix) "MyMixWeighted" else "UniformBalanced"
        logInfo(
            "$modeLabel done: total=$total, recentCooldown=${recentlyPlayedIds.size}, features=${audioFeatures.size}. Head: " +
                ordered.take(6).joinToString {
                    val a = getArtist(it)
                    val t = getTitle(it)
                    if (t.isNotEmpty()) "$a - $t" else "$a (${getId(it)})"
                }
        )

        return ordered
    }

    /**
     * Algorithm A (Standard Shuffle):
     * Assigns each artist's tracks evenly spaced random-jittered positions across [0, 1)
     * so every track in a 1391-song library has an equal chance at the start, while all songs
     * from the same artist/album stay naturally separated across the full timeline.
     */
    private fun <T> balancedUniformShuffle(
        items: List<T>,
        getArtist: (T) -> String,
        getAlbum: (T) -> String,
        getId: (T) -> String,
        recentlyPlayedIds: Set<String>,
        lastPlayedMsMap: Map<String, Long> = emptyMap()
    ): MutableList<T> {
        val artistBuckets = LinkedHashMap<String, MutableList<T>>()
        for (item in items) {
            val artistKey = extractPrimaryArtist(getArtist(item)).ifEmpty { "__id_${getId(item)}" }
            artistBuckets.getOrPut(artistKey) { mutableListOf() }.add(item)
        }

        val recentCount = maxOf(recentlyPlayedIds.size, lastPlayedMsMap.size)
        val applyCooldown = recentCount > 0 && recentlyPlayedIds.size < (items.size * 3) / 4
        val nowMs = System.currentTimeMillis()
        val positioned = ArrayList<Pair<Double, T>>(items.size)

        for ((_, artistTracks) in artistBuckets) {
            // Interleave albums inside the artist bucket so tracks from the same album are farthest apart
            val interleaved = interleaveAlbums(artistTracks, getAlbum)
            val m = interleaved.size
            val span = 1.0 / m
            val baseOffset = secureRandom.nextDouble() * span

            for (j in 0 until m) {
                val track = interleaved[j]
                val tid = getId(track)
                val jitter = (secureRandom.nextDouble() - 0.5) * 0.70 * span
                var pos = (baseOffset + j * span + jitter).coerceIn(0.0, 0.999999)
                // Wrap slightly to preserve uniform density near boundaries
                if (pos >= 1.0) pos -= 1.0

                val lastTs = lastPlayedMsMap[tid]
                if (lastTs != null && lastTs > 0L) {
                    val ageHours = (nowMs - lastTs).coerceAtLeast(0L) / 3_600_000.0
                    when {
                        applyCooldown && ageHours < 6.0 -> pos = 0.50 + pos * 0.50
                        applyCooldown && ageHours < 48.0 -> pos = 0.22 + pos * 0.78
                        ageHours >= 30.0 * 24.0 -> pos = (pos - 0.08).coerceAtLeast(0.0)
                    }
                } else if (applyCooldown && recentlyPlayedIds.contains(tid)) {
                    pos = 0.50 + pos * 0.50
                } else if (lastPlayedMsMap.isNotEmpty()) {
                    // Unplayed Forgotten Gem gentle lift while preserving fair global reach
                    pos = (pos - 0.08).coerceAtLeast(0.0)
                }

                positioned.add(pos to track)
            }
        }

        positioned.sortBy { it.first }
        return positioned.mapTo(ArrayList(items.size)) { it.second }
    }

    /**
     * Algorithm B (My Mix fallback):
     * Uses Efraimidis-Spirakis weighted random sampling (`-ln(u) / weight`) so favorites surface
     * organically without locking the top 30 songs into a hard wall, while damping recently played
     * and skipped tracks and boosting Forgotten Gems (>30d or unplayed).
     */
    private fun <T> weightedMixShuffle(
        items: List<T>,
        getArtist: (T) -> String,
        getAlbum: (T) -> String,
        getId: (T) -> String,
        affinity: AffinityProfile,
        recentlyPlayedIds: Set<String>,
        lastPlayedMsMap: Map<String, Long> = emptyMap()
    ): MutableList<T> {
        val nowMs = System.currentTimeMillis()
        val scored = ArrayList<Pair<Double, T>>(items.size)
        for (item in items) {
            val tid = getId(item)
            val artistRaw = getArtist(item).trim().lowercase()
            val primaryArtist = extractPrimaryArtist(artistRaw)
            val albumRaw = getAlbum(item).trim().lowercase()
            val albumNorm = normalizeAlbumKey(albumRaw)

            var weight = 1.0
            when {
                affinity.penalizedTrackIds.contains(tid) -> weight *= 0.25
                affinity.megaRepeatTrackIds.contains(tid) -> weight *= 3.8
                affinity.hotTrackIds.contains(tid) -> weight *= 2.4
                (artistRaw.isNotEmpty() && affinity.hotArtists.contains(artistRaw)) ||
                    (primaryArtist.isNotEmpty() && affinity.hotArtists.contains(primaryArtist)) -> weight *= 1.65
                (albumRaw.isNotEmpty() && affinity.hotAlbums.contains(albumRaw)) ||
                    (albumNorm.isNotEmpty() && affinity.hotAlbums.contains(albumNorm)) -> weight *= 1.4
            }

            val lastTs = lastPlayedMsMap[tid]
            when {
                lastTs != null && lastTs > 0L -> {
                    val ageHours = (nowMs - lastTs).coerceAtLeast(0L) / 3_600_000.0
                    weight *= when {
                        ageHours < 6.0 -> 0.22
                        ageHours < 48.0 -> 0.55
                        ageHours >= 30.0 * 24.0 -> 1.25
                        else -> 1.0
                    }
                }
                recentlyPlayedIds.contains(tid) -> weight *= 0.28
                lastPlayedMsMap.isNotEmpty() -> weight *= 1.25
            }

            val u = secureRandom.nextDouble().coerceAtLeast(1e-9)
            val key = -ln(u) / weight
            scored.add(key to item)
        }
        scored.sortBy { it.first }
        return scored.mapTo(ArrayList(items.size)) { it.second }
    }

    /**
     * Smooths harsh tag/energy/BPM jumps locally within a small 6-track lookahead window
     * while preserving global randomness and avoiding immediate artist/album/title collisions.
     */
    private fun <T> optimizeLocalMicroFlow(
        list: MutableList<T>,
        getId: (T) -> String,
        getArtist: (T) -> String,
        getAlbum: (T) -> String,
        getTitle: (T) -> String,
        audioFeatures: Map<String, TrackAudioFeature>
    ) {
        val window = 6
        for (i in 0 until list.size - 2) {
            val fCur = audioFeatures[getId(list[i])] ?: continue
            val curArtist = extractPrimaryArtist(getArtist(list[i]))
            val curTitle = normalizeTitleKey(getTitle(list[i]))
            val limit = minOf(list.size, i + 1 + window)

            var bestIdx = i + 1
            var bestCost = Double.MAX_VALUE
            for (k in (i + 1) until limit) {
                val cand = list[k]
                val candArtist = extractPrimaryArtist(getArtist(cand))
                val candTitle = normalizeTitleKey(getTitle(cand))
                if (curArtist.isNotEmpty() && candArtist == curArtist) continue
                if (curTitle.isNotEmpty() && candTitle == curTitle) continue

                val fCand = audioFeatures[getId(cand)]
                var cost = (k - (i + 1)) * 0.12
                if (fCand != null) {
                    cost += abs(fCur.energy - fCand.energy) * 1.4
                    val bpmCompat = bpmCompatibility(fCur.bpm, fCand.bpm)
                    cost += (1.0 - bpmCompat) * 0.65
                    if (fCur.bpm != 120.0 && fCand.bpm != 120.0) {
                        val harmCompat = harmonicCompatibility(fCur.key, fCur.mode, fCand.key, fCand.mode)
                        cost += (1.0 - harmCompat) * 0.55
                    }
                    if (fCur.tags.isNotEmpty() && fCand.tags.isNotEmpty()) {
                        var shared = 0
                        for (t in fCur.tags) {
                            if (fCand.tags.contains(t)) shared++
                        }
                        if (shared > 0) {
                            cost -= 0.45 * (shared.toDouble() / maxOf(fCur.tags.size, fCand.tags.size))
                        } else {
                            cost += 0.55
                        }
                    }
                } else {
                    cost += 0.35
                }
                if (cost < bestCost) {
                    bestCost = cost
                    bestIdx = k
                }
            }
            if (bestIdx != i + 1) {
                swap(list, i + 1, bestIdx)
            }
        }
    }

    private val camelotMinor = intArrayOf(5, 12, 7, 2, 9, 4, 11, 6, 1, 8, 3, 10)
    private val camelotMajor = intArrayOf(8, 3, 10, 5, 12, 7, 2, 9, 4, 11, 6, 1)

    internal fun harmonicCompatibility(keyA: Int, modeA: Int, keyB: Int, modeB: Int): Double {
        if (keyA !in 0..11 || keyB !in 0..11 || (modeA != 0 && modeA != 1) || (modeB != 0 && modeB != 1)) {
            return 0.5
        }
        val numA = if (modeA == 0) camelotMinor[keyA] else camelotMajor[keyA]
        val numB = if (modeB == 0) camelotMinor[keyB] else camelotMajor[keyB]
        val rawDist = abs(numA - numB)
        val dist = if (rawDist > 6) 12 - rawDist else rawDist
        val sameMode = modeA == modeB
        return when {
            dist == 0 && sameMode -> 1.0
            dist == 1 && sameMode -> 0.92
            dist == 0 && !sameMode -> 0.90
            dist == 2 && sameMode -> 0.72
            dist == 1 && !sameMode -> 0.65
            dist == 3 || dist == 4 -> 0.35
            else -> 0.10
        }
    }

    internal fun bpmCompatibility(bpmA: Double, bpmB: Double): Double {
        if (bpmA <= 0.0 || bpmB <= 0.0) return 0.5
        var minDiff = abs(bpmA - bpmB) / maxOf(bpmA, bpmB)
        for (mult in doubleArrayOf(2.0, 0.5)) {
            val scaled = bpmA * mult
            val d = abs(scaled - bpmB) / maxOf(scaled, bpmB)
            if (d < minDiff) minDiff = d
        }
        return when {
            minDiff <= 0.03 -> 1.0
            minDiff <= 0.06 -> 0.88
            minDiff <= 0.12 -> 0.68
            minDiff >= 0.35 -> 0.0
            else -> 0.68 * (0.35 - minDiff) / (0.35 - 0.12)
        }
    }

    private fun <T> interleaveAlbums(artistTracks: List<T>, getAlbum: (T) -> String): List<T> {
        if (artistTracks.size <= 2) {
            return ArrayList(artistTracks).also { fisherYatesShuffle(it) }
        }
        val byAlbum = LinkedHashMap<String, MutableList<T>>()
        for (t in artistTracks) {
            val ak = normalizeAlbumKey(getAlbum(t))
            byAlbum.getOrPut(ak) { mutableListOf() }.add(t)
        }
        val albumLists = byAlbum.values.toMutableList()
        albumLists.forEach { fisherYatesShuffle(it) }
        fisherYatesShuffle(albumLists)

        val result = ArrayList<T>(artistTracks.size)
        var added = true
        while (added) {
            added = false
            for (list in albumLists) {
                if (list.isNotEmpty()) {
                    result.add(list.removeAt(list.size - 1))
                    added = true
                }
            }
        }
        return result
    }

    /**
     * Enforces a sliding window over normalized primary artists (window <= 4),
     * albums (window <= 2), and canonical titles (window <= 20, to separate studio/live/remaster
     * editions of the same song) without distorting overall order.
     */
    private fun <T> disperseByArtistAndAlbum(
        list: MutableList<T>,
        getArtist: (T) -> String,
        getAlbum: (T) -> String,
        getTitle: (T) -> String = { "" }
    ) {
        if (list.size <= 3) return
        val uniqueArtists = list.asSequence().map { extractPrimaryArtist(getArtist(it)) }.filter { it.isNotEmpty() }.distinct().count()
        val artistWindow = if (uniqueArtists > 1) minOf(4, uniqueArtists - 1) else 0
        val albumWindow = 2
        val titleWindow = 20

        for (i in 1 until list.size) {
            val curArtist = extractPrimaryArtist(getArtist(list[i]))
            val curAlbum = normalizeAlbumKey(getAlbum(list[i]))
            val curTitle = normalizeTitleKey(getTitle(list[i]))

            val artistTooClose = artistWindow > 0 && curArtist.isNotEmpty() && (maxOf(0, i - artistWindow) until i).any {
                extractPrimaryArtist(getArtist(list[it])) == curArtist
            }
            val albumTooClose = !artistTooClose && curAlbum.isNotEmpty() && (maxOf(0, i - albumWindow) until i).any {
                normalizeAlbumKey(getAlbum(list[it])) == curAlbum
            }
            val titleTooClose = curTitle.isNotEmpty() && (maxOf(0, i - titleWindow) until i).any {
                normalizeTitleKey(getTitle(list[it])) == curTitle
            }

            if (!artistTooClose && !albumTooClose && !titleTooClose) continue

            // Search ahead for the nearest clean swap candidate that satisfies both source & target windows
            val maxLookAhead = minOf(list.size, i + 60)
            var swapped = false
            for (k in (i + 1) until maxLookAhead) {
                val candArtist = extractPrimaryArtist(getArtist(list[k]))
                val candAlbum = normalizeAlbumKey(getAlbum(list[k]))
                val candTitle = normalizeTitleKey(getTitle(list[k]))

                val candFitsAtI = (artistWindow == 0 || candArtist.isEmpty() || (maxOf(0, i - artistWindow) until i).none {
                    extractPrimaryArtist(getArtist(list[it])) == candArtist
                }) && (candAlbum.isEmpty() || (maxOf(0, i - albumWindow) until i).none {
                    normalizeAlbumKey(getAlbum(list[it])) == candAlbum
                }) && (candTitle.isEmpty() || (maxOf(0, i - titleWindow) until i).none {
                    normalizeTitleKey(getTitle(list[it])) == candTitle
                })

                val curArtistFitsAtK = artistWindow == 0 || curArtist.isEmpty() || (maxOf(0, k - artistWindow) until minOf(list.size, k + artistWindow + 1)).none { idx ->
                    idx != k && idx != i && extractPrimaryArtist(getArtist(list[idx])) == curArtist
                }
                val curTitleFitsAtK = curTitle.isEmpty() || (maxOf(0, k - titleWindow) until minOf(list.size, k + titleWindow + 1)).none { idx ->
                    idx != k && idx != i && normalizeTitleKey(getTitle(list[idx])) == curTitle
                }

                if (candFitsAtI && curArtistFitsAtK && curTitleFitsAtK) {
                    swap(list, i, k)
                    swapped = true
                    break
                }
            }

            // Relaxed fallback: at least avoid direct back-to-back artist or canonical title collision
            if (!swapped && (
                    (artistTooClose && curArtist.isNotEmpty() && extractPrimaryArtist(getArtist(list[i - 1])) == curArtist) ||
                        (titleTooClose && curTitle.isNotEmpty() && normalizeTitleKey(getTitle(list[i - 1])) == curTitle)
                    )
            ) {
                for (k in (i + 1) until list.size) {
                    val candArtist = extractPrimaryArtist(getArtist(list[k]))
                    val candTitle = normalizeTitleKey(getTitle(list[k]))
                    if (candArtist != curArtist && candTitle != curTitle) {
                        swap(list, i, k)
                        break
                    }
                }
            }
        }
    }

    private fun <T> resolveCollectionKey(
        items: List<T>,
        getId: (T) -> String,
        collectionKey: String?
    ): String {
        if (!collectionKey.isNullOrBlank()) return collectionKey
        val sortedSample = items.asSequence().map(getId).sorted().take(8).joinToString("_")
        return "${items.size}_$sortedSample"
    }

    private fun <T> swap(list: MutableList<T>, i: Int, j: Int) {
        if (i == j) return
        val tmp = list[i]
        list[i] = list[j]
        list[j] = tmp
    }

    private fun <T> fisherYatesShuffle(list: MutableList<T>) {
        for (i in list.size - 1 downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val temp = list[i]
            list[i] = list[j]
            list[j] = temp
        }
    }

    fun smartShuffleMediaItems(
        items: List<MediaItem>,
        context: Context? = null,
        collectionKey: String? = null,
        lastPlayedMsMap: Map<String, Long> = getLastPlayedMap(context),
        audioFeatures: Map<String, TrackAudioFeature> = if (context != null) AudioFeatureCache.getAll(context) else emptyMap()
    ): List<MediaItem> = smartShuffle(
        items = items,
        getArtist = { it.mediaMetadata.artist?.toString() ?: "" },
        getAlbum = { it.mediaMetadata.albumTitle?.toString() ?: "" },
        getId = { it.mediaId.ifEmpty { it.requestMetadata.mediaUri?.toString() ?: it.hashCode().toString() } },
        getTitle = { it.mediaMetadata.title?.toString() ?: "" },
        collectionKey = collectionKey,
        affinityProfile = null,
        recentlyPlayedIds = getRecentlyPlayedIds(context),
        lastPlayedMsMap = lastPlayedMsMap,
        audioFeatures = audioFeatures
    )

    /**
     * Instant local skip reaction for active queue:
     * scans the next 14 upcoming slots and pushes tracks sharing the skipped artist, album,
     * or primary genre tag further down the upcoming window without interrupting playback.
     */
    fun reactToSkipInActiveQueue(
        player: Player,
        skippedTrackId: String,
        skippedArtist: String,
        skippedAlbum: String = "",
        audioFeatures: Map<String, TrackAudioFeature> = emptyMap()
    ) {
        val curIdx = player.currentMediaItemIndex
        val total = player.mediaItemCount
        if (curIdx < 0 || curIdx + 2 >= total) return

        val lookaheadLimit = minOf(total, curIdx + 1 + 14)
        val pushWindowEnd = minOf(total, curIdx + 1 + 40)
        if (pushWindowEnd <= curIdx + 2) return

        val skippedPrimary = extractPrimaryArtist(skippedArtist)
        val skippedAlbumNorm = normalizeAlbumKey(skippedAlbum)
        val skippedTopTag = audioFeatures[skippedTrackId]?.tags?.firstOrNull()?.lowercase()

        val headKeep = ArrayList<MediaItem>()
        val tailBuffer = ArrayList<MediaItem>()
        val demoted = ArrayList<MediaItem>()

        for (i in (curIdx + 1) until pushWindowEnd) {
            val item = player.getMediaItemAt(i)
            if (i < lookaheadLimit) {
                val itemArtist = extractPrimaryArtist(item.mediaMetadata.artist?.toString() ?: "")
                val itemAlbum = normalizeAlbumKey(item.mediaMetadata.albumTitle?.toString() ?: "")
                val itemTopTag = audioFeatures[item.mediaId]?.tags?.firstOrNull()?.lowercase()

                val matches = (skippedPrimary.isNotEmpty() && itemArtist == skippedPrimary) ||
                    (skippedAlbumNorm.isNotEmpty() && itemAlbum == skippedAlbumNorm) ||
                    (skippedTopTag != null && itemTopTag == skippedTopTag)

                if (matches) {
                    demoted.add(item)
                } else {
                    headKeep.add(item)
                }
            } else {
                tailBuffer.add(item)
            }
        }

        if (demoted.isEmpty() || (headKeep.isEmpty() && tailBuffer.isEmpty())) return

        val reordered = ArrayList<MediaItem>(headKeep.size + tailBuffer.size + demoted.size)
        reordered.addAll(headKeep)
        reordered.addAll(tailBuffer)
        reordered.addAll(demoted)

        try {
            player.removeMediaItems(curIdx + 1, pushWindowEnd)
            player.addMediaItems(curIdx + 1, reordered)
            logInfo("reactToSkipInActiveQueue: pushed ${demoted.size} similar tracks back beyond slot $lookaheadLimit")
        } catch (e: Throwable) {
            logWarn("reactToSkipInActiveQueue failed: ${e.message}")
        }
    }

    fun playWithSmartShuffle(
        player: Player,
        mediaItems: List<MediaItem>,
        startWithMediaId: String? = null,
        context: Context? = null,
        collectionKey: String? = null
    ) {
        if (mediaItems.isEmpty()) return

        originalQueue = mediaItems.toList()

        val shuffled = smartShuffleMediaItems(
            items = mediaItems,
            context = context,
            collectionKey = collectionKey
        ).toMutableList()

        if (!startWithMediaId.isNullOrEmpty()) {
            val startIdx = shuffled.indexOfFirst { it.mediaId == startWithMediaId }
            if (startIdx > 0) {
                val item = shuffled.removeAt(startIdx)
                shuffled.add(0, item)

                if (shuffled.size > 2) {
                    val a0 = extractPrimaryArtist(shuffled[0].mediaMetadata.artist?.toString() ?: "")
                    val a1 = extractPrimaryArtist(shuffled[1].mediaMetadata.artist?.toString() ?: "")
                    if (a0.isNotEmpty() && a0 == a1) {
                        for (k in 2 until minOf(shuffled.size, 25)) {
                            val ak = extractPrimaryArtist(shuffled[k].mediaMetadata.artist?.toString() ?: "")
                            if (ak != a0) {
                                swap(shuffled, 1, k)
                                break
                            }
                        }
                    }
                }
            }
        }

        player.shuffleModeEnabled = true
        player.setMediaItems(shuffled, 0, 0L)
        player.prepare()
        player.play()
        logInfo("playWithSmartShuffle: started with ${shuffled.size} items, first is ${shuffled.firstOrNull()?.mediaMetadata?.title}")
    }

    /**
     * Seamlessly shuffles the active queue around the currently playing track without
     * interrupting or re-opening the active audio stream.
     */
    fun applySmartShuffleToActiveQueue(
        player: Player,
        context: Context? = null
    ) {
        val currentIndex = player.currentMediaItemIndex
        val totalCount = player.mediaItemCount
        if (currentIndex < 0 || currentIndex >= totalCount || totalCount <= 1) return

        val currentItem = player.getMediaItemAt(currentIndex)
        val allItems = ArrayList<MediaItem>(totalCount)
        val remainingItems = ArrayList<MediaItem>(totalCount - 1)

        for (i in 0 until totalCount) {
            val item = player.getMediaItemAt(i)
            allItems.add(item)
            if (i != currentIndex) {
                remainingItems.add(item)
            }
        }

        if (originalQueue == null || originalQueue!!.size < totalCount) {
            originalQueue = allItems
        }

        val collectionKey = "active_${totalCount}_" + allItems.asSequence().map { it.mediaId }.sorted().take(6).joinToString("_")
        val shuffledUpcoming = smartShuffleMediaItems(
            items = remainingItems,
            context = context,
            collectionKey = collectionKey
        ).toMutableList()

        if (shuffledUpcoming.size > 1) {
            val curArtist = extractPrimaryArtist(currentItem.mediaMetadata.artist?.toString() ?: "")
            val nextArtist = extractPrimaryArtist(shuffledUpcoming[0].mediaMetadata.artist?.toString() ?: "")
            if (curArtist.isNotEmpty() && curArtist == nextArtist) {
                for (k in 1 until minOf(shuffledUpcoming.size, 25)) {
                    val candArtist = extractPrimaryArtist(shuffledUpcoming[k].mediaMetadata.artist?.toString() ?: "")
                    if (candArtist != curArtist) {
                        swap(shuffledUpcoming, 0, k)
                        break
                    }
                }
            }
        }

        try {
            if (currentIndex + 1 < totalCount) {
                player.removeMediaItems(currentIndex + 1, totalCount)
            }
            if (currentIndex > 0) {
                player.removeMediaItems(0, currentIndex)
            }
            if (shuffledUpcoming.isNotEmpty()) {
                player.addMediaItems(1, shuffledUpcoming)
            }
        } catch (e: Throwable) {
            logWarn("Seamless shuffle splice failed (${e.message}), falling back to setMediaItems")
            val newQueue = ArrayList<MediaItem>(totalCount)
            newQueue.add(currentItem)
            newQueue.addAll(shuffledUpcoming)
            val currentPos = player.currentPosition
            val wasPlaying = player.isPlaying
            player.setMediaItems(newQueue, 0, currentPos)
            if (wasPlaying) player.play()
        }
    }

    /**
     * Seamlessly restores the original linear queue around the currently playing track
     * without interrupting active playback.
     */
    fun restoreOriginalQueue(player: Player) {
        val original = originalQueue
        if (original.isNullOrEmpty()) {
            player.shuffleModeEnabled = false
            return
        }

        val currentIndex = player.currentMediaItemIndex
        val totalCount = player.mediaItemCount
        val currentId = player.currentMediaItem?.mediaId

        if (currentIndex < 0 || totalCount == 0 || currentId.isNullOrEmpty()) {
            player.shuffleModeEnabled = false
            player.setMediaItems(original, 0, 0L)
            return
        }

        val targetIndex = original.indexOfFirst { it.mediaId == currentId }
        if (targetIndex < 0) {
            val curPos = player.currentPosition
            val wasPlaying = player.isPlaying
            player.shuffleModeEnabled = false
            player.setMediaItems(original, 0, curPos)
            if (wasPlaying) player.play()
            return
        }

        player.shuffleModeEnabled = false
        try {
            if (currentIndex + 1 < totalCount) {
                player.removeMediaItems(currentIndex + 1, totalCount)
            }
            if (currentIndex > 0) {
                player.removeMediaItems(0, currentIndex)
            }
            if (targetIndex > 0) {
                player.addMediaItems(0, original.subList(0, targetIndex))
            }
            if (targetIndex + 1 < original.size) {
                player.addMediaItems(targetIndex + 1, original.subList(targetIndex + 1, original.size))
            }
        } catch (e: Throwable) {
            logWarn("Seamless restore splice failed (${e.message}), falling back to setMediaItems")
            val currentPos = player.currentPosition
            val wasPlaying = player.isPlaying
            player.setMediaItems(original, targetIndex, currentPos)
            if (wasPlaying) player.play()
        }
    }

    fun toggleShuffle(
        player: Player,
        context: Context? = null,
        forceState: Boolean? = null
    ): Boolean {
        val target = forceState ?: !player.shuffleModeEnabled
        if (target) {
            player.shuffleModeEnabled = true
            applySmartShuffleToActiveQueue(player, context)
        } else {
            restoreOriginalQueue(player)
        }
        return target
    }

    fun reshuffleActiveQueue(
        player: Player,
        context: Context? = null
    ) {
        player.shuffleModeEnabled = true
        applySmartShuffleToActiveQueue(player, context)
    }

    fun setOriginalQueue(mediaItems: List<MediaItem>) {
        originalQueue = mediaItems.toList()
    }

    fun appendToOriginalQueue(extraItems: List<MediaItem>) {
        if (extraItems.isEmpty()) return
        val existing = originalQueue ?: return
        val existingIds = existing.mapTo(HashSet()) { it.mediaId }
        val toAdd = extraItems.filter { it.mediaId !in existingIds }
        if (toAdd.isNotEmpty()) {
            originalQueue = existing + toAdd
        }
    }

    fun <T> balancedShuffle(items: List<T>, getGroupKey: (T) -> String): List<T> {
        return smartShuffle(items, getArtist = getGroupKey)
    }

    fun applyPhysicalShuffle(player: androidx.media3.session.MediaController, context: Context? = null) {
        applySmartShuffleToActiveQueue(player, context)
    }
}
