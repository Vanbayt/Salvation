package org.akanework.gramophone.logic.offline

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.api.AuthManager
import org.akanework.gramophone.logic.api.NetworkClient
import org.akanework.gramophone.logic.api.Track
import org.akanework.gramophone.logic.utils.CoverUtils
import org.akanework.gramophone.logic.utils.PlaybackLogger
import org.akanework.gramophone.ui.MainActivity
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class DownloadSessionState {
    IDLE, DOWNLOADING, PAUSED, COMPLETED, CANCELLED
}

enum class TrackDownloadState {
    IDLE, QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED
}

data class LibraryDownloadStatus(
    val state: DownloadSessionState = DownloadSessionState.IDLE,
    val totalTracks: Int = 0,
    val downloadedTracks: Int = 0,
    val failedTracks: Int = 0,
    val percent: Float = 0f,
    val isDownloading: Boolean = false,
    val isPaused: Boolean = false,
    val isComplete: Boolean = false,
    val estimatedSecondsRemaining: Int = -1,
    val tracksPerMinute: Float = 0f,
    val totalBytesDownloaded: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val currentTrackTitle: String? = null,
    val currentTrackArtist: String? = null
)

object OfflineDownloadManager {

    private const val TAG = "OfflineDownloadManager"
    private const val BACKEND_BASE_URL = "http://185.196.41.31"
    private const val CHANNEL_ID = "salvation_offline_downloads"
    private const val CHANNEL_NAME = "Оффлайн загрузки"
    private const val NOTIFY_ID = 8844
    private const val PARALLEL_DOWNLOADS = 2
    private const val PACING_DELAY_MS = 350L

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var downloadJob: Job? = null
    private val pausedFlow = MutableStateFlow(false)

    private val _libraryStatus = MutableStateFlow(LibraryDownloadStatus())
    val libraryStatus: StateFlow<LibraryDownloadStatus> = _libraryStatus.asStateFlow()

    private val _libraryTracks = MutableStateFlow<List<Track>>(emptyList())
    val libraryTracks: StateFlow<List<Track>> = _libraryTracks.asStateFlow()

    private val _trackStates = MutableStateFlow<Map<String, TrackDownloadState>>(emptyMap())
    val trackStates: StateFlow<Map<String, TrackDownloadState>> = _trackStates.asStateFlow()

    private val _trackProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val trackProgress: StateFlow<Map<String, Float>> = _trackProgress.asStateFlow()

    private val trackStatesMap = ConcurrentHashMap<String, TrackDownloadState>()
    private val trackProgressMap = ConcurrentHashMap<String, Float>()
    private val trackLookupMap = ConcurrentHashMap<String, Track>()

    private val sessionBytesDownloaded = AtomicLong(0L)
    private val activeAppContext = AtomicReferenceHolder()

    private class AtomicReferenceHolder {
        @Volatile
        var context: Context? = null
    }

    private val downloadHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
        .build()

    private val resumedActivitiesCount = AtomicInteger(0)

    fun init(context: Context) {
        val appCtx = context.applicationContext
        activeAppContext.context = appCtx
        OfflineStateManager.init(appCtx)
        createNotificationChannel(appCtx)
        refreshStorageStats(appCtx)

        val app = appCtx as? Application
        app?.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                resumedActivitiesCount.incrementAndGet()
            }

