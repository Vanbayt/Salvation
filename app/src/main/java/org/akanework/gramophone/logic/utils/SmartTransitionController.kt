package org.akanework.gramophone.logic.utils

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.preference.PreferenceManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dual-Deck Equal-Power Smart Crossfade & Pitch-Preserved BPM Auto-Mix Controller.
 *
 * - Keeps `crossfadeDeck` secondary ExoPlayer created lazily with `handleAudioFocus = false`
 *   so it never steals focus from the main player.
 * - Uses equal-power cosine/sine crossfade curves (`cos(t*PI/2)` / `sin(t*PI/2)`).
 * - Matches BPM within ±6% (checking 1x, 2x, 0.5x tempo ratios) with pitch locked at 1.0f
 *   and eases the main deck smoothly back to 1.0x over 2.5s after handoff.
 * - Preserves gapless playback automatically for consecutive tracks from the same album.
 */
class SmartTransitionController(
    private val context: Context,
    private val mainPlayer: ExoPlayer,
    private val mediaSourceFactory: MediaSource.Factory,
    private val rmsDbfsProvider: () -> Float = { 0f }
) {
    companion object {
        private const val TAG = "SmartTransition"
        private const val POLL_INTERVAL_MS = 150L
        private const val FADE_TICK_MS = 40L
        private const val PREBUFFER_LEAD_MS = 6500L
        private const val OUTRO_SCAN_WINDOW_MS = 22_000L
        private const val OUTRO_MIN_TRACK_DURATION_MS = 45_000L
        private const val OUTRO_RMS_THRESHOLD_DB = -26.0f
        private const val OUTRO_RMS_RESET_DB = -23.5f
        private const val OUTRO_HOLD_MS = 1_000L
        private const val TEMPO_RAMP_DURATION_MS = 2500L
        private const val FALLBACK_FADEOUT_MS = 1500L
        private const val FALLBACK_FADEIN_MS = 700L
        const val PREF_CROSSFADE_SEC = "crossfade_duration_sec"
        const val PREF_AUTOMIX_BPM = "automix_bpm_match"
        const val DEFAULT_CROSSFADE_SEC = 4
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    private var crossfadeDeck: ExoPlayer? = null
    private var preparedMediaId: String? = null
    private var preparedTargetIndex: Int = C.INDEX_UNSET
    private var matchedSpeed: Float = 1.0f

    private var isMonitoring = false
    private var isCrossfading = false
    private var isFallbackFadingOut = false
    private var isFallbackFadingIn = false
    private var isTempoRamping = false
    private var transitionStartMs = 0L
    private var transitionDurationMs = 0L
    private var fadeInStartMs = 0L
    private var tempoRampStartMs = 0L
    private var tempoRampFromSpeed = 1.0f
    private var crossfadeTargetIndex = C.INDEX_UNSET
    private var crossfadeNextGainDb: Float? = null
    private var suppressingInternalSeek = false
    private var lowRmsSinceMs = 0L

    private val monitorRunnable = object : Runnable {
        override fun run() {
            if (!isMonitoring) return
            poll()
            if (isMonitoring) {
                mainHandler.postDelayed(this, POLL_INTERVAL_MS)
            }
        }
    }

    private val fadeRunnable = object : Runnable {
        override fun run() {
            if (isCrossfading) {
                tickDualDeckFade()
            } else if (isFallbackFadingOut) {
                tickFallbackFadeOut()
            } else if (isFallbackFadingIn) {
                tickFallbackFadeIn()
            }
        }
    }

    private val tempoRampRunnable = object : Runnable {
        override fun run() {
            if (!isTempoRamping) return
            val elapsed = System.currentTimeMillis() - tempoRampStartMs
            val t = (elapsed.toFloat() / TEMPO_RAMP_DURATION_MS).coerceIn(0f, 1f)
            val eased = t * t * (3f - 2f * t) // smoothstep
            val speed = tempoRampFromSpeed + (1.0f - tempoRampFromSpeed) * eased
            if (t >= 1f || abs(speed - 1.0f) < 0.002f) {
                mainPlayer.playbackParameters = PlaybackParameters.DEFAULT
                isTempoRamping = false
            } else {
                mainPlayer.playbackParameters = PlaybackParameters(speed, 1.0f)
                mainHandler.postDelayed(this, FADE_TICK_MS)
            }
        }
    }

    private fun getCrossfadeSec(): Int {
        return prefs.getInt(PREF_CROSSFADE_SEC, DEFAULT_CROSSFADE_SEC).coerceIn(0, 12)
    }

    private fun isAutoMixBpmEnabled(): Boolean {
        return prefs.getBoolean(PREF_AUTOMIX_BPM, true)
    }

    private fun ensureDeck(): ExoPlayer {
        crossfadeDeck?.let { return it }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15000, 30000, 500, 1000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setEnableAudioTrackPlaybackParams(true)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        return ExoPlayer.Builder(context, renderersFactory, mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, /* handleAudioFocus = */ false)
            .build()
            .apply {
                volume = 0f
                playWhenReady = false
                repeatMode = Player.REPEAT_MODE_OFF
            }
            .also { crossfadeDeck = it }
    }

    private fun isSameAlbumGapless(current: MediaItem, next: MediaItem): Boolean {
        val curAlbum = current.mediaMetadata.albumTitle?.toString()?.trim().orEmpty()
        val nextAlbum = next.mediaMetadata.albumTitle?.toString()?.trim().orEmpty()
        if (curAlbum.isEmpty() || nextAlbum.isEmpty()) return false
        if (!curAlbum.equals(nextAlbum, ignoreCase = true)) return false
        val curArtist = current.mediaMetadata.artist?.toString()?.trim().orEmpty()
        val nextArtist = next.mediaMetadata.artist?.toString()?.trim().orEmpty()
        return curArtist.isEmpty() || nextArtist.isEmpty() || curArtist.equals(nextArtist, ignoreCase = true)
    }

    private fun resolveTrackBpm(item: MediaItem): Double {
        val fromExtras = item.mediaMetadata.extras?.getDouble("BPM", 0.0) ?: 0.0
        if (fromExtras > 40.0 && fromExtras != 120.0) return fromExtras
        val cached = AudioFeatureCache.get(context, item.mediaId)?.bpm ?: 0.0
        return if (cached > 40.0 && cached != 120.0) cached else 0.0
    }

    private fun computeBpmMatchSpeed(curItem: MediaItem, nextItem: MediaItem): Float {
        if (!isAutoMixBpmEnabled()) return 1.0f
        val curBpm = resolveTrackBpm(curItem)
        val nextBpm = resolveTrackBpm(nextItem)
        if (curBpm <= 40.0 || nextBpm <= 40.0) return 1.0f

        var bestRatio = 1.0
        var bestDist = Double.MAX_VALUE
        for (mult in doubleArrayOf(1.0, 2.0, 0.5)) {
            val target = curBpm * mult
            val ratio = target / nextBpm
            val dist = abs(ratio - 1.0)
            if (dist < bestDist) {
                bestDist = dist
                bestRatio = ratio
            }
        }
        return if (bestRatio in 0.94..1.06) bestRatio.toFloat() else 1.0f
    }

    private fun poll() {
        if (isCrossfading || isFallbackFadingOut) return
        val crossfadeSec = getCrossfadeSec()
        if (crossfadeSec <= 0 || !mainPlayer.isPlaying) {
            releasePreparedDeck()
            return
        }
        if (mainPlayer.repeatMode == Player.REPEAT_MODE_ONE) return
        val nextIndex = mainPlayer.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) {
            releasePreparedDeck()
            return
        }
        val durationMs = mainPlayer.duration
        if (durationMs == C.TIME_UNSET || durationMs <= 0L) return
        val crossfadeMs = crossfadeSec * 1000L
        if (durationMs <= (crossfadeMs * 2.5).toLong()) return

        val remainingMs = durationMs - mainPlayer.currentPosition
        if (remainingMs <= 0L) return

        val curItem = mainPlayer.currentMediaItem ?: return
        val nextItem = mainPlayer.getMediaItemAt(nextIndex)

        // Preserve album flow cleanly with gapless playback.
        if (isSameAlbumGapless(curItem, nextItem)) {
            releasePreparedDeck()
            return
        }

        // Pre-buffer phase (earlier when smart outro scanning is active)
        val prebufferWindowMs =
            (if (durationMs >= OUTRO_MIN_TRACK_DURATION_MS) OUTRO_SCAN_WINDOW_MS else crossfadeMs) + PREBUFFER_LEAD_MS
        if (remainingMs <= prebufferWindowMs) {
            if (preparedMediaId != nextItem.mediaId || preparedTargetIndex != nextIndex) {
                prepareDeck(curItem, nextItem, nextIndex)
            }
        }

        // Smart real-time outro detection: start crossfade early when trailing fade-out drops below -26 dBFS for 1s
        if (durationMs >= OUTRO_MIN_TRACK_DURATION_MS && remainingMs in (crossfadeMs + 1)..OUTRO_SCAN_WINDOW_MS) {
            val rmsDb = rmsDbfsProvider()
            if (rmsDb in -95f..OUTRO_RMS_THRESHOLD_DB) {
                val now = System.currentTimeMillis()
                if (lowRmsSinceMs == 0L) {
                    lowRmsSinceMs = now
                } else if (now - lowRmsSinceMs >= OUTRO_HOLD_MS) {
                    val deck = crossfadeDeck
                    if (deck != null &&
                        preparedMediaId == nextItem.mediaId &&
                        deck.playbackState == Player.STATE_READY
                    ) {
                        PlaybackLogger.log(
                            TAG,
                            "Smart outro detected (rms=${"%.1f".format(rmsDb)} dBFS, remaining=${remainingMs}ms)"
                        )
                        startDualDeckFade(deck, nextIndex, remainingMs.coerceAtMost(crossfadeMs))
                        return
                    }
                }
            } else if (rmsDb > OUTRO_RMS_RESET_DB || rmsDb <= -95f) {
                lowRmsSinceMs = 0L
            }
        } else if (remainingMs > OUTRO_SCAN_WINDOW_MS) {
            lowRmsSinceMs = 0L
        }

        // Active overlap phase
        if (remainingMs <= crossfadeMs) {
            val deck = crossfadeDeck
            if (deck != null &&
                preparedMediaId == nextItem.mediaId &&
                deck.playbackState == Player.STATE_READY
            ) {
                startDualDeckFade(deck, nextIndex, remainingMs.coerceAtMost(crossfadeMs))
            } else if (remainingMs <= FALLBACK_FADEOUT_MS) {
                startFallbackFadeOut(remainingMs.coerceAtLeast(300L))
            }
        }
    }

    private fun prepareDeck(curItem: MediaItem, nextItem: MediaItem, nextIndex: Int) {
        try {
            val deck = ensureDeck()
            matchedSpeed = computeBpmMatchSpeed(curItem, nextItem)
            deck.stop()
            deck.volume = 0f
            deck.playWhenReady = false
            deck.playbackParameters = if (abs(matchedSpeed - 1.0f) > 0.005f) {
                PlaybackParameters(matchedSpeed, 1.0f)
            } else {
                PlaybackParameters.DEFAULT
            }
            deck.setMediaItem(nextItem)
            deck.prepare()
            preparedMediaId = nextItem.mediaId
            preparedTargetIndex = nextIndex
            PlaybackLogger.log(
                TAG,
                "Prepared deck for '${nextItem.mediaMetadata.title}' (speed=${"%.3f".format(matchedSpeed)})"
            )
        } catch (t: Throwable) {
            PlaybackLogger.log(TAG, "Deck prepare failed: ${t.message}")
            releasePreparedDeck()
        }
    }

    private fun startDualDeckFade(deck: ExoPlayer, nextIndex: Int, durationMs: Long) {
        lowRmsSinceMs = 0L
        isCrossfading = true
        transitionStartMs = System.currentTimeMillis()
        transitionDurationMs = durationMs.coerceAtLeast(600L)
        crossfadeTargetIndex = nextIndex
        crossfadeNextGainDb = deck.currentMediaItem?.mediaMetadata?.extras?.getFloat("replay_gain")
        deck.volume = 0f
        deck.play()
        PlaybackLogger.log(
            TAG,
            "Dual-deck equal-power crossfade started (${transitionDurationMs}ms, speed=${"%.3f".format(matchedSpeed)})"
        )
        mainHandler.removeCallbacks(fadeRunnable)
        mainHandler.post(fadeRunnable)
    }

    private fun tickDualDeckFade() {
        val deck = crossfadeDeck
        if (!isCrossfading || deck == null) {
            cancelActiveTransition("deck_lost")
            return
        }
        val elapsed = System.currentTimeMillis() - transitionStartMs
        val t = (elapsed.toFloat() / transitionDurationMs).coerceIn(0f, 1f)
        val mainRemaining = if (mainPlayer.duration > 0) mainPlayer.duration - mainPlayer.currentPosition else Long.MAX_VALUE

        val angle = t * (PI / 2.0)
        val outVol = cos(angle).toFloat().coerceIn(0f, 1f)
        val inVol = sin(angle).toFloat().coerceIn(0f, 1f)
        mainPlayer.volume = outVol
        deck.volume = inVol

        if (t >= 1f || mainRemaining <= 120L) {
            finishDualDeckHandoff(deck)
            return
        }
        mainHandler.postDelayed(fadeRunnable, FADE_TICK_MS)
    }

    private fun finishDualDeckHandoff(deck: ExoPlayer) {
        val targetIndex = crossfadeTargetIndex
        val deckPosMs = deck.currentPosition.coerceAtLeast(0L)
        val handoffSpeed = matchedSpeed

        isCrossfading = false
        mainHandler.removeCallbacks(fadeRunnable)

        if (targetIndex != C.INDEX_UNSET && targetIndex < mainPlayer.mediaItemCount) {
            suppressingInternalSeek = true
            try {
                if (abs(handoffSpeed - 1.0f) > 0.005f) {
                    mainPlayer.playbackParameters = PlaybackParameters(handoffSpeed, 1.0f)
                }
                mainPlayer.seekTo(targetIndex, deckPosMs)
                mainPlayer.volume = 1f
                if (abs(handoffSpeed - 1.0f) > 0.005f) {
                    startTempoRampToNormal(handoffSpeed)
                }
            } finally {
                mainHandler.post { suppressingInternalSeek = false }
            }
        } else {
            mainPlayer.volume = 1f
        }

        stopAndResetDeck()
        PlaybackLogger.log(TAG, "Dual-deck handoff complete at pos=${deckPosMs}ms")
    }

    private fun startTempoRampToNormal(fromSpeed: Float) {
        isTempoRamping = true
        tempoRampFromSpeed = fromSpeed
        tempoRampStartMs = System.currentTimeMillis()
        mainHandler.removeCallbacks(tempoRampRunnable)
        mainHandler.postDelayed(tempoRampRunnable, FADE_TICK_MS)
    }

    private fun startFallbackFadeOut(durationMs: Long) {
        isFallbackFadingOut = true
        transitionStartMs = System.currentTimeMillis()
        transitionDurationMs = durationMs.coerceAtLeast(300L)
        mainHandler.removeCallbacks(fadeRunnable)
        mainHandler.post(fadeRunnable)
    }

    private fun tickFallbackFadeOut() {
        if (!isFallbackFadingOut) return
        val elapsed = System.currentTimeMillis() - transitionStartMs
        val t = (elapsed.toFloat() / transitionDurationMs).coerceIn(0f, 1f)
        mainPlayer.volume = cos(t * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
        if (t >= 1f) {
            isFallbackFadingOut = false
            return
        }
        mainHandler.postDelayed(fadeRunnable, FADE_TICK_MS)
    }

    private fun startFallbackFadeIn() {
        isFallbackFadingIn = true
        fadeInStartMs = System.currentTimeMillis()
        mainPlayer.volume = 0f
        mainHandler.removeCallbacks(fadeRunnable)
        mainHandler.post(fadeRunnable)
    }

    private fun tickFallbackFadeIn() {
        if (!isFallbackFadingIn) return
        val elapsed = System.currentTimeMillis() - fadeInStartMs
        val t = (elapsed.toFloat() / FALLBACK_FADEIN_MS).coerceIn(0f, 1f)
        mainPlayer.volume = sin(t * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
        if (t >= 1f) {
            isFallbackFadingIn = false
            mainPlayer.volume = 1f
            return
        }
        mainHandler.postDelayed(fadeRunnable, FADE_TICK_MS)
    }

    private fun stopAndResetDeck() {
        crossfadeDeck?.let { deck ->
            try {
                deck.pause()
                deck.stop()
                deck.clearMediaItems()
                deck.volume = 0f
                deck.playbackParameters = PlaybackParameters.DEFAULT
            } catch (_: Throwable) {
            }
        }
        preparedMediaId = null
        preparedTargetIndex = C.INDEX_UNSET
        crossfadeTargetIndex = C.INDEX_UNSET
        crossfadeNextGainDb = null
        matchedSpeed = 1.0f
        lowRmsSinceMs = 0L
    }

    private fun releasePreparedDeck() {
        if (preparedMediaId != null) {
            stopAndResetDeck()
        }
    }

    fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying && getCrossfadeSec() > 0) {
            if (!isMonitoring) {
                isMonitoring = true
                mainHandler.postDelayed(monitorRunnable, POLL_INTERVAL_MS)
            }
        } else {
            isMonitoring = false
            mainHandler.removeCallbacks(monitorRunnable)
            if (isCrossfading || isFallbackFadingOut || isFallbackFadingIn) {
                cancelActiveTransition("paused")
            }
        }
    }

    fun onMediaItemTransition(reason: Int) {
        lowRmsSinceMs = 0L
        if (suppressingInternalSeek) return
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && isFallbackFadingOut) {
            isFallbackFadingOut = false
            mainHandler.removeCallbacks(fadeRunnable)
            startFallbackFadeIn()
            return
        }
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
        ) {
            cancelActiveTransition("manual_transition")
        }
    }

    fun onPositionDiscontinuity(reason: Int) {
        lowRmsSinceMs = 0L
        if (suppressingInternalSeek) return
        if (reason == Player.DISCONTINUITY_REASON_SEEK ||
            reason == Player.DISCONTINUITY_REASON_REMOVE
        ) {
            cancelActiveTransition("discontinuity_$reason")
        }
    }

    fun onPreferencesChanged() {
        if (getCrossfadeSec() <= 0) {
            isMonitoring = false
            mainHandler.removeCallbacks(monitorRunnable)
            cancelActiveTransition("disabled_in_prefs")
        } else if (mainPlayer.isPlaying && !isMonitoring) {
            isMonitoring = true
            mainHandler.postDelayed(monitorRunnable, POLL_INTERVAL_MS)
        }
    }

    fun cancelActiveTransition(reason: String) {
        val hadActive = isCrossfading || isFallbackFadingOut || isFallbackFadingIn || isTempoRamping
        isCrossfading = false
        isFallbackFadingOut = false
        isFallbackFadingIn = false
        isTempoRamping = false
        lowRmsSinceMs = 0L
        mainHandler.removeCallbacks(fadeRunnable)
        mainHandler.removeCallbacks(tempoRampRunnable)
        stopAndResetDeck()
        try {
            mainPlayer.volume = 1f
            if (hadActive) {
                mainPlayer.playbackParameters = PlaybackParameters.DEFAULT
            }
        } catch (_: Throwable) {
        }
        if (hadActive) {
            PlaybackLogger.log(TAG, "Cancelled active transition ($reason)")
        }
    }

    fun release() {
        isMonitoring = false
        mainHandler.removeCallbacks(monitorRunnable)
        cancelActiveTransition("release")
        crossfadeDeck?.let {
            try {
                it.release()
            } catch (_: Throwable) {
            }
        }
        crossfadeDeck = null
    }
}
