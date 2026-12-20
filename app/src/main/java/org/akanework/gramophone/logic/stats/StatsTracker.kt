package org.akanework.gramophone.logic.stats

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.akanework.gramophone.logic.api.AuthManager
import org.akanework.gramophone.logic.api.NetworkClient
import org.akanework.gramophone.logic.api.PlaybackEventRequest

/**
 * Энергоэффективный трекер воспроизведения с нулевой нагрузкой на батарею (Zero Polling).
 * Все метки времени считаются только в оперативной памяти (RAM), а запись в Room/SQLite
 * происходит строго по естественным событиям плеера (смена трека, пауза, закрытие сервиса).
 */
object StatsTracker {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var activeTrackId: String? = null
    private var activeTitle: String? = null
    private var activeArtist: String? = null
    private var activeAlbum: String? = null
    private var activeAlbumId: String? = null
    private var activeReleaseYear: Int? = null
    private var activeCoverUrl: String? = null
    private var activeDurationMs: Long = 0L
    private var activeContextSource: String? = null

    private var activeRewindCount: Int = 0
    private var activeRepeatCount: Int = 0
    private var currentSessionId: String? = null
    private var lastActiveTimeMs: Long = 0L

    private var sessionStartTimeMs: Long = 0L
    private var accumulatedListenedMs: Long = 0L
    private var isPlaying: Boolean = false

    private fun getOrUpdateSessionId(now: Long): String {
        val sid = currentSessionId
        if (sid == null || (now - lastActiveTimeMs > 15 * 60 * 1000L)) {
            val newSid = java.util.UUID.randomUUID().toString()
            currentSessionId = newSid
            lastActiveTimeMs = now
            return newSid
        }
        lastActiveTimeMs = now
        return sid
    }

    fun onRewind() {
        activeRewindCount++
    }

    internal fun getUserId(context: Context): String {
        val token = AuthManager.getToken(context)
        return if (!token.isNullOrBlank()) {
            // Используем хэш/подстроку токена или уникальный ID для изоляции пользователя
            "user_" + token.hashCode().toString()
        } else {
            "local_user"
        }
    }

    /**
     * Вызывается при переключении трека в ExoPlayer.
     */
    fun onMediaItemTransition(
        context: Context,
        newMediaItem: MediaItem?,
        currentlyPlaying: Boolean,
        isRepeat: Boolean = false
    ) {
        val isSameTrackRepeat = isRepeat || (newMediaItem != null && newMediaItem.mediaId == activeTrackId)
        if (isSameTrackRepeat) {
            activeRepeatCount++
        }

        // 1. Фиксируем предыдущий трек, если он был
        commitCurrentSession(context, isCompleted = false)

        if (!isSameTrackRepeat) {
            activeRepeatCount = 0
        }
        activeRewindCount = 0

        // 2. Инициализируем новый трек
        if (newMediaItem != null) {
            val meta = newMediaItem.mediaMetadata
            activeTrackId = newMediaItem.mediaId
            activeTitle = meta.title?.toString() ?: "Unknown Track"
            activeArtist = meta.artist?.toString() ?: "Unknown Artist"
            activeAlbum = meta.albumTitle?.toString()
            activeAlbumId = meta.extras?.getString("album_id")
                ?: meta.extras?.getLong(uk.akane.libphonograph.items.EXTRA_ALBUM_ID, -1L)?.let { if (it == -1L) null else it.toString() }

            activeReleaseYear = meta.releaseYear
                ?: meta.recordingYear
                ?: meta.extras?.getLong(uk.akane.libphonograph.items.EXTRA_ALBUM_YEAR, -1L)?.let { if (it == -1L) null else it.toInt() }
                ?: meta.extras?.getInt("release_year")?.let { if (it <= 0) null else it }
                ?: meta.extras?.getInt("year")?.let { if (it <= 0) null else it }

            val rawDur = meta.extras?.getLong("DURATION") ?: 0L
            activeDurationMs = if (rawDur in 1..99999) rawDur * 1000L else rawDur
            activeContextSource = meta.extras?.getString("PLAYING_FROM")

            accumulatedListenedMs = 0L
            isPlaying = currentlyPlaying
            if (currentlyPlaying) {
                sessionStartTimeMs = System.currentTimeMillis()
                lastActiveTimeMs = sessionStartTimeMs
            }
        } else {
            resetActiveTrack()
        }
    }

