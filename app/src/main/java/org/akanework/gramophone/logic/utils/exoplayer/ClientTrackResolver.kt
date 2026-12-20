package org.akanework.gramophone.logic.utils.exoplayer

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.gson.annotations.SerializedName
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.akanework.gramophone.logic.api.AuthManager
import org.akanework.gramophone.logic.utils.CoverUtils
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object ClientTrackResolver {
    private const val TAG = "ClientTrackResolver"
    private const val BACKEND_BASE_URL = "http://185.196.41.31"

    class OfflineOnlyBlockedException(message: String) : java.io.IOException(message)

    private val resolveInfoCache = java.util.concurrent.ConcurrentHashMap<String, TrackResolveInfo>()
    private val uriToTrackIdMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val trackCoverMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val coverListeners = java.util.concurrent.CopyOnWriteArrayList<(trackId: String, coverUrl: String) -> Unit>()

    @Volatile
    private var resolverAppContext: Context? = null

    private val httpClient = OkHttpClient.Builder()
        .connectionPool(okhttp3.ConnectionPool(5, 30, TimeUnit.SECONDS))
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    data class TrackResolveInfo(
        val trackId: Long,
        val sourceId: String,
        val isrc: String,
        val title: String,
        val artist: String,
        val album: String,
        val duration: Int,
        val isLossless: Boolean = false,
        val hasLocalFlac: Boolean = false,
        @SerializedName("cover_url") val coverUrl: String? = null
    )

    fun setContext(context: Context) {
        resolverAppContext = context.applicationContext
    }

    fun getDirectStreamUrl(trackId: Long): String? = null

    fun getTrackCover(trackId: String?): String? {
        if (trackId.isNullOrEmpty()) return null
        return trackCoverMap[trackId] ?: resolveInfoCache[trackId]?.coverUrl?.let { CoverUtils.upgradeCoverQuality(it) }
    }

    fun addCoverListener(listener: (trackId: String, coverUrl: String) -> Unit) {
        coverListeners.add(listener)
    }

    fun removeCoverListener(listener: (trackId: String, coverUrl: String) -> Unit) {
        coverListeners.remove(listener)
    }

    fun notifyCoverResolved(trackId: String, coverUrl: String) {
        coverListeners.forEach { listener ->
            try {
                listener(trackId, coverUrl)
            } catch (e: Exception) {
                Log.w(TAG, "Cover listener failed: ${e.message}")
            }
        }
    }

    fun upgradeCoverQuality(url: String?): String? = CoverUtils.upgradeCoverQuality(url)

    fun findTrackIdForUri(uri: Uri): String? {
        val seg = uri.lastPathSegment ?: ""
        if (seg.toLongOrNull() != null) return seg
        return uriToTrackIdMap[uri.toString()]
    }

    fun invalidateCache(trackId: Long) {
        resolveInfoCache.remove(trackId.toString())
        Log.w(TAG, "Cache invalidated for track $trackId")
        org.akanework.gramophone.logic.utils.PlaybackLogger.log("CACHE_INVALIDATED", "Purged resolve_info cache for track $trackId")
    }

    fun reportStreamFailure(trackId: Long, failedUrl: String) {
        invalidateCache(trackId)
    }

    /**
     * Resolves stream URI:
     * 1. Plays local offline file if downloaded.
     * 2. Respects offline-only mode.
     * 3. Fetches track metadata (/resolve_info) for cover & lossless flag, then returns backend /stream/{id} URI.
     */
    fun resolveStreamUrl(
        context: Context,
        rawUri: Uri,
        forceRefresh: Boolean = false,
        isForDownload: Boolean = false
    ): Uri {
        val path = rawUri.path ?: ""
        if (!path.contains("/stream/")) {
            return rawUri
        }
        val trackIdStr = rawUri.lastPathSegment ?: return rawUri
        val trackIdLong = trackIdStr.toLongOrNull()

        // 0. Check local offline storage
        if (!forceRefresh) {
            try {
                val localPath = org.akanework.gramophone.logic.offline.OfflineMusicDatabase.getInstance(context).getLocalPath(trackIdStr)
                if (!localPath.isNullOrEmpty()) {
                    val localFile = java.io.File(localPath)
                    if (localFile.exists() && localFile.length() > 0) {
                        Log.i(TAG, "⚡ [OFFLINE_STORAGE_HIT] Track $trackIdStr found on device storage ($localPath)! Playing offline.")
                        org.akanework.gramophone.logic.utils.PlaybackLogger.log("OFFLINE_PLAY", "⚡ [OFFLINE_HIT] Playing local offline file for track $trackIdStr ($localPath)")
                        return Uri.fromFile(localFile)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Offline storage check failed for $trackIdStr: ${e.message}")
            }
        }

        // 0.1. Offline-only mode: strictly block network resolution/streaming when enabled
        val isOfflineOnly = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).getBoolean("offline_only_mode", false)
        if (isOfflineOnly && !isForDownload) {
            Log.w(TAG, "🚫 [OFFLINE_ONLY_MODE] Track $trackIdStr is not downloaded locally and offline-only mode is active.")
            org.akanework.gramophone.logic.utils.PlaybackLogger.log("OFFLINE_ONLY", "Blocked network stream for track $trackIdStr (Offline-Only Mode Active)")
            throw OfflineOnlyBlockedException("Track $trackIdStr is not available offline")
        }

        if (forceRefresh && trackIdLong != null) {
            invalidateCache(trackIdLong)
        }

        try {
            val info = fetchTrackInfo(trackIdStr, forceRefresh)
            if (info != null) {
                if (!info.coverUrl.isNullOrEmpty()) {
                    val upgradedCover = CoverUtils.upgradeCoverQuality(info.coverUrl) ?: info.coverUrl
                    trackCoverMap[trackIdStr] = upgradedCover
                    org.akanework.gramophone.logic.utils.PlaybackLogger.log(
                        "COVER_RESOLVE",
                        "Resolved cover for ${info.artist} - ${info.title}: $upgradedCover"
                    )
                    org.akanework.gramophone.logic.GramophonePlaybackService.updateTrackCover(trackIdStr, upgradedCover)
                    notifyCoverResolved(trackIdStr, upgradedCover)
                }

                if (info.isLossless || info.hasLocalFlac) {
                    org.akanework.gramophone.logic.utils.PlaybackLogger.log("FLAC_DIRECT", "Playing direct Lossless FLAC stream for ${info.artist} - ${info.title}")
                    org.akanework.gramophone.logic.lossless.LosslessStateManager.markLossless(context, info.trackId.toString())
                }

                if (!isForDownload) {
                    org.akanework.gramophone.logic.utils.SmartPlaybackManager.onTrackRequested("${info.artist} - ${info.title}")
                }

                uriToTrackIdMap[rawUri.toString()] = info.trackId.toString()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Metadata resolve_info check failed for $rawUri: ${e.message}")
        }

        // All online YTM extraction & 512KB chunked streaming is handled identically on the Go backend
        return rawUri
    }

    private fun fetchTrackInfo(trackIdStr: String, forceRefresh: Boolean = false): TrackResolveInfo? {
        if (!forceRefresh) {
            val cached = resolveInfoCache[trackIdStr]
            if (cached != null) return cached
        }

        val url = "$BACKEND_BASE_URL/api/v1/tracks/${URLEncoder.encode(trackIdStr, "UTF-8")}/resolve_info"
        val req = Request.Builder().url(url).get().build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            val json = JSONObject(body)
            val rawCover = json.optString("cover_url").takeIf { it.isNotBlank() }
            val info = TrackResolveInfo(
                trackId = json.optLong("track_id"),
                sourceId = json.optString("source_id"),
                isrc = json.optString("isrc"),
                title = json.optString("title"),
                artist = json.optString("artist"),
                album = json.optString("album"),
                duration = json.optInt("duration"),
                isLossless = json.optBoolean("is_lossless", false),
                hasLocalFlac = json.optBoolean("has_local_flac", false),
                coverUrl = rawCover
            )
            resolveInfoCache[trackIdStr] = info
            if (!rawCover.isNullOrEmpty()) {
                val upgraded = CoverUtils.upgradeCoverQuality(rawCover) ?: rawCover
                trackCoverMap[trackIdStr] = upgraded
            }
            return info
        }
    }

    fun sendTelemetryDirect(
        type: String,
        trackId: Long,
        sourceId: String = "",
        isrc: String = "",
        artist: String = "",
        title: String = "",
        query: String = "",
        candidateId: String = "",
        candidateDur: Double = 0.0,
        uploader: String = "",
        score: Int = 0,
        official: Boolean = false,
        streamUrl: String = "",
        duration: Int = 0,
        source: String = "",
        elapsedTimeMs: Long = 0,
        message: String = ""
    ) {
        try {
            val logMsg = when (type) {
                "START" -> "Resolving track $trackId ($artist - $title) | ISRC: $isrc"
                "WINNER_SELECTED" -> "Winner selected for track $trackId: VideoID=$candidateId, Title='$title', Score=$score"
                "SUCCESS" -> "Success for track $trackId -> VideoID=$candidateId ($source) in ${elapsedTimeMs}ms"
                "ERROR" -> "Error for track $trackId: $message"
                else -> "Telemetry $type: VideoID=$candidateId, Score=$score $message"
            }
            org.akanework.gramophone.logic.utils.PlaybackLogger.log(type, logMsg)

            val token = resolverAppContext?.let { AuthManager.getToken(it) }
            if (token.isNullOrEmpty()) return

            val json = JSONObject().apply {
                put("type", type)
                put("track_id", trackId)
                if (sourceId.isNotEmpty()) put("source_id", sourceId)
                if (isrc.isNotEmpty()) put("isrc", isrc)
                if (artist.isNotEmpty()) put("artist", artist)
                if (title.isNotEmpty()) put("title", title)
                if (query.isNotEmpty()) put("query", query)
                if (candidateId.isNotEmpty()) put("candidate_id", candidateId)
                if (candidateDur > 0) put("candidate_dur", candidateDur)
                if (uploader.isNotEmpty()) put("uploader", uploader)
                if (score != 0) put("score", score)
                if (official) put("official", true)
                if (streamUrl.isNotEmpty()) put("stream_url", streamUrl)
                if (duration > 0) put("duration", duration)
                if (source.isNotEmpty()) put("source", source)
                if (elapsedTimeMs > 0) put("elapsed_time_ms", elapsedTimeMs)
                if (message.isNotEmpty()) put("message", message)
            }

            val reqBody = json.toString().toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("$BACKEND_BASE_URL/api/v1/extractor/telemetry")
                .header("Authorization", "Bearer $token")
                .post(reqBody)
                .build()

            httpClient.newCall(req).enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    Log.w(TAG, "Telemetry send failed: ${e.message}")
                }
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    response.close()
                }
            })
        } catch (e: Exception) {
            Log.w(TAG, "Telemetry send failed: ${e.message}")
        }
    }
}
