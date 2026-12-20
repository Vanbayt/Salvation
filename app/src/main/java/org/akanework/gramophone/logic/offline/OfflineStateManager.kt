package org.akanework.gramophone.logic.offline

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

object OfflineStateManager {

    private val downloadedTrackIds = ConcurrentHashMap.newKeySet<String>()
    private val downloadedTrackFormats = ConcurrentHashMap<String, String>()
    private val _downloadedTracksState = MutableStateFlow<Set<String>>(emptySet())
    val downloadedTracksState: StateFlow<Set<String>> = _downloadedTracksState.asStateFlow()

    private val _downloadedFormatsState = MutableStateFlow<Map<String, String>>(emptyMap())
    val downloadedFormatsState: StateFlow<Map<String, String>> = _downloadedFormatsState.asStateFlow()

    @Volatile
    private var isInitialized = false

    fun init(context: Context) {
        if (isInitialized) return
        isInitialized = true

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = OfflineMusicDatabase.getInstance(context)
                val records = db.getAllDownloadedTracks()
                downloadedTrackIds.clear()
                downloadedTrackFormats.clear()
                records.forEach { rec ->
                    downloadedTrackIds.add(rec.trackId)
                    downloadedTrackFormats[rec.trackId] = rec.format
                }
                _downloadedTracksState.value = downloadedTrackIds.toSet()
                _downloadedFormatsState.value = downloadedTrackFormats.toMap()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun isDownloaded(trackId: String): Boolean {
        return downloadedTrackIds.contains(trackId)
    }

    fun getFormat(trackId: String): String? = downloadedTrackFormats[trackId]

    fun markDownloaded(trackId: String, format: String? = null) {
        downloadedTrackIds.add(trackId)
        if (!format.isNullOrBlank()) {
            downloadedTrackFormats[trackId] = format
            _downloadedFormatsState.value = downloadedTrackFormats.toMap()
        }
        _downloadedTracksState.value = downloadedTrackIds.toSet()
    }

    fun markRemoved(trackId: String) {
        downloadedTrackIds.remove(trackId)
        downloadedTrackFormats.remove(trackId)
        _downloadedTracksState.value = downloadedTrackIds.toSet()
        _downloadedFormatsState.value = downloadedTrackFormats.toMap()
    }

    fun clearAll() {
        downloadedTrackIds.clear()
        downloadedTrackFormats.clear()
        _downloadedTracksState.value = emptySet()
        _downloadedFormatsState.value = emptyMap()
    }

    @Composable
    fun rememberIsTrackDownloaded(trackId: String): Boolean {
        val allDownloaded by downloadedTracksState.collectAsState()
        return remember(trackId, allDownloaded) {
            allDownloaded.contains(trackId)
        }
    }
}
