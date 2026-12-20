package org.akanework.gramophone.logic.utils

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.akanework.gramophone.logic.api.NetworkClient
import org.akanework.gramophone.logic.api.TrackAudioFeature
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * Offline-capable RAM + disk cache of lightweight audio features (BPM, energy, valence, top tags)
 * used by Standard Shuffle for smooth micro-flow transitions and instant skip reactions.
 */
object AudioFeatureCache {

    private const val CACHE_FILE = "audio_features_cache.json"
    private const val SYNC_INTERVAL_MS = 30 * 60 * 1000L

    private val gson = Gson()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val lastSyncAttemptMs = AtomicLong(0L)

    @Volatile
    private var memoryMap: Map<String, TrackAudioFeature> = emptyMap()

    fun getCachedOnly(): Map<String, TrackAudioFeature> = memoryMap

    fun getAll(context: Context?): Map<String, TrackAudioFeature> {
        if (memoryMap.isNotEmpty() || context == null) return memoryMap
        return try {
            val file = File(context.applicationContext.filesDir, CACHE_FILE)
            if (!file.exists()) return emptyMap()
            val type = object : TypeToken<Map<String, TrackAudioFeature>>() {}.type
            val parsed: Map<String, TrackAudioFeature>? = gson.fromJson(file.readText(), type)
            if (!parsed.isNullOrEmpty()) {
                memoryMap = parsed
            }
            memoryMap
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun get(context: Context?, trackId: String): TrackAudioFeature? {
        return getAll(context)[trackId]
    }

    fun syncInBackground(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val prev = lastSyncAttemptMs.get()
        if (!force && now - prev < SYNC_INTERVAL_MS && memoryMap.isNotEmpty()) return
        if (!lastSyncAttemptMs.compareAndSet(prev, now) && !force) return

        val appCtx = context.applicationContext
        scope.launch {
            if (memoryMap.isEmpty()) {
                getAll(appCtx)
            }
            try {
                val resp = NetworkClient.getApi(appCtx).getMyAudioFeatures().execute()
                if (resp.isSuccessful) {
                    val body = resp.body()
                    if (!body.isNullOrEmpty()) {
                        memoryMap = body
                        File(appCtx.filesDir, CACHE_FILE).writeText(gson.toJson(body))
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
}
