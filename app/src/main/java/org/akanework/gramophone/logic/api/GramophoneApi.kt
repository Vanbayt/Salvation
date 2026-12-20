package org.akanework.gramophone.logic.api

import androidx.annotation.Keep
import okhttp3.ResponseBody
import retrofit2.Call
import retrofit2.http.DELETE
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Body
import retrofit2.http.PUT
import com.google.gson.annotations.SerializedName
import java.io.Serializable
import okhttp3.MultipartBody
import retrofit2.http.Multipart
import retrofit2.http.Part

@Keep
interface GramophoneApi {

    @FormUrlEncoded
    @POST("/token")
    fun login(
        @Field("username") username: String,
        @Field("password") password: String
    ): Call<LoginResponse>

    @GET("/search")
    fun searchMusic(@Query("query") query: String): Call<SearchResponse>

    @GET("/api/v1/search/artist")
    fun searchArtistFast(@Query("query") query: String): Call<ArtistLookupResponse>

    @GET("/api/v1/search/album")
    fun searchAlbumFast(
        @Query("query") query: String? = null,
        @Query("track_id") trackId: String? = null
    ): Call<AlbumLookupResponse>

    // --- МЕТОДЫ ДЛЯ ЛАЙКОВ ---
    @POST("/tracks/{id}/like")
    fun likeTrack(@Path("id") id: String): Call<ResponseBody>

    @DELETE("/tracks/{id}/like")
    fun unlikeTrack(@Path("id") id: String): Call<ResponseBody>

    @GET("/my/favorites")
    fun getFavorites(
        @Query("skip") skip: Int,
        @Query("limit") limit: Int,
        @Query("query") query: String? = null,
        @Query("sort_mode") sortMode: String = "newest"
    ): Call<List<Track>>

    @GET("/api/v1/artists/{id}")
    fun getArtistProfile(@Path("id") artistId: String): Call<Artist>

    @GET("/api/v1/albums/{id}")
    fun getAlbumPage(@Path("id") albumId: String): Call<Album>

    @GET("/api/v1/artists/{artist_id}")
    fun getArtistPage(@Path("artist_id") artistId: String): Call<Artist>

    @POST("/api/v1/artists/{artist_id}/like")
    fun toggleArtistLike(@Path("artist_id") artistId: String): retrofit2.Call<Map<String, String>>

    @POST("/api/v1/albums/{album_id}/like")
    fun toggleAlbumLike(@Path("album_id") albumId: String): retrofit2.Call<Map<String, String>>

    @GET("/api/v1/me/favorite_artists")
    fun getFavoriteArtists(): retrofit2.Call<List<Artist>>

    @GET("/api/v1/recommendations/presets")
    fun getContextPresets(
        @Query("device_type") deviceType: String? = null,
        @Query("latitude") latitude: Double? = null,
        @Query("longitude") longitude: Double? = null,
        @Query("local_hour") localHour: Float? = null,
        @Query("day_of_week") dayOfWeek: Int? = null,
        @Query("is_charging") isCharging: Boolean? = null,
        @Query("battery_pct") batteryPct: Int? = null,
        @Query("ambient_lux") ambientLux: Float? = null,
        @Query("recent_skip_count") recentSkipCount: Int = 0,
        @Query("skip_velocity") skipVelocity: Float? = null,
        @Query("session_duration_sec") sessionDurationSec: Long? = null
    ): Call<List<PresetCard>>

    @GET("/api/v1/recommendations/presets/{preset_id}/tracks")
    fun getPresetTracks(
        @retrofit2.http.Path("preset_id") presetId: String,
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("wave") wave: Boolean = false,
        @Query("device_type") deviceType: String? = null,
        @Query("latitude") latitude: Double? = null,
        @Query("longitude") longitude: Double? = null,
        @Query("local_hour") localHour: Float? = null,
        @Query("day_of_week") dayOfWeek: Int? = null,
        @Query("is_charging") isCharging: Boolean? = null,
        @Query("battery_pct") batteryPct: Int? = null,
        @Query("ambient_lux") ambientLux: Float? = null,
        @Query("recent_skip_count") recentSkipCount: Int = 0,
        @Query("skip_velocity") skipVelocity: Float? = null,
        @Query("session_duration_sec") sessionDurationSec: Long? = null
    ): Call<RadioResponse>

    @GET("/api/v1/recommendations/radio")
    fun getRadio(
        @Query("seed_track_id") seedTrackId: Long? = null,
        @Query("source_id") sourceId: String? = null,
        @Query("artist") artist: String? = null,
        @Query("title") title: String? = null,
        @Query("root_seed_artist") rootSeedArtist: String? = null,
        @Query("root_seed_title") rootSeedTitle: String? = null,
        @Query("limit") limit: Int = 25
    ): Call<RadioResponse>