    /**
     * Вызывается при нажатии Play / Pause.
     */
    fun onPlayStateChanged(context: Context, playing: Boolean, currentMediaItem: MediaItem?) {
        val now = System.currentTimeMillis()

        if (isPlaying && !playing) {
            // Переход в паузу: накапливаем прослушанное время в RAM
            if (sessionStartTimeMs > 0) {
                val delta = (now - sessionStartTimeMs).coerceAtLeast(0L)
                accumulatedListenedMs += delta
                sessionStartTimeMs = 0L
            }
            isPlaying = false
        } else if (!isPlaying && playing) {
            // Возобновление воспроизведения
            if (activeTrackId == null && currentMediaItem != null) {
                onMediaItemTransition(context, currentMediaItem, true)
                return
            }
            sessionStartTimeMs = now
            lastActiveTimeMs = now
            isPlaying = true
        }
    }

    /**
     * Сброс текущей сессии в базу данных.
     */
    private fun commitCurrentSession(context: Context, isCompleted: Boolean) {
        val now = System.currentTimeMillis()
        if (isPlaying && sessionStartTimeMs > 0) {
            val delta = (now - sessionStartTimeMs).coerceAtLeast(0L)
            accumulatedListenedMs += delta
            sessionStartTimeMs = 0L
        }

        val trackId = activeTrackId
        val title = activeTitle
        val artist = activeArtist
        val listened = accumulatedListenedMs
        val completed = isCompleted || (activeDurationMs > 0 && listened >= (activeDurationMs * 0.85))
        val skippedAt = if (!completed && listened > 0) listened else null
        val sid = getOrUpdateSessionId(now)

        if (!trackId.isNullOrBlank() && !title.isNullOrBlank() && !artist.isNullOrBlank()) {
            if (listened in 1000L..25000L && !isCompleted) {
                org.akanework.gramophone.logic.recommendation.ContextManager.recordSkip()
            } else if (listened >= 30000L) {
                org.akanework.gramophone.logic.recommendation.ContextManager.resetSkips()
            }
            val wasSkipped = !completed && listened in 1000L..20000L
            org.akanework.gramophone.logic.utils.MixSessionSteerer.onSessionTrackEvent(
                context = context,
                trackId = trackId,
                artist = artist,
                album = activeAlbum,
                contextSource = activeContextSource,
                wasSkipped = wasSkipped,
                wasCompleted = completed
            )
        }

        // Логируем в базу только если трек играл более 5 секунд (отсекаем случайные миссклики)
        if (!trackId.isNullOrBlank() && !title.isNullOrBlank() && !artist.isNullOrBlank() && listened >= 5000L) {
            val event = PlaybackEvent(
                userId = getUserId(context),
                trackId = trackId,
                title = title,
                artist = artist,
                album = activeAlbum,
                albumId = activeAlbumId,
                releaseYear = activeReleaseYear,
                coverUrl = activeCoverUrl,
                durationMs = activeDurationMs,
                listenedMs = listened,
                timestamp = now,
                isCompleted = completed,
                contextSource = activeContextSource,
                repeatCount = activeRepeatCount,
                rewindCount = activeRewindCount,
                skippedAtMs = skippedAt,
                sessionId = sid,
                isSynced = false
            )

            val appContext = context.applicationContext
            scope.launch {
                val db = PlaybackStatsDatabase.getInstance(appContext)
                val insertedId = db.insertEvent(event)
                if (insertedId > 0) {
                    syncUnsyncedEvents(appContext)
                }
            }
        }

        accumulatedListenedMs = 0L
    }

