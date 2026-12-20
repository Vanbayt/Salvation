package org.akanework.gramophone.logic.utils

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.logic.api.MixGenerateRequest
import org.akanework.gramophone.logic.api.MixSteerRequest
import org.akanework.gramophone.logic.api.NetworkClient
import org.akanework.gramophone.logic.api.Track
import org.akanework.gramophone.logic.stats.PlaybackStatsDatabase
import org.akanework.gramophone.logic.stats.StatsTracker
import java.lang.ref.WeakReference
import java.util.Calendar

/**
 * Real-time queue steering controller:
 * - In "Мой микс": dynamically calls POST /api/v1/mix/steer on skips or track completions
 *   to adapt upcoming tracks smoothly to session mood/feedback.
 * - In Standard Shuffle: reacts instantly on skips by pushing upcoming tracks of the
 *   skipped artist/album/dominant tag further down the queue without audio interruption.
 */
object MixSessionSteerer {

    private const val TAG = "MixSessionSteerer"
    private const val STEER_WINDOW = 30
    private const val MAX_SESSION_MEMORY = 10

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var playerRef: WeakReference<Player>? = null

    private val likedInSession = ArrayDeque<String>(MAX_SESSION_MEMORY)
    private val skippedInSession = ArrayDeque<String>(MAX_SESSION_MEMORY)
    private var consecutiveSkips = 0
    private var activeMixId: String? = null

    fun attachPlayer(player: Player?) {
        playerRef = if (player != null) WeakReference(player) else null
    }

    fun resetSession(mixTag: String = "mix_${System.currentTimeMillis()}") {
        synchronized(this) {
            activeMixId = mixTag
            likedInSession.clear()
            skippedInSession.clear()
            consecutiveSkips = 0
        }
    }