    @POST("/api/v1/recommendations/feedback")
    fun submitFeedback(
        @Body payload: RecommendationFeedbackRequest
    ): Call<ResponseBody>

    @GET("/api/v1/me/favorite_albums")
    fun getFavoriteAlbums(): retrofit2.Call<List<Album>>

    @GET("/api/v1/artists/{artist_id}/albums")
    fun getArtistDiscography(@Path("artist_id") artistId: String): retrofit2.Call<List<Album>>

    // ================= ПЛЕЙЛИСТЫ =================

    @GET("/api/v1/my/playlists")
    fun getMyPlaylists(): Call<List<Playlist>>

    @POST("/api/v1/playlists")
    fun createPlaylist(@Body request: PlaylistCreateRequest): Call<Playlist>

    @DELETE("/api/v1/playlists/{id}")
    fun deletePlaylist(@Path("id") id: Int): Call<Void>

    @GET("/api/v1/playlists/{id}/tracks")
    fun getPlaylistTracks(@Path("id") id: Int): Call<List<Track>>

    @POST("/api/v1/playlists/{id}/tracks")
    fun addTrackToPlaylist(
        @Path("id") playlistId: Int,
        @Body request: PlaylistTrackAddRequest
    ): Call<Void>

    @DELETE("/api/v1/playlists/{playlist_id}/tracks/{track_id}")
    fun removeTrackFromPlaylist(
        @Path("playlist_id") playlistId: Int,
        @Path("track_id") trackId: Any
    ): Call<Void>

    @PUT("/api/v1/playlists/{id}/reorder")
    fun reorderPlaylistTracks(
        @Path("id") playlistId: Int,
        @Body request: PlaylistReorderRequest
    ): Call<Void>

    @Multipart
    @POST("/api/v1/playlists/{id}/cover")
    fun uploadPlaylistCover(
        @Path("id") playlistId: Int,
        @Part file: MultipartBody.Part
    ): Call<Map<String, String>>

    @POST("/api/v1/playlists/{id}/like")
    fun togglePlaylistLike(@Path("id") playlistId: Int): Call<Map<String, String>>

    @PUT("/api/v1/playlists/{id}")
    fun updatePlaylist(@Path("id") id: Int, @Body request: PlaylistUpdateRequest): Call<Playlist>

    @POST("/api/v1/playlists/{id}/editors")
    fun addPlaylistEditor(@Path("id") id: Int, @Body request: EditorAddRequest): Call<Map<String, String>>

    @GET("/api/v1/playlists/{id}")
    fun getPlaylist(@Path("id") id: Int): Call<Playlist>

    @POST("/api/v1/stats/event")
    fun sendStatsEvents(@Body events: List<PlaybackEventRequest>): Call<Map<String, Any>>

    @GET("/api/v1/stats/summary")
    fun getStatsSummary(@Query("period") period: String): Call<BackendStatsSummary>

    // ================= FLAC / LOSSLESS =================

    @POST("/api/v1/tracks/{track_id}/download_flac")
    fun downloadTrackFlac(@Path("track_id") trackId: String): Call<DownloadFlacResponse>

    @POST("/api/v1/albums/{album_id}/download_flac")
    fun downloadAlbumFlac(@Path("album_id") albumId: String): Call<DownloadFlacResponse>

    @POST("/api/v1/playlists/{playlist_id}/download_flac")
    fun downloadPlaylistFlac(@Path("playlist_id") playlistId: Int): Call<DownloadFlacResponse>

    @GET("/api/v1/albums/{album_id}/flac_status")
    fun getAlbumFlacStatus(@Path("album_id") albumId: String): Call<AlbumFlacStatusResponse>

    @GET("/api/v1/playlists/{playlist_id}/flac_status")
    fun getPlaylistFlacStatus(@Path("playlist_id") playlistId: Int): Call<PlaylistFlacStatusResponse>

    @GET("/api/v1/tracks/{track_id}/resolve_info")
    fun getTrackResolveInfo(@Path("track_id") trackId: String): Call<TrackResolveInfoResponse>

    // ================= SMART SHUFFLE / MIX ENGINE =================

    @GET("/api/v1/my/audio_features")
    fun getMyAudioFeatures(): Call<Map<String, TrackAudioFeature>>

    @POST("/api/v1/mix/generate")
    fun generateSmartMix(@Body request: MixGenerateRequest): Call<MixGenerateResponse>