    /**
     * Контрольная точка (Checkpoint): сохраняет уже прослушанное время в базу,
     * не останавливая и не сбрасывая активный трек.
     */
    fun checkpoint(context: Context) {
        val now = System.currentTimeMillis()
        if (isPlaying && sessionStartTimeMs > 0) {
            val delta = (now - sessionStartTimeMs).coerceAtLeast(0L)
            accumulatedListenedMs += delta
            sessionStartTimeMs = now // продолжаем отсчет дальше
        }

        val trackId = activeTrackId
        val title = activeTitle
        val artist = activeArtist
        val listened = accumulatedListenedMs
        val completed = activeDurationMs > 0 && listened >= (activeDurationMs * 0.85)
        val skippedAt = if (!completed && listened > 0) listened else null
        val sid = getOrUpdateSessionId(now)

        if (!trackId.isNullOrBlank() && !title.isNullOrBlank() && !artist.isNullOrBlank() && listened >= 5000L) {
            val event = PlaybackEvent(
                userId = getUserId(context),
                trackId = trackId,
                title = title,
                artist = artist,
                album = activeAlbum,
                albumId = activeAlbumId,
                releaseYear = activeReleaseYear,
                coverUrl = activeCoverUrl,
                durationMs = activeDurationMs,
                listenedMs = listened,
                timestamp = now,
                isCompleted = completed,
                contextSource = activeContextSource,
                repeatCount = activeRepeatCount,
                rewindCount = activeRewindCount,
                skippedAtMs = skippedAt,
                sessionId = sid,
                isSynced = false
            )

            accumulatedListenedMs = 0L

            val appContext = context.applicationContext
            scope.launch {
                val db = PlaybackStatsDatabase.getInstance(appContext)
                val insertedId = db.insertEvent(event)
                if (insertedId > 0) {
                    syncUnsyncedEvents(appContext)
                }
            }
        }
    }

    /**
     * Принудительный сброс при закрытии плеера/сервиса.
     */
    fun flush(context: Context) {
        commitCurrentSession(context, isCompleted = false)
        resetActiveTrack()
    }

    private fun resetActiveTrack() {
        activeTrackId = null
        activeTitle = null
        activeArtist = null
        activeAlbum = null
        activeAlbumId = null
        activeReleaseYear = null
        activeCoverUrl = null
        activeDurationMs = 0L
        activeContextSource = null
        activeRewindCount = 0
        activeRepeatCount = 0
        sessionStartTimeMs = 0L
        accumulatedListenedMs = 0L
        isPlaying = false
    }

    /**
     * Фоновая синхронизация пачек неотправленных событий с бэкендом.
     */
    private fun syncUnsyncedEvents(context: Context) {
        val db = PlaybackStatsDatabase.getInstance(context)
        val unsynced = db.getUnsyncedEvents(50)
        if (unsynced.isEmpty()) return

        val dtoList = unsynced.map {
            PlaybackEventRequest(
                trackId = it.trackId,
                title = it.title,
                artist = it.artist,
                album = it.album,
                albumId = it.albumId,
                releaseYear = it.releaseYear,
                coverUrl = it.coverUrl,
                durationMs = it.durationMs,
                listenedMs = it.listenedMs,
                timestamp = it.timestamp,
                isCompleted = it.isCompleted,
                contextSource = it.contextSource,
                repeatCount = it.repeatCount,
                rewindCount = it.rewindCount,
                skippedAtMs = it.skippedAtMs,
                sessionId = it.sessionId
            )
        }

        try {
            val api = NetworkClient.getApi(context)
            val response = api.sendStatsEvents(dtoList).execute()
            if (response.isSuccessful) {
                db.markEventsSynced(unsynced.map { it.id })
            }
        } catch (_: Exception) {
            // Оффлайн - события останутся в локальной базе и синхронизируются позже
        }
    }
}