            override fun onActivityPaused(activity: Activity) {
                resumedActivitiesCount.decrementAndGet()
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Прогресс скачивания треков для оффлайн прослушивания"
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.createNotificationChannel(channel)
        }
    }

    private fun isAppInForeground(): Boolean = resumedActivitiesCount.get() > 0

    fun isDownloading(): Boolean = _libraryStatus.value.isDownloading

    fun refreshStorageStats(context: Context) {
        scope.launch {
            val db = OfflineMusicDatabase.getInstance(context)
            val records = db.getAllDownloadedTracks()
            val totalBytes = records.sumOf { it.fileSize }
            val current = _libraryStatus.value
            if (!current.isDownloading && !current.isPaused) {
                val totalKnown = maxOf(current.totalTracks, _libraryTracks.value.size, records.size)
                _libraryStatus.value = current.copy(
                    downloadedTracks = records.size,
                    totalTracks = totalKnown,
                    totalBytesDownloaded = totalBytes
                )
            } else {
                _libraryStatus.value = current.copy(totalBytesDownloaded = totalBytes)
            }
        }
    }

    fun downloadLibrary(context: Context) {
        val appCtx = context.applicationContext
        activeAppContext.context = appCtx

        if (_libraryStatus.value.isPaused) {
            resumeDownloads(appCtx)
            return
        }
        if (_libraryStatus.value.isDownloading) return

        pausedFlow.value = false
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val db = OfflineMusicDatabase.getInstance(appCtx)
            val allTracks = fetchFullLibrary(appCtx)

            if (allTracks.isEmpty()) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(appCtx, "Медиатека пуста или нет сети", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            _libraryTracks.value = allTracks
            allTracks.forEach { trackLookupMap[it.id] = it }

            val pendingTracks = allTracks.filter { !db.isTrackDownloaded(it.id) }
            runBatch(appCtx, allTracks, pendingTracks, db)
        }
    }

    fun pauseDownloads(context: Context? = null) {
        val appCtx = (context ?: activeAppContext.context)?.applicationContext
        if (!_libraryStatus.value.isDownloading) return
        pausedFlow.value = true

        trackStatesMap.entries.forEach { entry ->
            if (entry.value == TrackDownloadState.DOWNLOADING) {
                trackStatesMap[entry.key] = TrackDownloadState.PAUSED
            }
        }
        _trackStates.value = trackStatesMap.toMap()

        val cur = _libraryStatus.value
        _libraryStatus.value = cur.copy(
            state = DownloadSessionState.PAUSED,
            isDownloading = false,
            isPaused = true,
            speedBytesPerSec = 0L
        )
        if (appCtx != null) {
            updateNotification(appCtx, cur.downloadedTracks, cur.totalTracks, -1, isPaused = true)
        }
    }

    fun resumeDownloads(context: Context) {
        val appCtx = context.applicationContext
        activeAppContext.context = appCtx

        if (pausedFlow.value && downloadJob?.isActive == true) {
            pausedFlow.value = false
            trackStatesMap.entries.forEach { entry ->
                if (entry.value == TrackDownloadState.PAUSED) {
                    trackStatesMap[entry.key] = TrackDownloadState.DOWNLOADING
                }
            }
            _trackStates.value = trackStatesMap.toMap()

            val cur = _libraryStatus.value
            _libraryStatus.value = cur.copy(
                state = DownloadSessionState.DOWNLOADING,
                isDownloading = true,
                isPaused = false
            )
            updateNotification(appCtx, cur.downloadedTracks, cur.totalTracks, cur.estimatedSecondsRemaining, isPaused = false)
            return
        }

        downloadLibrary(appCtx)
    }

    fun cancelDownloads(context: Context) {
        val appCtx = context.applicationContext
        pausedFlow.value = false
        downloadJob?.cancel()
        downloadJob = null

        scope.launch {
            cleanupTempFiles(appCtx)
            val db = OfflineMusicDatabase.getInstance(appCtx)
            val records = db.getAllDownloadedTracks()
            val downloadedIds = records.map { it.trackId }.toSet()

            trackStatesMap.entries.forEach { entry ->
                trackStatesMap[entry.key] = if (downloadedIds.contains(entry.key)) {
                    TrackDownloadState.COMPLETED
                } else {
                    TrackDownloadState.IDLE
                }
            }
            trackProgressMap.clear()
            _trackStates.value = trackStatesMap.toMap()
            _trackProgress.value = emptyMap()

            val total = _libraryTracks.value.size
            val done = records.size
            val percent = if (total > 0) (done.toFloat() / total.toFloat()) * 100f else 0f
            _libraryStatus.value = LibraryDownloadStatus(
                state = DownloadSessionState.CANCELLED,
                totalTracks = total,
                downloadedTracks = done,
                failedTracks = 0,
                percent = percent.coerceIn(0f, 100f),
                isDownloading = false,
                isPaused = false,
                isComplete = total > 0 && done >= total,
                estimatedSecondsRemaining = -1,
                tracksPerMinute = 0f,
                totalBytesDownloaded = records.sumOf { it.fileSize }
            )
            dismissNotification(appCtx)
        }
    }

    fun retryFailedDownloads(context: Context) {
        val appCtx = context.applicationContext
        activeAppContext.context = appCtx
        if (_libraryStatus.value.isDownloading || _libraryStatus.value.isPaused) return

        val failedIds = trackStatesMap.filterValues { it == TrackDownloadState.FAILED }.keys
        val allTracks = _libraryTracks.value
        val toRetry = allTracks.filter { it.id in failedIds }
        if (toRetry.isEmpty()) {
            downloadLibrary(appCtx)
            return
        }

        pausedFlow.value = false
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val db = OfflineMusicDatabase.getInstance(appCtx)
            runBatch(appCtx, allTracks, toRetry, db)
        }
    }

    fun retrySingleTrack(context: Context, track: Track) {
        val appCtx = context.applicationContext
        scope.launch {
            trackLookupMap[track.id] = track
            trackStatesMap[track.id] = TrackDownloadState.DOWNLOADING
            trackProgressMap[track.id] = 0f
            _trackStates.value = trackStatesMap.toMap()
            _trackProgress.value = trackProgressMap.toMap()

            val ok = downloadSingleTrack(appCtx, track)
            trackStatesMap[track.id] = if (ok) TrackDownloadState.COMPLETED else TrackDownloadState.FAILED
            trackProgressMap.remove(track.id)
            _trackStates.value = trackStatesMap.toMap()
            _trackProgress.value = trackProgressMap.toMap()

            val db = OfflineMusicDatabase.getInstance(appCtx)
            val records = db.getAllDownloadedTracks()
            val cur = _libraryStatus.value
            val failed = trackStatesMap.values.count { it == TrackDownloadState.FAILED }
            val total = maxOf(cur.totalTracks, _libraryTracks.value.size, records.size)
            val percent = if (total > 0) (records.size.toFloat() / total.toFloat()) * 100f else 0f
            _libraryStatus.value = cur.copy(
                downloadedTracks = records.size,
                failedTracks = failed,
                totalTracks = total,
                percent = percent.coerceIn(0f, 100f),
                isComplete = total > 0 && records.size >= total,
                state = if (total > 0 && records.size >= total) DownloadSessionState.COMPLETED else cur.state,
                totalBytesDownloaded = records.sumOf { it.fileSize }
            )
        }
    }

    fun deleteSingleTrack(context: Context, trackId: String) {
        val appCtx = context.applicationContext
        scope.launch {
            val db = OfflineMusicDatabase.getInstance(appCtx)
            db.removeTrack(trackId)
            OfflineStateManager.markRemoved(trackId)
            trackStatesMap[trackId] = TrackDownloadState.IDLE
            trackProgressMap.remove(trackId)
            _trackStates.value = trackStatesMap.toMap()
            _trackProgress.value = trackProgressMap.toMap()

            val records = db.getAllDownloadedTracks()
            val cur = _libraryStatus.value
            val total = maxOf(cur.totalTracks, _libraryTracks.value.size)
            val done = records.size
            val percent = if (total > 0) (done.toFloat() / total.toFloat()) * 100f else 0f
            _libraryStatus.value = cur.copy(
                downloadedTracks = done,
                percent = percent.coerceIn(0f, 100f),
                isComplete = total > 0 && done >= total && !cur.isDownloading,
                state = if (cur.isDownloading || cur.isPaused) cur.state else DownloadSessionState.IDLE,
                totalBytesDownloaded = records.sumOf { it.fileSize }
            )
        }
    }

    private suspend fun runBatch(
        appCtx: Context,
        allTracks: List<Track>,
        pendingTracks: List<Track>,
        db: OfflineMusicDatabase
    ) {
        val recordsSnapshot = db.getAllDownloadedTracks()
        val initialBytes = recordsSnapshot.sumOf { it.fileSize }
        val alreadyDownloadedIds = recordsSnapshot.map { it.trackId }.toSet()
        val alreadyDownloaded = allTracks.count { it.id in alreadyDownloadedIds }

        if (pendingTracks.isEmpty()) {
            allTracks.forEach { trackStatesMap[it.id] = TrackDownloadState.COMPLETED }
            _trackStates.value = trackStatesMap.toMap()
            _libraryStatus.value = LibraryDownloadStatus(
                state = DownloadSessionState.COMPLETED,
                totalTracks = allTracks.size,
                downloadedTracks = allTracks.size,
                failedTracks = 0,
                percent = 100f,
                isDownloading = false,
                isPaused = false,
                isComplete = true,
                estimatedSecondsRemaining = 0,
                tracksPerMinute = 0f,
                totalBytesDownloaded = initialBytes
            )
            withContext(Dispatchers.Main) {
                Toast.makeText(appCtx, "Вся медиатека уже скачана на устройство", Toast.LENGTH_SHORT).show()
            }
            return
        }

        allTracks.forEach { track ->
            trackStatesMap[track.id] = if (track.id in alreadyDownloadedIds) {
                TrackDownloadState.COMPLETED
            } else {
                TrackDownloadState.QUEUED
            }
        }
        trackProgressMap.clear()
        _trackStates.value = trackStatesMap.toMap()
        _trackProgress.value = emptyMap()

        sessionBytesDownloaded.set(0L)
        val total = allTracks.size
        val completedCount = AtomicInteger(alreadyDownloaded)
        val failedCount = AtomicInteger(0)
        val startTimeMs = System.currentTimeMillis()
        var currentTitle: String? = null
        var currentArtist: String? = null

        fun updateProgress() {
            if (pausedFlow.value) return
            val done = completedCount.get()
            val failed = failedCount.get()
            val percent = if (total > 0) (done.toFloat() / total.toFloat()) * 100f else 0f
            val isComplete = done >= total
            val newlyDone = (done - alreadyDownloaded).coerceAtLeast(0)
            val elapsedSec = ((System.currentTimeMillis() - startTimeMs) / 1000.0).coerceAtLeast(0.1)
            val remaining = (total - done - failed).coerceAtLeast(0)

            val (etaSec, speedTpm) = if (newlyDone > 0 && elapsedSec > 1.0) {
                val tracksPerSec = newlyDone / elapsedSec
                val eta = if (tracksPerSec > 0.0) (remaining / tracksPerSec).toInt() else -1
                Pair(eta, (tracksPerSec * 60.0).toFloat())
            } else if (remaining > 0) {
                Pair((remaining * 2.5).toInt(), 24f)
            } else {
                Pair(0, 0f)
            }

            val bytesPerSec = if (elapsedSec > 0.5) (sessionBytesDownloaded.get() / elapsedSec).toLong() else 0L
            val currentBytesOnDisk = initialBytes + sessionBytesDownloaded.get()

            _libraryStatus.value = LibraryDownloadStatus(
                state = if (isComplete) DownloadSessionState.COMPLETED else DownloadSessionState.DOWNLOADING,
                totalTracks = total,
                downloadedTracks = done,
                failedTracks = failed,
                percent = percent.coerceIn(0f, 100f),
                isDownloading = !isComplete,
                isPaused = false,
                isComplete = isComplete,
                estimatedSecondsRemaining = if (isComplete) 0 else etaSec,
                tracksPerMinute = if (isComplete) 0f else speedTpm,
                totalBytesDownloaded = currentBytesOnDisk,
                speedBytesPerSec = bytesPerSec,
                currentTrackTitle = currentTitle,
                currentTrackArtist = currentArtist
            )
            _trackStates.value = trackStatesMap.toMap()
            _trackProgress.value = trackProgressMap.toMap()
            updateNotification(appCtx, done, total, etaSec, isPaused = false)
        }

        updateProgress()

        val semaphore = Semaphore(PARALLEL_DOWNLOADS)
        try {
            val jobs = pendingTracks.map { track ->
                scope.launch {
                    semaphore.withPermit {
                        waitIfPaused()
                        if (!currentCoroutineContext().isActive) return@withPermit

                        currentTitle = track.title
                        currentArtist = track.artist
                        trackStatesMap[track.id] = TrackDownloadState.DOWNLOADING
                        trackProgressMap[track.id] = 0f
                        updateProgress()

                        var ok = downloadSingleTrack(appCtx, track) { ratio ->
                            trackProgressMap[track.id] = ratio
                            _trackProgress.value = trackProgressMap.toMap()
                        }
                        if (!ok && pausedFlow.value) {
                            // Socket was interrupted around pause; wait for resume and retry cleanly once
                            waitIfPaused()
                            if (currentCoroutineContext().isActive) {
                                trackStatesMap[track.id] = TrackDownloadState.DOWNLOADING
                                ok = downloadSingleTrack(appCtx, track) { ratio ->
                                    trackProgressMap[track.id] = ratio
                                    _trackProgress.value = trackProgressMap.toMap()
                                }
                            }
                        }

                        trackProgressMap.remove(track.id)
                        if (ok) {
                            trackStatesMap[track.id] = TrackDownloadState.COMPLETED
                            completedCount.incrementAndGet()
                        } else {
                            trackStatesMap[track.id] = TrackDownloadState.FAILED
                            failedCount.incrementAndGet()
                        }
                        updateProgress()
                        delay(PACING_DELAY_MS)
                    }
                }
            }
            jobs.forEach { it.join() }

            val finalRecords = db.getAllDownloadedTracks()
            val finalDone = finalRecords.size
            val finalFailed = failedCount.get()
            val allComplete = total > 0 && finalDone >= total
            _libraryStatus.value = LibraryDownloadStatus(
                state = if (allComplete) DownloadSessionState.COMPLETED else DownloadSessionState.IDLE,
                totalTracks = total,
                downloadedTracks = finalDone,
                failedTracks = finalFailed,
                percent = if (total > 0) (finalDone.toFloat() / total.toFloat()) * 100f else 100f,
                isDownloading = false,
                isPaused = false,
                isComplete = allComplete,
                estimatedSecondsRemaining = 0,
                tracksPerMinute = 0f,
                totalBytesDownloaded = finalRecords.sumOf { it.fileSize },
                speedBytesPerSec = 0L
            )
            _trackStates.value = trackStatesMap.toMap()
            _trackProgress.value = emptyMap()
            dismissNotification(appCtx)

            withContext(Dispatchers.Main) {
                val msg = if (finalFailed > 0) {
                    "Скачано $finalDone из $total (ошибок: $finalFailed)"
                } else {
                    "Скачивание завершено: $finalDone из $total треков"
                }
                Toast.makeText(appCtx, msg, Toast.LENGTH_LONG).show()
            }
        } catch (ce: CancellationException) {
            cleanupTempFiles(appCtx)
            throw ce
        }
    }

    private suspend fun waitIfPaused() {
        if (pausedFlow.value) {
            pausedFlow.first { !it }
        }
    }

    private fun resolveFormatFromHeaders(
        contentTypeHeader: String?,
        codecHeader: String?,
        qualityHeader: String?
    ): Triple<String, String, Boolean> {
        val ct = contentTypeHeader?.lowercase().orEmpty()
        val codec = codecHeader?.lowercase().orEmpty()
        val quality = qualityHeader?.lowercase().orEmpty()

        return when {
            codec == "flac" || ct.contains("flac") || quality.contains("lossless") -> Triple("flac", "FLAC", true)
            ct.contains("webm") || codec == "opus" -> Triple("webm", "OPUS", false)
            ct.contains("mp4") || ct.contains("aac") || codec.contains("aac") || codec.contains("mp4a") -> Triple("m4a", "M4A", false)
            ct.contains("mpeg") || codec == "mp3" -> Triple("mp3", "MP3", false)
            else -> Triple("webm", "AUDIO", false)
        }
    }

    private suspend fun downloadSingleTrack(
        context: Context,
        track: Track,
        onProgress: ((Float) -> Unit)? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val baseDir = File(context.filesDir, "salvation_downloads")
        val audioDir = File(baseDir, "audio").apply { if (!exists()) mkdirs() }
        val coversDir = File(baseDir, "covers").apply { if (!exists()) mkdirs() }
        val db = OfflineMusicDatabase.getInstance(context)

        val tempAudioFile = File(audioDir, "${track.id}.tmp")
        if (tempAudioFile.exists()) tempAudioFile.delete()

        val streamUrl = "$BACKEND_BASE_URL/stream/${track.id}"
        val token = AuthManager.getToken(context)

        var ext = "webm"
        var formatLabel = "OPUS"
        var actualLossless = false
        var success = false

        try {
            for (attempt in 1..2) {
                if (!currentCoroutineContext().isActive) break
                waitIfPaused()

                val reqBuilder = Request.Builder().url(streamUrl).get()
                if (!token.isNullOrEmpty()) {
                    reqBuilder.header("Authorization", "Bearer $token")
                }

                try {
                    downloadHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (resp.code == 429 || resp.code == 502 || resp.code == 503) {
                            Log.w(TAG, "Backend HTTP ${resp.code} for track ${track.id}, backing off")
                            if (attempt == 1) {
                                delay(2000L)
                                return@use
                            }
                        }
                        if (!resp.isSuccessful) {
                            Log.w(TAG, "HTTP ${resp.code} downloading track ${track.id}")
                            return@use
                        }

                        val body = resp.body ?: return@use
                        val detected = resolveFormatFromHeaders(
                            resp.header("Content-Type"),
                            resp.header("X-Audio-Codec"),
                            resp.header("X-Audio-Quality")
                        )
                        ext = detected.first
                        formatLabel = detected.second
                        actualLossless = detected.third

                        val expectedLen = resp.header("Content-Length")?.toLongOrNull() ?: body.contentLength()
                        var bytesWritten = 0L

                        body.byteStream().use { input ->
                            FileOutputStream(tempAudioFile, false).use { output ->
                                val buffer = ByteArray(65536)
                                var lastNotifyBytes = 0L
                                while (currentCoroutineContext().isActive) {
                                    waitIfPaused()
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    output.write(buffer, 0, read)
                                    bytesWritten += read
                                    sessionBytesDownloaded.addAndGet(read.toLong())
                                    if (expectedLen > 0L && bytesWritten - lastNotifyBytes >= 131072L) {
                                        lastNotifyBytes = bytesWritten
                                        onProgress?.invoke((bytesWritten.toFloat() / expectedLen.toFloat()).coerceIn(0f, 1f))
                                    }
                                }
                                output.flush()
                            }
                        }

                        val complete = if (expectedLen > 0L) {
                            bytesWritten == expectedLen
                        } else {
                            bytesWritten > 50_000L
                        }
                        if (complete && tempAudioFile.exists() && tempAudioFile.length() > 50_000L) {
                            success = true
                        } else {
                            Log.w(TAG, "Incomplete download for track ${track.id}: written=$bytesWritten expected=$expectedLen")
                            tempAudioFile.delete()
                        }
                    }
                } catch (ce: CancellationException) {
                    tempAudioFile.delete()
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "Download error (attempt $attempt) for track ${track.id}: ${e.message}")
                    tempAudioFile.delete()
                }
                if (success) break
            }

            if (!success || !tempAudioFile.exists()) {
                tempAudioFile.delete()
                PlaybackLogger.log("DOWNLOAD_ERR", "Track ${track.id} (${track.title}) failed to download")
                return@withContext false
            }

            // Delete older files of any extension for this track before writing new format
            listOf("flac", "webm", "m4a", "mp3").forEach { oldExt ->
                val f = File(audioDir, "${track.id}.$oldExt")
                if (f.exists()) f.delete()
            }
            val audioFile = File(audioDir, "${track.id}.$ext")
            if (!tempAudioFile.renameTo(audioFile)) {
                tempAudioFile.copyTo(audioFile, overwrite = true)
                tempAudioFile.delete()
            }

            var localCoverPath: String? = null
            val resolvedCover = CoverUtils.resolveCoverUrl(track.cover)
            if (!resolvedCover.isNullOrBlank()) {
                val coverFile = File(coversDir, "${track.id}.jpg")
                try {
                    if (resolvedCover.startsWith("file://")) {
                        val srcFile = File(resolvedCover.removePrefix("file://"))
                        if (srcFile.exists() && srcFile.absolutePath != coverFile.absolutePath) {
                            srcFile.copyTo(coverFile, overwrite = true)
                        }
                        if (coverFile.exists()) localCoverPath = coverFile.absolutePath
                    } else {
                        val coverReq = Request.Builder().url(resolvedCover).build()
                        downloadHttpClient.newCall(coverReq).execute().use { resp ->
                            if (resp.isSuccessful) {
                                resp.body?.byteStream()?.use { input ->
                                    FileOutputStream(coverFile).use { output -> input.copyTo(output) }
                                }
                                if (coverFile.exists()) localCoverPath = coverFile.absolutePath
                            }
                        }
                    }
                } catch (_: Exception) {}
            }

            val record = OfflineTrackRecord(
                trackId = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.duration.toLong() * 1000L,
                filePath = audioFile.absolutePath,
                coverPath = localCoverPath,
                format = formatLabel,
                fileSize = audioFile.length(),
                downloadedAt = System.currentTimeMillis(),
                isLossless = actualLossless
            )
            db.insertTrack(record)
            OfflineStateManager.markDownloaded(track.id, formatLabel)
            PlaybackLogger.log("DOWNLOAD_DONE", "⚡ [OFFLINE_SAVED] Track ${track.id} (${track.title}) [$formatLabel, ${audioFile.length()}b]")
            return@withContext true
        } catch (ce: CancellationException) {
            tempAudioFile.delete()
            throw ce
        } catch (e: Exception) {
            tempAudioFile.delete()
            PlaybackLogger.log("DOWNLOAD_EXC", "Exception on track ${track.id}: ${e.message}")
            return@withContext false
        }
    }

    private fun cleanupTempFiles(context: Context) {
        try {
            val audioDir = File(File(context.filesDir, "salvation_downloads"), "audio")
            audioDir.listFiles { file -> file.name.endsWith(".tmp") }?.forEach { it.delete() }
        } catch (_: Exception) {}
    }

    private suspend fun fetchFullLibrary(context: Context): List<Track> = withContext(Dispatchers.IO) {
        return@withContext try {
            NetworkClient.fetchAllFavorites(context = context, query = null, sortMode = "newest")
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    private fun formatEtaText(seconds: Int): String {
        if (seconds <= 0) return ""
        val mins = seconds / 60
        val secs = seconds % 60
        return if (mins >= 60) {
            val hours = mins / 60
            val remMins = mins % 60
            " • ~$hours ч. $remMins мин."
        } else if (mins > 0) {
            " • ~$mins мин."
        } else {
            " • ~$secs сек."
        }
    }

    private fun updateNotification(context: Context, done: Int, total: Int, etaSec: Int = -1, isPaused: Boolean = false) {
        if (isAppInForeground()) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFY_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val etaStr = if (isPaused) " • На паузе" else formatEtaText(etaSec)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(if (isPaused) "Скачивание приостановлено" else "Скачивание медиатеки")
            .setContentText("$done из $total треков готово$etaStr")
            .setProgress(total, done, false)
            .setOngoing(!isPaused)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFY_ID, notification)
        } catch (_: SecurityException) {}
    }

    private fun dismissNotification(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(NOTIFY_ID)
        } catch (_: Exception) {}
    }
}