    @POST("/api/v1/mix/steer")
    fun steerSmartMix(@Body request: MixSteerRequest): Call<MixSteerResponse>

    // ================= DYNAMIC VIBE CLUSTERS =================

    @GET("/api/v1/vibes/clusters")
    fun getVibeClusters(): Call<VibeClustersResponse>

    @GET("/api/v1/vibes/clusters/{cluster_id}/tracks")
    fun getVibeClusterTracks(
        @Path("cluster_id") clusterId: String,
        @Query("scope") scope: String = "library",
        @Query("limit") limit: Int = 30,
        @Query("offset") offset: Int = 0
    ): Call<VibeClusterTracksResponse>
}

// ================= СЕТЕВЫЕ МОДЕЛИ =================

@Keep
data class PlaybackEventRequest(
    @SerializedName("track_id") val trackId: String,
    @SerializedName("title") val title: String,
    @SerializedName("artist") val artist: String,
    @SerializedName("album") val album: String? = null,
    @SerializedName("album_id") val albumId: String? = null,
    @SerializedName("release_year") val releaseYear: Int? = null,
    @SerializedName("cover_url") val coverUrl: String? = null,
    @SerializedName("duration_ms") val durationMs: Long,
    @SerializedName("listened_ms") val listenedMs: Long,
    @SerializedName("timestamp") val timestamp: Long,
    @SerializedName("is_completed") val isCompleted: Boolean,
    @SerializedName("context_source") val contextSource: String? = null,
    @SerializedName("repeat_count") val repeatCount: Int = 0,
    @SerializedName("rewind_count") val rewindCount: Int = 0,
    @SerializedName("skipped_at_ms") val skippedAtMs: Long? = null,
    @SerializedName("session_id") val sessionId: String? = null
)

@Keep
data class BackendStatsSummary(
    @SerializedName("period") val period: String,
    @SerializedName("total_listened_ms") val totalListenedMs: Long,
    @SerializedName("total_plays_count") val totalPlaysCount: Long,
    @SerializedName("unique_tracks_count") val uniqueTracksCount: Long,
    @SerializedName("unique_artists_count") val uniqueArtistsCount: Long,
    @SerializedName("unique_albums_count") val uniqueAlbumsCount: Long = 0,
    @SerializedName("top_tracks") val topTracks: List<BackendTopTrack>,
    @SerializedName("top_artists") val topArtists: List<BackendTopArtist>,
    @SerializedName("top_albums") val topAlbums: List<BackendTopAlbum> = emptyList(),
    @SerializedName("eras") val eras: List<BackendEra> = emptyList(),
    @SerializedName("peak_hour") val peakHour: Int = 20,
    @SerializedName("favorite_day_of_week") val favoriteDayOfWeek: String = "Пятница",
    @SerializedName("day_distribution") val dayDistribution: List<Float>? = null,
    @SerializedName("hourly_distribution") val hourlyDistribution: List<Float>? = null,
    @SerializedName("total_rewinds") val totalRewinds: Long = 0,
    @SerializedName("total_repeats") val totalRepeats: Long = 0,
    @SerializedName("early_skips_count") val earlySkipsCount: Long = 0,
    @SerializedName("long_tracks_count") val longTracksCount: Long = 0
)

@Keep
data class BackendTopTrack(
    @SerializedName("track_id") val trackId: String,
    @SerializedName("title") val title: String,
    @SerializedName("artist") val artist: String,
    @SerializedName("album") val album: String? = null,
    @SerializedName("cover_url") val coverUrl: String? = null,
    @SerializedName("play_count") val playCount: Long,
    @SerializedName("total_listened_ms") val totalListenedMs: Long
)

@Keep
data class BackendTopArtist(
    @SerializedName("artist") val artist: String,
    @SerializedName("cover_url") val coverUrl: String? = null,
    @SerializedName("play_count") val playCount: Long,
    @SerializedName("total_listened_ms") val totalListenedMs: Long
)

@Keep
data class BackendTopAlbum(
    @SerializedName("album") val album: String,
    @SerializedName("artist") val artist: String,
    @SerializedName("cover_url") val coverUrl: String? = null,
    @SerializedName("play_count") val playCount: Long,
    @SerializedName("total_listened_ms") val totalListenedMs: Long
)

@Keep
data class BackendEra(
    @SerializedName("era") val era: String,
    @SerializedName("count") val count: Long,
    @SerializedName("ratio") val ratio: Float
)

@Keep
data class LoginResponse(
    val access_token: String,
    val token_type: String
)