    /**
     * Builds "Мой микс" track order via Go server pgvector+tags wave engine (POST /api/v1/mix/generate),
     * falling back transparently to local smartShuffle with affinity, recency & cached audio features if offline.
     */
    fun buildMyMixOrder(context: Context, tracks: List<Track>): List<Track> {
        if (tracks.size <= 1) return tracks

        val appCtx = context.applicationContext
        val userId = StatsTracker.getUserId(appCtx)
        val affinity = ShuffleUtils.getAffinityProfile(appCtx)
        val recentIds = ShuffleUtils.getRecentlyPlayedIds(appCtx, hours = 8)
        val lastPlayedMap = ShuffleUtils.getLastPlayedMap(appCtx, days = 30)
        val skippedIds = try {
            PlaybackStatsDatabase.getInstance(appCtx).getRecentlySkippedTrackIds(userId, hours = 24, limit = 100)
        } catch (_: Exception) {
            emptySet()
        }

        val trackLongIds = tracks.mapNotNull { it.id.toLongOrNull() }
        if (trackLongIds.isNotEmpty()) {
            try {
                val req = MixGenerateRequest(
                    trackIds = trackLongIds,
                    hourOfDay = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
                    recentPlayedIds = recentIds.toList(),
                    skippedIds = skippedIds.toList(),
                    megaRepeatIds = affinity.megaRepeatTrackIds.toList(),
                    hotTrackIds = affinity.hotTrackIds.toList(),
                    hotArtists = affinity.hotArtists.toList()
                )
                val resp = NetworkClient.getApi(appCtx).generateSmartMix(req).execute()
                val body = resp.body()
                if (resp.isSuccessful && body != null && body.trackIds.isNotEmpty()) {
                    val byId = tracks.associateBy { it.id }
                    val ordered = ArrayList<Track>(tracks.size)
                    val seen = HashSet<String>(tracks.size)
                    for (id in body.trackIds) {
                        val t = byId[id]
                        if (t != null && seen.add(id)) {
                            ordered.add(t)
                        }
                    }
                    for (t in tracks) {
                        if (seen.add(t.id)) {
                            ordered.add(t)
                        }
                    }
                    if (ordered.isNotEmpty()) {
                        resetSession("srv_${body.engine}")
                        Log.i(TAG, "Server MyMix ready: engine=${body.engine}, tracks=${ordered.size}, latencyMs=${body.latencyMs}")
                        return ordered
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Server MyMix failed, using local affinity fallback: ${e.message}")
            }
        }

        resetSession("local_fallback")
        return ShuffleUtils.smartShuffle(
            items = tracks,
            getArtist = { it.artist },
            getAlbum = { it.album ?: "" },
            getId = { it.id },
            getTitle = { it.title },
            collectionKey = "my_mix",
            affinityProfile = affinity,
            recentlyPlayedIds = recentIds,
            lastPlayedMsMap = lastPlayedMap,
            audioFeatures = AudioFeatureCache.getAll(appCtx)
        )
    }

    fun onSessionTrackEvent(
        context: Context,
        trackId: String,
        artist: String,
        album: String?,
        contextSource: String?,
        wasSkipped: Boolean,
        wasCompleted: Boolean
    ) {
        if (!wasSkipped && !wasCompleted) return
        val player = playerRef?.get() ?: return
        val appCtx = context.applicationContext

        val likedSnap: List<String>
        val skippedSnap: List<String>
        val consecSnap: Int
        synchronized(this) {
            if (wasSkipped) {
                if (skippedInSession.size >= MAX_SESSION_MEMORY) skippedInSession.removeFirst()
                skippedInSession.addLast(trackId)
                consecutiveSkips++
            } else if (wasCompleted) {
                if (likedInSession.size >= MAX_SESSION_MEMORY) likedInSession.removeFirst()
                likedInSession.addLast(trackId)
                consecutiveSkips = 0
            }
            likedSnap = likedInSession.toList()
            skippedSnap = skippedInSession.toList()
            consecSnap = consecutiveSkips
        }

        val isMyMix = contextSource == "Мой микс"
        mainHandler.post {
            val total = player.mediaItemCount
            val curIdx = player.currentMediaItemIndex
            if (curIdx < 0 || curIdx + 1 >= total) return@post

            val features = AudioFeatureCache.getAll(appCtx)

            if (!isMyMix) {
                if (wasSkipped && player.shuffleModeEnabled) {
                    ShuffleUtils.reactToSkipInActiveQueue(
                        player = player,
                        skippedTrackId = trackId,
                        skippedArtist = artist,
                        skippedAlbum = album.orEmpty(),
                        audioFeatures = features
                    )
                }
                return@post
            }

            // Snapshot upcoming window for server-side pgvector/tag steering
            val endIdx = minOf(total, curIdx + 1 + STEER_WINDOW)
            val anchorId = player.getMediaItemAt(curIdx).mediaId
            val upcomingItems = ArrayList<MediaItem>(endIdx - (curIdx + 1))
            val upcomingIds = ArrayList<String>(endIdx - (curIdx + 1))
            for (i in (curIdx + 1) until endIdx) {
                val item = player.getMediaItemAt(i)
                upcomingItems.add(item)
                upcomingIds.add(item.mediaId)
            }
            if (upcomingIds.size <= 2) return@post

            scope.launch {
                try {
                    val resp = NetworkClient.getApi(appCtx).steerSmartMix(
                        MixSteerRequest(
                            currentTrackId = anchorId,
                            upcomingTrackIds = upcomingIds,
                            likedInSession = likedSnap,
                            skippedInSession = skippedSnap,
                            consecutiveSkips = consecSnap
                        )
                    ).execute()

                    val body = resp.body()
                    if (resp.isSuccessful && body != null && body.steered && body.reorderedUpcomingIds.size == upcomingItems.size) {
                        val byId = upcomingItems.associateBy { it.mediaId }
                        val reordered = body.reorderedUpcomingIds.mapNotNull { byId[it] }
                        if (reordered.size == upcomingItems.size) {
                            withContext(Dispatchers.Main) {
                                spliceReorderedWindow(player, anchorId, upcomingIds, reordered, body.strategy)
                            }
                            return@launch
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Server mix steer skipped (offline fallback): ${e.message}")
                }

                if (wasSkipped) {
                    withContext(Dispatchers.Main) {
                        ShuffleUtils.reactToSkipInActiveQueue(
                            player = player,
                            skippedTrackId = trackId,
                            skippedArtist = artist,
                            skippedAlbum = album.orEmpty(),
                            audioFeatures = features
                        )
                    }
                }
            }
        }
    }

    private fun spliceReorderedWindow(
        player: Player,
        anchorId: String,
        originalIds: List<String>,
        reorderedItems: List<MediaItem>,
        strategy: String
    ) {
        val curIdx = player.currentMediaItemIndex
        val total = player.mediaItemCount
        if (curIdx < 0 || curIdx >= total) return
        if (player.getMediaItemAt(curIdx).mediaId != anchorId) return

        val endIdx = curIdx + 1 + originalIds.size
        if (endIdx > total) return
        for (k in originalIds.indices) {
            if (player.getMediaItemAt(curIdx + 1 + k).mediaId != originalIds[k]) {
                return
            }
        }

        try {
            player.removeMediaItems(curIdx + 1, endIdx)
            player.addMediaItems(curIdx + 1, reorderedItems)
            Log.i(TAG, "Steered next ${reorderedItems.size} tracks ($strategy)")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to splice steered window: ${e.message}")
        }
    }
}
