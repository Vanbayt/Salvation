package org.akanework.gramophone.logic

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.akanework.gramophone.logic.api.Album
import org.akanework.gramophone.logic.api.Artist
import org.akanework.gramophone.logic.api.Playlist
import org.akanework.gramophone.logic.api.Track
import org.akanework.gramophone.logic.api.VibeCluster
import java.io.File

object LibraryCacheManager {

    private val gson = Gson()
    private const val PREFS_NAME = "SalvationLibraryCache"
    private const val CACHE_SCHEMA_VERSION = 2
    private const val CACHE_SCHEMA_KEY = "cache_schema_version"
    private val fullMemoryTracksCache = java.util.concurrent.ConcurrentHashMap<String, List<Track>>()
    private val pageTracksCache = java.util.concurrent.ConcurrentHashMap<String, List<Track>>()
    @Volatile
    private var cachedVibeClusters: List<VibeCluster> = emptyList()
    @Volatile
    private var schemaChecked = false

    @Synchronized
    private fun ensureSchemaUpToDate(context: Context) {
        if (schemaChecked) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentVersion = prefs.getInt(CACHE_SCHEMA_KEY, 1)
        if (currentVersion < CACHE_SCHEMA_VERSION) {
            fullMemoryTracksCache.clear()
            pageTracksCache.clear()
            val editor = prefs.edit()
            prefs.all.keys.filter { it.startsWith("tracks_") }.forEach { editor.remove(it) }
            editor.putInt(CACHE_SCHEMA_KEY, CACHE_SCHEMA_VERSION).apply()
            try {
                context.filesDir.listFiles { file ->
                    file.name.startsWith("library_full_") && file.name.endsWith(".json")
                }?.forEach { it.delete() }
            } catch (_: Exception) {
            }
        }
        schemaChecked = true
    }

    fun getMemoryTracks(sortMode: String): List<Track>? = fullMemoryTracksCache[sortMode]

    fun setMemoryTracks(sortMode: String, tracks: List<Track>) {
        fullMemoryTracksCache[sortMode] = tracks
    }

    fun getCachedVibeClusters(): List<VibeCluster> = cachedVibeClusters

    fun setCachedVibeClusters(clusters: List<VibeCluster>) {
        cachedVibeClusters = clusters
    }

    // ==========================================
    // UI КЭШ: ПЕРВЫЕ СТРАНИЦЫ (SharedPreferences)
    // ==========================================

    fun loadCachedTracks(context: Context, sortMode: String): List<Track> {
        ensureSchemaUpToDate(context)
        val fullInMem = fullMemoryTracksCache[sortMode]
        if (!fullInMem.isNullOrEmpty()) return fullInMem

        val pageInMem = pageTracksCache[sortMode]
        if (!pageInMem.isNullOrEmpty()) return pageInMem

        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString("tracks_$sortMode", null) ?: return emptyList()
        val loaded = try { gson.fromJson<List<Track>>(json, object : TypeToken<List<Track>>() {}.type) ?: emptyList() } catch (e: Exception) { emptyList() }
        if (loaded.isNotEmpty()) {
            pageTracksCache[sortMode] = loaded
        }
        return loaded
    }

    fun saveCachedTracks(context: Context, sortMode: String, data: List<Track>) {
        ensureSchemaUpToDate(context)
        pageTracksCache[sortMode] = data
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString("tracks_$sortMode", gson.toJson(data)).apply()
    }

    fun loadCachedAlbums(context: Context): List<Album> {
        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString("albums", null) ?: return emptyList()
        return try { gson.fromJson(json, object : TypeToken<List<Album>>() {}.type) } catch (e: Exception) { emptyList() }
    }

    fun saveCachedAlbums(context: Context, data: List<Album>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString("albums", gson.toJson(data)).apply()
    }

    fun loadCachedArtists(context: Context): List<Artist> {
        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString("artists", null) ?: return emptyList()
        return try { gson.fromJson(json, object : TypeToken<List<Artist>>() {}.type) } catch (e: Exception) { emptyList() }
    }

    fun saveCachedArtists(context: Context, data: List<Artist>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString("artists", gson.toJson(data)).apply()
    }

    fun loadCachedPlaylists(context: Context): List<Playlist> {
        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString("playlists", null) ?: return emptyList()
        return try { gson.fromJson(json, object : TypeToken<List<Playlist>>() {}.type) } catch (e: Exception) { emptyList() }
    }

    fun saveCachedPlaylists(context: Context, data: List<Playlist>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString("playlists", gson.toJson(data)).apply()
    }

    // ==========================================
    // КЭШ ПЛЕЕРА: ПОЛНЫЕ СПИСКИ (Файлы)
    // ==========================================

    suspend fun saveFullPlaylist(context: Context, sortMode: String, tracks: List<Track>) {
        ensureSchemaUpToDate(context)
        withContext(Dispatchers.IO) {
            try {
                val file = File(context.filesDir, "library_full_$sortMode.json")
                file.writeText(gson.toJson(tracks))
            } catch (e: Exception) { e.printStackTrace() }
        }
    }

    suspend fun loadFullPlaylist(context: Context, sortMode: String): List<Track> {
        ensureSchemaUpToDate(context)
        return withContext(Dispatchers.IO) {
            try {
                val file = File(context.filesDir, "library_full_$sortMode.json")
                if (!file.exists()) return@withContext emptyList()
                gson.fromJson(file.readText(), object : TypeToken<List<Track>>() {}.type) ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
}