@Keep
data class Playlist(
    @SerializedName("id") val id: Int,
    @SerializedName("title") val title: String,
    @SerializedName("description") val description: String? = null,
    @SerializedName("cover_url") val coverUrl: String? = null,
    @SerializedName("is_public") val isPublic: Boolean = false,
    @SerializedName("auto_covers") val autoCovers: List<String> = emptyList()
) : Serializable

@Keep
data class PlaylistCreateRequest(
    @SerializedName("title") val title: String,
    @SerializedName("description") val description: String? = null,
    @SerializedName("is_public") val isPublic: Boolean = false
)

@Keep
data class PlaylistTrackAddRequest(
    @SerializedName("track_id") val trackId: Any
)

@Keep
data class TrackReorderItem(
    @SerializedName("track_id") val trackId: Any,
    @SerializedName("position") val position: Int
)

@Keep
data class PlaylistReorderRequest(
    @SerializedName("tracks") val tracks: List<TrackReorderItem>
)

@Keep
data class PlaylistUpdateRequest(
    @SerializedName("title") val title: String? = null,
    @SerializedName("is_public") val isPublic: Boolean? = null
)

@Keep
data class EditorAddRequest(
    @SerializedName("username") val username: String
)

@Keep
data class ArtistLookupResponse(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("picture") val picture: String? = null
)

@Keep
data class AlbumLookupResponse(
    @SerializedName("id") val id: String,
    @SerializedName("title") val title: String,
    @SerializedName("artist_name") val artistName: String? = null,
    @SerializedName("artist_id") val artistId: String? = null,
    @SerializedName("cover") val cover: String? = null
)

// ================= FLAC DATA MODELS =================

@Keep
data class DownloadFlacResponse(
    @SerializedName("status") val status: String? = null,
    @SerializedName("track_id") val trackId: Any? = null,
    @SerializedName("album_id") val albumId: Any? = null,
    @SerializedName("album_title") val albumTitle: String? = null,
    @SerializedName("playlist_id") val playlistId: Any? = null,
    @SerializedName("detail") val detail: String? = null
)

@Keep
data class AlbumFlacStatusResponse(
    @SerializedName("album_id") val albumId: String? = null,
    @SerializedName("has_flac") val hasFlac: Boolean = false,
    @SerializedName("total_tracks") val totalTracks: Int = 0,
    @SerializedName("flac_tracks") val flacTracks: Int = 0,
    @SerializedName("percent") val percent: Float = 0f,
    @SerializedName("is_complete") val isComplete: Boolean = false
)

@Keep
data class PlaylistFlacStatusResponse(
    @SerializedName("playlist_id") val playlistId: Int? = null,
    @SerializedName("total_tracks") val totalTracks: Int = 0,
    @SerializedName("flac_tracks") val flacTracks: Int = 0,
    @SerializedName("percent") val percent: Float = 0f,
    @SerializedName("is_complete") val isComplete: Boolean = false
)

@Keep
data class TrackResolveInfoResponse(
    @SerializedName("track_id") val trackId: Any? = null,
    @SerializedName("is_lossless") val isLossless: Boolean = false,
    @SerializedName("has_local_flac") val hasLocalFlac: Boolean = false,
    @SerializedName("bitrate") val bitrate: Int? = null,
    @SerializedName("file_path") val filePath: String? = null,
    @SerializedName("cover_url") val coverUrl: String? = null
)

@Keep
data class TrackAudioFeature(
    @SerializedName("track_id") val trackId: Long = 0L,
    @SerializedName("bpm") val bpm: Double = 120.0,
    @SerializedName("energy") val energy: Double = 0.5,
    @SerializedName("valence") val valence: Double = 0.5,
    @SerializedName("key") val key: Int = -1,
    @SerializedName("mode") val mode: Int = -1,
    @SerializedName("replay_gain") val replayGain: Double = 0.0,
    @SerializedName("tags") val tags: List<String> = emptyList()
)

@Keep
data class MixGenerateRequest(
    @SerializedName("track_ids") val trackIds: List<Long>? = null,
    @SerializedName("hour_of_day") val hourOfDay: Int = 12,
    @SerializedName("recent_played_ids") val recentPlayedIds: List<String> = emptyList(),
    @SerializedName("skipped_ids") val skippedIds: List<String> = emptyList(),
    @SerializedName("mega_repeat_ids") val megaRepeatIds: List<String> = emptyList(),
    @SerializedName("hot_track_ids") val hotTrackIds: List<String> = emptyList(),
    @SerializedName("hot_artists") val hotArtists: List<String> = emptyList(),
    @SerializedName("seed_track_id") val seedTrackId: String? = null
)

@Keep
data class MixTrackItem(
    @SerializedName("track_id") val trackId: String,
    @SerializedName("reason") val reason: String = "",
    @SerializedName("wave") val wave: Int = 1
)

@Keep
data class MixGenerateResponse(
    @SerializedName("track_ids") val trackIds: List<String> = emptyList(),
    @SerializedName("items") val items: List<MixTrackItem> = emptyList(),
    @SerializedName("total") val total: Int = 0,
    @SerializedName("engine") val engine: String = "",
    @SerializedName("latency_ms") val latencyMs: Long = 0L
)

@Keep
data class MixSteerRequest(
    @SerializedName("current_track_id") val currentTrackId: String,
    @SerializedName("upcoming_track_ids") val upcomingTrackIds: List<String>,
    @SerializedName("liked_in_session") val likedInSession: List<String> = emptyList(),
    @SerializedName("skipped_in_session") val skippedInSession: List<String> = emptyList(),
    @SerializedName("consecutive_skips") val consecutiveSkips: Int = 0
)

@Keep
data class MixSteerResponse(
    @SerializedName("reordered_upcoming_ids") val reorderedUpcomingIds: List<String> = emptyList(),
    @SerializedName("steered") val steered: Boolean = false,
    @SerializedName("strategy") val strategy: String = ""
)

@Keep
data class VibeTag(
    @SerializedName("name") val name: String = "",
    @SerializedName("label") val label: String = "",
    @SerializedName("category") val category: String = "",
    @SerializedName("lift") val lift: Double = 1.0,
    @SerializedName("share") val share: Double = 0.0,
    @SerializedName("weight") val weight: Double = 0.0
)

@Keep
data class VibeTrackItem(
    @SerializedName("id") val id: String = "",
    @SerializedName("track_id") val trackId: Long = 0L,
    @SerializedName("title") val title: String = "",
    @SerializedName("artist") val artist: String = "",
    @SerializedName("album") val album: String? = null,
    @SerializedName("duration") val duration: Int = 0,
    @SerializedName("source_id") val sourceId: String? = null,
    @SerializedName("cover") val cover: String? = null,
    @SerializedName("cover_url") val coverUrl: String? = null,
    @SerializedName("is_downloaded") val isDownloaded: Boolean = false,
    @SerializedName("is_lossless") val isLossless: Boolean = false,
    @SerializedName("is_liked") val isLiked: Boolean = false,
    @SerializedName("similarity") val similarity: Double = 0.0
) {
    fun resolvedCover(): String? {
        val raw = coverUrl ?: cover
        if (raw.isNullOrBlank()) return null
        return if (raw.startsWith("/")) "http://185.196.41.31$raw" else raw
    }

    fun toTrack(): Track = Track(
        id = if (id.isNotBlank()) id else trackId.toString(),
        title = title,
        artist = artist,
        album = album,
        cover = resolvedCover(),
        duration = duration,
        is_liked = isLiked,
        is_lossless = isLossless,
        sourceId = sourceId
    )
}

@Keep
data class VibeCluster(
    @SerializedName("cluster_id") val clusterId: String = "",
    @SerializedName("title") val title: String = "",
    @SerializedName("subtitle") val subtitle: String = "",
    @SerializedName("top_tags") val topTags: List<VibeTag> = emptyList(),
    @SerializedName("track_count") val trackCount: Int = 0,
    @SerializedName("track_ids") val trackIds: List<String> = emptyList(),
    @SerializedName("preview_tracks") val previewTracks: List<VibeTrackItem> = emptyList()
)

@Keep
data class VibeClustersResponse(
    @SerializedName("clusters") val clusters: List<VibeCluster> = emptyList(),
    @SerializedName("total_liked") val totalLiked: Int = 0,
    @SerializedName("clustered") val clustered: Int = 0,
    @SerializedName("k") val k: Int = 0,
    @SerializedName("cached") val cached: Boolean = false,
    @SerializedName("latency_ms") val latencyMs: Long = 0L
)

@Keep
data class VibeClusterTracksResponse(
    @SerializedName("cluster_id") val clusterId: String = "",
    @SerializedName("title") val title: String = "",
    @SerializedName("scope") val scope: String = "library",
    @SerializedName("tracks") val tracks: List<VibeTrackItem> = emptyList(),
    @SerializedName("count") val count: Int = 0,
    @SerializedName("total") val total: Int = 0,
    @SerializedName("limit") val limit: Int = 30,
    @SerializedName("offset") val offset: Int = 0,
    @SerializedName("has_more") val hasMore: Boolean = false
)