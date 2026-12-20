package org.akanework.gramophone.ui.fragments.library.tabs

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.LibraryCacheManager
import org.akanework.gramophone.logic.api.NetworkClient
import org.akanework.gramophone.logic.api.Track
import org.akanework.gramophone.logic.api.VibeCluster
import org.akanework.gramophone.logic.utils.SearchUtils
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.components.motion.expressiveClickable
import org.akanework.gramophone.ui.theme.SalvationMotion
import org.akanework.gramophone.ui.components.library.DesktopSongTableHeader
import org.akanework.gramophone.ui.components.library.DesktopSongTableRow
import org.akanework.gramophone.ui.components.library.EnhancedSongListItem
import org.akanework.gramophone.ui.components.library.ExpressiveScrollBar
import org.akanework.gramophone.ui.components.library.LibraryActionRow
import org.akanework.gramophone.ui.components.library.LibraryEmptyState
import org.akanework.gramophone.ui.components.library.LibrarySortBottomSheet
import org.akanework.gramophone.ui.components.library.LibrarySortOption
import org.akanework.gramophone.ui.components.library.LibraryTabType
import org.akanework.gramophone.ui.components.library.MultiSelectionBottomSheet
import org.akanework.gramophone.ui.components.library.SongActionBottomSheet
import org.akanework.gramophone.ui.fragments.AddToPlaylistBottomSheet
import org.akanework.gramophone.ui.fragments.AlbumFragment
import org.akanework.gramophone.ui.fragments.ArtistFragment

private const val PAGE_LIMIT = 50
private const val PRELOAD_THRESHOLD = 10

private fun applyLibraryFilters(
    source: List<Track>,
    vibeTrackIds: Set<String>?,
    query: String,
    flacOnly: Boolean
): List<Track> {
    val preparedQuery = SearchUtils.prepareQuery(query)
    if (vibeTrackIds == null && preparedQuery.isEmpty() && !flacOnly) {
        return source
    }
    return source.filter { track ->
        if (vibeTrackIds != null && track.id !in vibeTrackIds) return@filter false
        if (preparedQuery.isNotEmpty() && !SearchUtils.matchesPreparedQuery(track.title, track.artist, track.album, preparedQuery)) {
            return@filter false
        }
        if (flacOnly && !org.akanework.gramophone.logic.lossless.LosslessStateManager.isTrackLossless(track.id, track.is_lossless)) {
            return@filter false
        }
        true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibrarySongsTab(
    searchQuery: String = "",
    bottomPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isDesktop = configuration.screenWidthDp >= 840

    val tracks = remember { mutableStateListOf<Track>() }
    var isLoading by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isLastPage by remember { mutableStateOf(false) }
    var totalTrackCount by remember { mutableIntStateOf(0) }
    var currentSortOption by remember { mutableStateOf(LibrarySortOption.NEWEST) }
    var showSortSheet by remember { mutableStateOf(false) }
    var onlyFlacFilter by remember { mutableStateOf(false) }

    // Динамические вайбы и полный RAM-кэш медиатеки для моментальной фильтрации (0 мс)
    var vibeClusters by remember { mutableStateOf(LibraryCacheManager.getCachedVibeClusters()) }
    var selectedVibeClusterId by remember { mutableStateOf<String?>(null) }
    var fullLibraryTracks by remember(currentSortOption) {
        mutableStateOf(LibraryCacheManager.getMemoryTracks(currentSortOption.key) ?: emptyList())
    }
    var isHydratingFullLibrary by remember { mutableStateOf(false) }

    val selectedVibeCluster = remember(vibeClusters, selectedVibeClusterId) {
        vibeClusters.firstOrNull { it.clusterId == selectedVibeClusterId }
    }
    val selectedVibeTrackIds = remember(selectedVibeCluster) {
        selectedVibeCluster?.trackIds?.toHashSet()
    }
    val hasActiveFilter = selectedVibeClusterId != null || searchQuery.isNotBlank() || onlyFlacFilter
    val hasFullMemoryLibrary = fullLibraryTracks.isNotEmpty() && (totalTrackCount <= 0 || fullLibraryTracks.size >= totalTrackCount)
    val displayedTracks = remember(tracks.size, fullLibraryTracks, selectedVibeTrackIds, searchQuery, onlyFlacFilter, totalTrackCount) {
        if (hasActiveFilter) {
            val base = if (fullLibraryTracks.isNotEmpty()) fullLibraryTracks else tracks.toList()
            applyLibraryFilters(base, selectedVibeTrackIds, searchQuery, onlyFlacFilter)
        } else {
            tracks.toList()
        }
    }
    val headerItemCount = 1 + (if (vibeClusters.isNotEmpty()) 1 else 0) + (if (isDesktop && displayedTracks.isNotEmpty()) 1 else 0)

    // Оффлайн загрузка медиатеки
    val libraryDownloadStatus by org.akanework.gramophone.logic.offline.OfflineDownloadManager.libraryStatus.collectAsState()
    val fullOfflineLibraryTracks by org.akanework.gramophone.logic.offline.OfflineDownloadManager.libraryTracks.collectAsState()
    val downloadedTrackIds by org.akanework.gramophone.logic.offline.OfflineStateManager.downloadedTracksState.collectAsState()
    var showDownloadProgressSheet by remember { mutableStateOf(false) }

    // Multi-Select состояние
    val selectedTrackIds = remember { mutableStateListOf<String>() }
    var isSelectionMode by remember { mutableStateOf(false) }

    // BottomSheet детальных действий над треком (3 точки)
    var selectedTrackForMenu by remember { mutableStateOf<Track?>(null) }
    var showTrackActionSheet by remember { mutableStateOf(false) }

    // Состояние текущего трека в плеере
    var currentPlayingTrackId by remember { mutableStateOf<String?>(null) }
    var currentPlayingTitle by remember { mutableStateOf<String?>(null) }
    var currentPlayingArtist by remember { mutableStateOf<String?>(null) }
    var isPlaying by remember { mutableStateOf(false) }

    fun isTrackMatching(track: Track, id: String?, title: String?, artist: String?): Boolean {
        if (!id.isNullOrBlank() && (track.id == id || id.endsWith("/${track.id}") || id.contains(track.id))) {
            return true
        }
        if (!title.isNullOrBlank()) {
            val titleMatch = track.title.trim().equals(title.trim(), ignoreCase = true)
            if (titleMatch) {
                if (artist.isNullOrBlank() || track.artist.trim().equals(artist.trim(), ignoreCase = true)) {
                    return true
                }
            }
        }
        return false
    }

    val listState = rememberLazyListState()

    suspend fun fastScrollToTrack(targetTrackIndex: Int) {
        val targetItemIndex = (targetTrackIndex + headerItemCount).coerceAtLeast(0)
        val firstVisible = listState.firstVisibleItemIndex
        val distance = kotlin.math.abs(targetItemIndex - firstVisible)
        if (distance > 8) {
            val jumpIndex = if (targetItemIndex > firstVisible) (targetItemIndex - 2).coerceAtLeast(0) else (targetItemIndex + 2).coerceAtLeast(0)
            listState.scrollToItem(jumpIndex)
        }
        listState.animateScrollToItem(targetItemIndex)
    }

    suspend fun hydrateFullLibraryIfNeeded(sortKey: String, forceNetwork: Boolean = false): List<Track> {
        val existingMem = LibraryCacheManager.getMemoryTracks(sortKey)
        if (!forceNetwork && !existingMem.isNullOrEmpty() && (totalTrackCount <= 0 || existingMem.size >= totalTrackCount)) {
            withContext(Dispatchers.Main) {
                if (currentSortOption.key == sortKey && fullLibraryTracks !== existingMem) {
                    fullLibraryTracks = existingMem
                }
            }
            return existingMem
        }

        val isOfflineOnly = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean("offline_only_mode", false)
        if (isOfflineOnly) {
            val offlineRecords = org.akanework.gramophone.logic.offline.OfflineMusicDatabase.getInstance(context).getAllDownloadedTracks()
            val offlineList = offlineRecords.map { rec ->
                Track(
                    id = rec.trackId,
                    title = rec.title,
                    artist = rec.artist,
                    album = rec.album,
                    duration = (rec.durationMs / 1000).toInt(),
                    cover = rec.coverPath,
                    is_lossless = rec.isLossless
                )
            }
            withContext(Dispatchers.Main) {
                if (currentSortOption.key == sortKey) {
                    fullLibraryTracks = offlineList
                }
            }
            return offlineList
        }

        withContext(Dispatchers.Main) { isHydratingFullLibrary = true }
        return try {
            val fetched = NetworkClient.fetchAllFavorites(
                context = context.applicationContext,
                query = null,
                sortMode = sortKey
            )
            if (fetched.isNotEmpty()) {
                LibraryCacheManager.setMemoryTracks(sortKey, fetched)
                LibraryCacheManager.saveFullPlaylist(context.applicationContext, sortKey, fetched)
                val losslessIds = fetched.filter { it.is_lossless }.map { it.id }
                if (losslessIds.isNotEmpty()) {
                    org.akanework.gramophone.logic.lossless.LosslessStateManager.markLossless(context.applicationContext, losslessIds)
                }
                withContext(Dispatchers.Main) {
                    if (currentSortOption.key == sortKey) {
                        fullLibraryTracks = fetched
                        if (fetched.size > totalTrackCount) {
                            totalTrackCount = fetched.size
                        }
                    }
                }
            }
            fetched
        } catch (_: Exception) {
            existingMem ?: emptyList()
        } finally {
            withContext(Dispatchers.Main) { isHydratingFullLibrary = false }
        }
    }

    suspend fun resolveFullFilteredTracks(
        sortKey: String,
        vibeIds: Set<String>?,
        query: String,
        flacOnly: Boolean
    ): List<Track> {
        val baseList = when {
            fullLibraryTracks.isNotEmpty() && (totalTrackCount <= 0 || fullLibraryTracks.size >= totalTrackCount) -> fullLibraryTracks
            else -> {
                val hydrated = hydrateFullLibraryIfNeeded(sortKey)
                hydrated.ifEmpty { tracks.toList() }
            }
        }
        return applyLibraryFilters(baseList, vibeIds, query, flacOnly)
    }

    // Загрузка динамических вайбов один раз с кэшированием в памяти
    LaunchedEffect(Unit) {
        val isOfflineOnly = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean("offline_only_mode", false)
        if (isOfflineOnly) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                val resp = NetworkClient.getApi(context).getVibeClusters().execute()
                if (resp.isSuccessful) {
                    val fetched = resp.body()?.clusters ?: emptyList()
                    if (fetched.isNotEmpty()) {
                        LibraryCacheManager.setCachedVibeClusters(fetched)
                        withContext(Dispatchers.Main) {
                            vibeClusters = fetched
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    // Мгновенный warm-start полного списка треков с диска при смене сортировки
    LaunchedEffect(currentSortOption) {
        val sortKey = currentSortOption.key
        val inMem = LibraryCacheManager.getMemoryTracks(sortKey)
        if (!inMem.isNullOrEmpty()) {
            fullLibraryTracks = inMem
            return@LaunchedEffect
        }
        val fromDisk = LibraryCacheManager.loadFullPlaylist(context, sortKey)
        if (fromDisk.isNotEmpty() && currentSortOption.key == sortKey) {
            LibraryCacheManager.setMemoryTracks(sortKey, fromDisk)
            fullLibraryTracks = fromDisk
        }
    }

    // Если пользователь включил фильтр до завершения фоновой гидрации — догружаем всю библиотеку сразу
    LaunchedEffect(selectedVibeClusterId, searchQuery, onlyFlacFilter, currentSortOption) {
        if (hasActiveFilter && !hasFullMemoryLibrary && !isHydratingFullLibrary) {
            withContext(Dispatchers.IO) {
                hydrateFullLibraryIfNeeded(currentSortOption.key)
            }
        }
    }

    // Непрерывная синхронизация с плеером
    LaunchedEffect(activity) {
        while (true) {
            val player = activity?.getPlayer()
            if (player != null) {
                val mediaItem = player.currentMediaItem
                currentPlayingTrackId = mediaItem?.mediaId
                currentPlayingTitle = mediaItem?.mediaMetadata?.title?.toString()
                currentPlayingArtist = mediaItem?.mediaMetadata?.artist?.toString()
                isPlaying = player.isPlaying
            }
            kotlinx.coroutines.delay(500)
        }
    }

    fun buildTrackMediaItem(item: Track, playingFrom: String): MediaItem {
        val streamUrl = "http://185.196.41.31/stream/${item.id}"
        val coverUri = org.akanework.gramophone.logic.utils.CoverUtils.resolveCoverUrl(item.cover)?.toUri()
        return MediaItem.Builder()
            .setMediaId(item.id)
            .setUri(streamUrl.toUri())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtist(item.artist)
                    .setAlbumTitle(item.album)
                    .setArtworkUri(coverUri)
                    .setExtras(Bundle().apply {
                        putLong("DURATION", item.duration.toLong())
                        putBoolean("IS_LOSSLESS", item.is_lossless)
                        putFloat("replay_gain", item.replayGain)
                        putString("PLAYING_FROM", playingFrom)
                    })
                    .build()
            )
            .build()
    }

    fun playTrack(track: Track, shuffle: Boolean = false) {
        val player = activity?.getPlayer() ?: return
        val canUseFullCache = !hasActiveFilter
        val memTracks = if (canUseFullCache) LibraryCacheManager.getMemoryTracks(currentSortOption.key) else null
        val visibleSnapshot = displayedTracks
        val initialList = if (memTracks != null && memTracks.size > visibleSnapshot.size && memTracks.any { it.id == track.id }) {
            memTracks
        } else {
            visibleSnapshot
        }
        if (initialList.isEmpty()) return

        val playingFromLabel = selectedVibeCluster?.title ?: "Медиатека"
        val collectionKey = "library_${currentSortOption.key}_${selectedVibeClusterId ?: "all"}"
        val mediaItems = initialList.map { buildTrackMediaItem(it, playingFromLabel) }

        if (shuffle) {
            org.akanework.gramophone.logic.utils.ShuffleUtils.playWithSmartShuffle(
                player = player,
                mediaItems = mediaItems,
                startWithMediaId = track.id,
                context = context,
                collectionKey = collectionKey
            )
        } else {
            val clickedIndex = initialList.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            player.shuffleModeEnabled = false
            org.akanework.gramophone.logic.utils.ShuffleUtils.setOriginalQueue(mediaItems)
            player.setMediaItems(mediaItems, clickedIndex, 0)
            player.prepare()
            player.play()
        }

        // Background hydration: if clicked before all pages loaded into RAM, append the rest seamlessly
        if (canUseFullCache && totalTrackCount > initialList.size) {
            val sortKey = currentSortOption.key
            val appCtx = context.applicationContext
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val fetched = NetworkClient.fetchAllFavorites(
                        context = appCtx,
                        query = null,
                        sortMode = sortKey
                    )
                    if (fetched.size <= initialList.size) return@launch
                    LibraryCacheManager.setMemoryTracks(sortKey, fetched)
                    LibraryCacheManager.saveFullPlaylist(appCtx, sortKey, fetched)
                    withContext(Dispatchers.Main) {
                        if (currentSortOption.key == sortKey) {
                            fullLibraryTracks = fetched
                        }
                    }

                    val existingIds = initialList.mapTo(HashSet()) { it.id }
                    val tailItems = fetched.filter { it.id !in existingIds }.map { buildTrackMediaItem(it, playingFromLabel) }
                    if (tailItems.isEmpty()) return@launch

                    withContext(Dispatchers.Main) {
                        val activePlayer = activity?.getPlayer() ?: return@withContext
                        val playingFrom = activePlayer.currentMediaItem?.mediaMetadata?.extras?.getString("PLAYING_FROM")
                        if (playingFrom != playingFromLabel) return@withContext

                        org.akanework.gramophone.logic.utils.ShuffleUtils.appendToOriginalQueue(tailItems)
                        if (activePlayer.shuffleModeEnabled) {
                            val shuffledTail = org.akanework.gramophone.logic.utils.ShuffleUtils.smartShuffleMediaItems(tailItems, appCtx)
                            activePlayer.addMediaItems(shuffledTail)
                        } else {
                            activePlayer.addMediaItems(tailItems)
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    fun addTrackToQueueNext(track: Track) {
        val player = activity?.getPlayer() ?: return
        val streamUrl = "http://185.196.41.31/stream/${track.id}"
        val coverUri = org.akanework.gramophone.logic.utils.CoverUtils.resolveCoverUrl(track.cover)?.toUri()
        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(streamUrl.toUri())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setArtworkUri(coverUri)
                    .setExtras(Bundle().apply {
                        putLong("DURATION", track.duration.toLong())
                        putBoolean("IS_LOSSLESS", track.is_lossless)
                    })
                    .build()
            )
            .build()

        val insertIndex = if (player.mediaItemCount > 0) player.currentMediaItemIndex + 1 else 0
        player.addMediaItem(insertIndex, mediaItem)
        Toast.makeText(context, "Добавлено в очередь следующим", Toast.LENGTH_SHORT).show()
    }

    fun addTrackToQueueEnd(track: Track) {
        val player = activity?.getPlayer() ?: return
        val streamUrl = "http://185.196.41.31/stream/${track.id}"
        val coverUri = org.akanework.gramophone.logic.utils.CoverUtils.resolveCoverUrl(track.cover)?.toUri()
        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(streamUrl.toUri())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setArtworkUri(coverUri)
                    .setExtras(Bundle().apply {
                        putLong("DURATION", track.duration.toLong())
                        putBoolean("IS_LOSSLESS", track.is_lossless)
                    })
                    .build()
            )
            .build()

        player.addMediaItem(mediaItem)
        Toast.makeText(context, "Добавлено в конец очереди", Toast.LENGTH_SHORT).show()
    }

    var loadJob by remember { mutableStateOf<Job?>(null) }

    fun loadTracks(isInitial: Boolean = false, refresh: Boolean = false) {
        if (isInitial || refresh) {
            loadJob?.cancel()
            isLoading = false
            isLastPage = false
        } else if (isLoading || isLastPage) {
            return
        }
        isLoading = true
        if (refresh) isRefreshing = true

        loadJob = coroutineScope.launch(Dispatchers.IO) {
            val isOfflineOnly = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).getBoolean("offline_only_mode", false)
            if (isOfflineOnly) {
                val offlineDb = org.akanework.gramophone.logic.offline.OfflineMusicDatabase.getInstance(context)
                val offlineRecords = offlineDb.getAllDownloadedTracks()
                val offlineTracksList = offlineRecords.map { rec ->
                    Track(
                        id = rec.trackId,
                        title = rec.title,
                        artist = rec.artist,
                        album = rec.album,
                        duration = (rec.durationMs / 1000).toInt(),
                        cover = rec.coverPath,
                        is_lossless = rec.isLossless
                    )
                }
                val resultList = if (searchQuery.isBlank()) {
                    offlineTracksList
                } else {
                    offlineTracksList.filter {
                        SearchUtils.matchesQuery(it.title, it.artist, it.album, searchQuery)
                    }
                }
                withContext(Dispatchers.Main) {
                    tracks.clear()
                    tracks.addAll(resultList)
                    totalTrackCount = resultList.size
                    isLoading = false
                    isRefreshing = false
                    isLastPage = true
                }
                return@launch
            }

            val skip = if (isInitial || refresh) 0 else tracks.size

            var hasLocalMatches = false
            if (isInitial && searchQuery.isBlank()) {
                val cached = LibraryCacheManager.loadCachedTracks(context, currentSortOption.key)
                if (cached.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        tracks.clear()
                        tracks.addAll(cached)
                        totalTrackCount = cached.size
                    }
                }
            } else if (isInitial && searchQuery.isNotBlank()) {
                val memory = LibraryCacheManager.getMemoryTracks(currentSortOption.key)
                val base = if (!memory.isNullOrEmpty()) memory else LibraryCacheManager.loadCachedTracks(context, currentSortOption.key)
                if (base.isNotEmpty()) {
                    val immediateMatches = base.filter {
                        SearchUtils.matchesQuery(it.title, it.artist, it.album, searchQuery)
                    }
                    if (immediateMatches.isNotEmpty()) {
                        hasLocalMatches = true
                        withContext(Dispatchers.Main) {
                            tracks.clear()
                            tracks.addAll(immediateMatches)
                            totalTrackCount = immediateMatches.size
                        }
                    }
                }
            }

            try {
                val queryParam = searchQuery.ifBlank { null }
                val response = NetworkClient.getApi(context).getFavorites(
                    skip = skip,
                    limit = PAGE_LIMIT,
                    query = queryParam,
                    sortMode = currentSortOption.key
                ).execute()

                if (response.isSuccessful) {
                    val fetched = response.body() ?: emptyList()
                    val totalHeader = response.headers()["X-Total-Count"]?.toIntOrNull()

                    withContext(Dispatchers.Main) {
                        if (isInitial || refresh) {
                            if (fetched.isNotEmpty() || !hasLocalMatches) {
                                tracks.clear()
                                tracks.addAll(fetched)
                            }
                        } else {
                            tracks.addAll(fetched)
                        }

                        if (totalHeader != null) {
                            totalTrackCount = totalHeader
                        } else if (isInitial || refresh) {
                            totalTrackCount = tracks.size
                        }

                        isLastPage = fetched.size < PAGE_LIMIT

                        if ((isInitial || refresh) && searchQuery.isBlank()) {
                            LibraryCacheManager.saveCachedTracks(context, currentSortOption.key, fetched)
                        }

                        if (fetched.isNotEmpty()) {
                            val losslessList = fetched.filter { it.is_lossless }.map { it.id }
                            org.akanework.gramophone.logic.lossless.LosslessStateManager.markLossless(context, losslessList)
                        }
                    }

                    // Фоновая предзагрузка всей медиатеки в ОЗУ и на диск для моментальной фильтрации без сети
                    if ((isInitial || refresh) && searchQuery.isBlank() && (totalHeader ?: 0) > PAGE_LIMIT) {
                        val sortKey = currentSortOption.key
                        val appCtx = context.applicationContext
                        launch(Dispatchers.IO) {
                            try {
                                val allFavorites = NetworkClient.fetchAllFavorites(
                                    context = appCtx,
                                    query = null,
                                    sortMode = sortKey
                                )
                                if (allFavorites.isNotEmpty()) {
                                    LibraryCacheManager.setMemoryTracks(sortKey, allFavorites)
                                    LibraryCacheManager.saveFullPlaylist(appCtx, sortKey, allFavorites)
                                    val losslessIds = allFavorites.filter { it.is_lossless }.map { it.id }
                                    if (losslessIds.isNotEmpty()) {
                                        org.akanework.gramophone.logic.lossless.LosslessStateManager.markLossless(appCtx, losslessIds)
                                    }
                                    withContext(Dispatchers.Main) {
                                        if (currentSortOption.key == sortKey) {
                                            fullLibraryTracks = allFavorites
                                            if (allFavorites.size > totalTrackCount) {
                                                totalTrackCount = allFavorites.size
                                            }
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                // Silent prefetch
                            }
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        isLastPage = true
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                withContext(Dispatchers.Main) {
                    isLastPage = true
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isLoading = false
                    isRefreshing = false
                }
            }
        }
    }

    LaunchedEffect(currentSortOption, searchQuery) {
        if (searchQuery.isNotBlank()) {
            val mem = LibraryCacheManager.getMemoryTracks(currentSortOption.key)
            val hasFull = !mem.isNullOrEmpty() && (totalTrackCount <= 0 || mem.size >= totalTrackCount)
            if (hasFull) {
                if (fullLibraryTracks !== mem) {
                    fullLibraryTracks = mem!!
                }
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(150)
        }
        isLastPage = false
        loadTracks(isInitial = true)
    }

    // Авто-подгрузка страниц при скролле (только при отсутствии активных фильтров)
    val shouldLoadMore by remember(hasActiveFilter) {
        derivedStateOf {
            if (hasActiveFilter) return@derivedStateOf false
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            !isLoading && !isLastPage && tracks.isNotEmpty() && tracks.size >= PAGE_LIMIT && lastVisible >= (tracks.size - PRELOAD_THRESHOLD)
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            loadTracks(isInitial = false)
        }
    }

    val currentSongListIndex by remember(displayedTracks, currentPlayingTrackId, currentPlayingTitle, currentPlayingArtist) {
        derivedStateOf {
            displayedTracks.indexOfFirst { isTrackMatching(it, currentPlayingTrackId, currentPlayingTitle, currentPlayingArtist) }
        }
    }

    fun formatTrackCountLabel(count: Int): String {
        val word = when {
            count % 10 == 1 && count % 100 != 11 -> "трек"
            count % 10 in 2..4 && (count % 100 < 10 || count % 100 >= 20) -> "трека"
            else -> "треков"
        }
        return "$count $word"
    }

    val pullToRefreshState = rememberPullToRefreshState()

    Box(modifier = modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { loadTracks(refresh = true) },
            state = pullToRefreshState,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Тонкий индикатор фоновой загрузки
                AnimatedVisibility(
                    visible = (isLoading || isHydratingFullLibrary) && !isRefreshing,
                    enter = org.akanework.gramophone.ui.theme.SalvationMotion.expressiveExpandIn(),
                    exit = org.akanework.gramophone.ui.theme.SalvationMotion.expressiveShrinkOut()
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }

                if (!hasActiveFilter && tracks.isEmpty() && !isLoading) {
                    LibraryEmptyState(
                        type = LibraryTabType.SONGS,
                        onActionClick = { loadTracks(refresh = true) }
                    )
                } else {
                    val displayedKeys = org.akanework.gramophone.ui.components.motion.rememberStableKeys(displayedTracks) { it.id }
                    val selectedIndexMap = remember(selectedTrackIds.toList()) {
                        selectedTrackIds.withIndex().associate { (i, id) -> id to (i + 1) }
                    }

                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                end = 14.dp,
                                top = 14.dp,
                                bottom = bottomPadding.calculateBottomPadding() + 220.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 1100.dp)
                        ) {
                            // Верхний скроллируемый бар действий (Shuffle, Sort, Locate, Track count)
                            item(key = "library_action_row") {
                                val isTrackPlaying = currentPlayingTrackId != null || activity?.getPlayer()?.currentMediaItem != null

                                LibraryActionRow(
                                    onShuffleClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val player = activity?.getPlayer() ?: return@LibraryActionRow
                                        if (displayedTracks.isEmpty() && tracks.isEmpty()) return@LibraryActionRow

                                        val vibeTitle = selectedVibeCluster?.title
                                        val vibeIds = selectedVibeTrackIds
                                        val vibeKey = selectedVibeClusterId ?: "all"
                                        val sortKey = currentSortOption.key
                                        val q = searchQuery
                                        val flacOnly = onlyFlacFilter
                                        val toastText = if (vibeTitle != null) "Перемешивание: $vibeTitle" else "Перемешивание медиатеки..."
                                        Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()

                                        coroutineScope.launch(Dispatchers.IO) {
                                            val fullList = resolveFullFilteredTracks(sortKey, vibeIds, q, flacOnly)
                                            if (fullList.isEmpty()) {
                                                withContext(Dispatchers.Main) {
                                                    Toast.makeText(context, "Нет треков по выбранному фильтру", Toast.LENGTH_SHORT).show()
                                                }
                                                return@launch
                                            }

                                            val playingFromLabel = vibeTitle ?: "Медиатека"
                                            val mediaItems = fullList.map { buildTrackMediaItem(it, playingFromLabel) }

                                            withContext(Dispatchers.Main) {
                                                org.akanework.gramophone.logic.utils.ShuffleUtils.playWithSmartShuffle(
                                                    player = player,
                                                    mediaItems = mediaItems,
                                                    context = context,
                                                    collectionKey = "library_${sortKey}_$vibeKey"
                                                )
                                            }
                                        }
                                    },
                                    onMyMixClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val player = activity?.getPlayer() ?: return@LibraryActionRow
                                        if (displayedTracks.isEmpty() && tracks.isEmpty()) return@LibraryActionRow

                                        val vibeTitle = selectedVibeCluster?.title
                                        val vibeIds = selectedVibeTrackIds
                                        val sortKey = currentSortOption.key
                                        val q = searchQuery
                                        val flacOnly = onlyFlacFilter
                                        val toastText = if (vibeTitle != null) "Собираем микс: $vibeTitle..." else "Собираем персональный микс..."
                                        Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()

                                        coroutineScope.launch(Dispatchers.IO) {
                                            val fullList = resolveFullFilteredTracks(sortKey, vibeIds, q, flacOnly)
                                            if (fullList.isEmpty()) {
                                                withContext(Dispatchers.Main) {
                                                    Toast.makeText(context, "Нет треков по выбранному фильтру", Toast.LENGTH_SHORT).show()
                                                }
                                                return@launch
                                            }

                                            val shuffledTracks = org.akanework.gramophone.logic.utils.MixSessionSteerer.buildMyMixOrder(
                                                context = context,
                                                tracks = fullList
                                            )

                                            val playingFromLabel = vibeTitle?.let { "Мой микс · $it" } ?: "Мой микс"
                                            val originalItems = fullList.map { buildTrackMediaItem(it, playingFromLabel) }
                                            val mediaItems = shuffledTracks.map { buildTrackMediaItem(it, playingFromLabel) }

                                            withContext(Dispatchers.Main) {
                                                player.shuffleModeEnabled = false
                                                org.akanework.gramophone.logic.utils.ShuffleUtils.setOriginalQueue(originalItems)
                                                player.stop()
                                                player.clearMediaItems()
                                                player.setMediaItems(mediaItems, 0, 0)
                                                player.prepare()
                                                player.play()
                                            }
                                        }
                                    },
                                    onSortClick = { showSortSheet = true },
                                    onLocateClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val player = activity?.getPlayer()
                                        val currentItem = player?.currentMediaItem
                                        val playingId = currentItem?.mediaId ?: currentPlayingTrackId
                                        val playingTitle = currentItem?.mediaMetadata?.title?.toString() ?: currentPlayingTitle
                                        val playingArtist = currentItem?.mediaMetadata?.artist?.toString() ?: currentPlayingArtist

                                        if (playingId.isNullOrBlank() && playingTitle.isNullOrBlank()) {
                                            Toast.makeText(context, "Сейчас ничего не играет", Toast.LENGTH_SHORT).show()
                                            return@LibraryActionRow
                                        }

                                        // 1. Сначала ищем в текущем отображаемом списке (0 мс)
                                        val localIndex = displayedTracks.indexOfFirst { isTrackMatching(it, playingId, playingTitle, playingArtist) }
                                        if (localIndex >= 0) {
                                            coroutineScope.launch {
                                                fastScrollToTrack(localIndex)
                                            }
                                            return@LibraryActionRow
                                        }

                                        if (hasActiveFilter) {
                                            Toast.makeText(context, "Играющий трек скрыт текущим фильтром", Toast.LENGTH_SHORT).show()
                                            return@LibraryActionRow
                                        }

                                        // 2. Проверяем полный кэш в оперативной памяти (0 мс)
                                        val memCached = LibraryCacheManager.getMemoryTracks(currentSortOption.key)
                                        if (!memCached.isNullOrEmpty()) {
                                            val cachedIndex = memCached.indexOfFirst { isTrackMatching(it, playingId, playingTitle, playingArtist) }
                                            if (cachedIndex >= 0) {
                                                val existingIds = tracks.map { it.id }.toSet()
                                                val missing = memCached.filter { it.id !in existingIds }
                                                tracks.addAll(missing)

                                                val foundIndex = tracks.indexOfFirst { isTrackMatching(it, playingId, playingTitle, playingArtist) }
                                                if (foundIndex >= 0) {
                                                    coroutineScope.launch {
                                                        fastScrollToTrack(foundIndex)
                                                    }
                                                    return@LibraryActionRow
                                                }
                                            }
                                        }

                                        // 3. Если нет в ОЗУ — постранично догружаем оставшуюся медиатеку (по 200 за запрос)
                                        coroutineScope.launch {
                                            val newTracks = withContext(Dispatchers.IO) {
                                                try {
                                                    NetworkClient.fetchAllFavorites(
                                                        context = context,
                                                        query = null,
                                                        sortMode = currentSortOption.key,
                                                        startSkip = tracks.size
                                                    )
                                                } catch (e: Exception) {
                                                    emptyList()
                                                }
                                            }

                                            if (newTracks.isNotEmpty()) {
                                                val existingIds = tracks.map { it.id }.toSet()
                                                val uniqueNew = newTracks.filter { it.id !in existingIds }
                                                tracks.addAll(uniqueNew)
                                                val fullSnapshot = tracks.toList()
                                                LibraryCacheManager.setMemoryTracks(currentSortOption.key, fullSnapshot)
                                                fullLibraryTracks = fullSnapshot
                                            }

                                            val foundIndex = tracks.indexOfFirst { isTrackMatching(it, playingId, playingTitle, playingArtist) }
                                            if (foundIndex >= 0) {
                                                fastScrollToTrack(foundIndex)
                                            } else {
                                                Toast.makeText(context, "Трек не найден в медиатеке", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    showLocateButton = isTrackPlaying,
                                    itemCount = if (hasActiveFilter) displayedTracks.size else totalTrackCount,
                                    itemCountLabel = formatTrackCountLabel(if (hasActiveFilter) displayedTracks.size else totalTrackCount),
                                    isFilterActive = onlyFlacFilter || selectedVibeClusterId != null,
                                    onDownloadClick = {
                                        org.akanework.gramophone.logic.offline.OfflineDownloadManager.refreshStorageStats(context)
                                        val st = libraryDownloadStatus
                                        val isDoneAll = st.isComplete || (totalTrackCount > 0 && downloadedTrackIds.size >= totalTrackCount)
                                        if (!st.isDownloading && !st.isPaused && !isDoneAll && st.downloadedTracks == 0) {
                                            org.akanework.gramophone.logic.offline.OfflineDownloadManager.downloadLibrary(context)
                                        }
                                        showDownloadProgressSheet = true
                                    },
                                    isDownloading = libraryDownloadStatus.isDownloading,
                                    isDownloadPaused = libraryDownloadStatus.isPaused,
                                    isAllDownloaded = libraryDownloadStatus.isComplete || (totalTrackCount > 0 && downloadedTrackIds.size >= totalTrackCount),
                                    downloadPercent = if (libraryDownloadStatus.isComplete) 100f else libraryDownloadStatus.percent
                                )
                            }

                            // Пилюли динамических вайбов под кнопками действий, в стиле вкладок "Треки/Альбомы"
                            if (vibeClusters.isNotEmpty()) {
                                item(key = "library_vibe_pills") {
                                    LazyRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                    ) {
                                        itemsIndexed(vibeClusters, key = { _, c -> c.clusterId }) { _, cluster ->
                                            val isSelected = selectedVibeClusterId == cluster.clusterId
                                            val pillContainerColor by animateColorAsState(
                                                targetValue = if (isSelected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                                                animationSpec = SalvationMotion.fastEffectsColor(),
                                                label = "vibePillColor"
                                            )
                                            val pillContentColor by animateColorAsState(
                                                targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                animationSpec = SalvationMotion.fastEffectsColor(),
                                                label = "vibePillTextColor"
                                            )
                                            val selectedScale = animateFloatAsState(
                                                targetValue = if (isSelected) 1.04f else 1f,
                                                animationSpec = SalvationMotion.fastSpatialFloat(),
                                                label = "vibePillScale"
                                            )
                                            Surface(
                                                shape = CircleShape,
                                                color = pillContainerColor,
                                                modifier = Modifier
                                                    .graphicsLayer {
                                                        val s = selectedScale.value
                                                        scaleX = s
                                                        scaleY = s
                                                    }
                                                    .clip(CircleShape)
                                                    .expressiveClickable(pressedScale = 0.92f) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        selectedVibeClusterId = if (isSelected) null else cluster.clusterId
                                                    }
                                            ) {
                                                Text(
                                                    text = cluster.title,
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        fontSize = 13.5.sp
                                                    ),
                                                    color = pillContentColor,
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (hasActiveFilter && displayedTracks.isEmpty() && !isLoading && !isHydratingFullLibrary) {
                                item(key = "library_filter_empty") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "По выбранному фильтру треки не найдены",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }

                            if (isDesktop && displayedTracks.isNotEmpty()) {
                                item(key = "desktop_table_header") {
                                    DesktopSongTableHeader()
                                }
                            }

                            itemsIndexed(
                                items = displayedTracks,
                                key = { index, _ -> "song_${displayedKeys[index]}" },
                                contentType = { _, _ -> "song_item" }
                            ) { index, track ->
                                val selectionIndex = selectedIndexMap[track.id]
                                val isSelected = selectionIndex != null
                                val isCurrentTrack = isTrackMatching(track, currentPlayingTrackId, currentPlayingTitle, currentPlayingArtist)
                                val itemAnimMod = Modifier.animateItem(
                                    fadeInSpec = org.akanework.gramophone.ui.theme.SalvationMotion.fastEffectsFloat(),
                                    placementSpec = org.akanework.gramophone.ui.theme.SalvationMotion.defaultSpatialIntOffset(),
                                    fadeOutSpec = org.akanework.gramophone.ui.theme.SalvationMotion.fastEffectsFloat()
                                )

                                if (isDesktop && !isSelectionMode) {
                                    DesktopSongTableRow(
                                        modifier = itemAnimMod,
                                        index = index + 1,
                                        track = track,
                                        isPlaying = isCurrentTrack && isPlaying,
                                        isCurrentTrack = isCurrentTrack,
                                        onTrackClick = {
                                            playTrack(track, shuffle = false)
                                        },
                                        onMoreClick = {
                                            selectedTrackForMenu = track
                                            showTrackActionSheet = true
                                        },
                                        onLikeClick = {
                                            val curId = track.id
                                            if (org.akanework.gramophone.logic.LikeCache.isLiked(curId)) {
                                                org.akanework.gramophone.logic.LikeCache.remove(curId)
                                                NetworkClient.getApi(context).unlikeTrack(curId).enqueue(object : retrofit2.Callback<okhttp3.ResponseBody> {
                                                    override fun onResponse(call: retrofit2.Call<okhttp3.ResponseBody>, response: retrofit2.Response<okhttp3.ResponseBody>) {}
                                                    override fun onFailure(call: retrofit2.Call<okhttp3.ResponseBody>, t: Throwable) {
                                                        org.akanework.gramophone.logic.LikeCache.add(curId, title = track.title, artist = track.artist)
                                                    }
                                                })
                                            } else {
                                                org.akanework.gramophone.logic.LikeCache.add(curId, title = track.title, artist = track.artist)
                                                NetworkClient.getApi(context).likeTrack(curId).enqueue(object : retrofit2.Callback<okhttp3.ResponseBody> {
                                                    override fun onResponse(call: retrofit2.Call<okhttp3.ResponseBody>, response: retrofit2.Response<okhttp3.ResponseBody>) {}
                                                    override fun onFailure(call: retrofit2.Call<okhttp3.ResponseBody>, t: Throwable) {
                                                        org.akanework.gramophone.logic.LikeCache.remove(curId)
                                                    }
                                                })
                                            }
                                        }
                                    )
                                } else {
                                    EnhancedSongListItem(
                                        modifier = itemAnimMod,
                                        track = track,
                                        isPlaying = isCurrentTrack && isPlaying,
                                        isCurrentTrack = isCurrentTrack,
                                        isSelected = isSelected,
                                        isSelectionMode = isSelectionMode,
                                        selectionIndex = selectionIndex,
                                        onTrackClick = {
                                            if (isSelectionMode) {
                                                if (isSelected) selectedTrackIds.remove(track.id)
                                                else selectedTrackIds.add(track.id)
                                                if (selectedTrackIds.isEmpty()) isSelectionMode = false
                                            } else {
                                                playTrack(track, shuffle = false)
                                            }
                                        },
                                        onLongPress = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            isSelectionMode = true
                                            if (isSelected) selectedTrackIds.remove(track.id)
                                            else selectedTrackIds.add(track.id)
                                        },
                                        onMoreClick = {
                                            selectedTrackForMenu = track
                                            showTrackActionSheet = true
                                        }
                                    )
                                }
                            }

                            if (isLoading && tracks.isNotEmpty()) {
                                item(key = "songs_loading_footer") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(strokeWidth = 2.dp)
                                    }
                                }
                            }
                        }

                        // Экспрессивный алфавитный быстрый скроллбар с бесшовной поддержкой пагинации
                        val scrollBarItemCount = when {
                            hasActiveFilter -> displayedTracks.size
                            totalTrackCount > 0 -> totalTrackCount
                            else -> displayedTracks.size
                        }
                        ExpressiveScrollBar(
                            listState = listState,
                            itemCount = scrollBarItemCount,
                            bottomPadding = bottomPadding.calculateBottomPadding() + 200.dp,
                            labelProvider = { index ->
                                val track = displayedTracks.getOrNull(index)
                                    ?: if (!hasActiveFilter) LibraryCacheManager.getMemoryTracks(currentSortOption.key)?.getOrNull(index) else null
                                if (track != null) {
                                    when (currentSortOption) {
                                        LibrarySortOption.ARTIST_AZ -> track.artist.firstOrNull()?.uppercase() ?: "#"
                                        else -> track.title.firstOrNull()?.uppercase() ?: "#"
                                    }
                                } else {
                                    "#"
                                }
                            },
                            onScrollToPosition = { targetIndex ->
                                coroutineScope.launch {
                                    if (!hasActiveFilter && targetIndex >= tracks.size) {
                                        val memCached = LibraryCacheManager.getMemoryTracks(currentSortOption.key)
                                        if (!memCached.isNullOrEmpty()) {
                                            val existingIds = tracks.map { it.id }.toSet()
                                            val missing = memCached.filter { it.id !in existingIds }
                                            if (missing.isNotEmpty()) {
                                                tracks.addAll(missing)
                                            }
                                        } else if (!isLoading && !isLastPage) {
                                            val newTracks = withContext(Dispatchers.IO) {
                                                try {
                                                    NetworkClient.fetchAllFavorites(
                                                        context = context,
                                                        query = null,
                                                        sortMode = currentSortOption.key,
                                                        startSkip = tracks.size
                                                    )
                                                } catch (e: Exception) {
                                                    emptyList()
                                                }
                                            }
                                            if (newTracks.isNotEmpty()) {
                                                val existingIds = tracks.map { it.id }.toSet()
                                                tracks.addAll(newTracks.filter { it.id !in existingIds })
                                                val fullSnapshot = tracks.toList()
                                                LibraryCacheManager.setMemoryTracks(currentSortOption.key, fullSnapshot)
                                                fullLibraryTracks = fullSnapshot
                                            }
                                        }
                                    }
                                    val maxIdx = (displayedTracks.size + headerItemCount - 1).coerceAtLeast(0)
                                    val validIndex = (targetIndex + headerItemCount).coerceIn(0, maxIdx)
                                    listState.scrollToItem(validIndex)
                                }
                            },
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                }
            }
        }

        // Material 3 Expressive BottomSheet действий с треком (3 точки)
        val currentTrackMenu = selectedTrackForMenu
        if (currentTrackMenu != null && showTrackActionSheet) {
            SongActionBottomSheet(
                track = currentTrackMenu,
                onStartRadio = {
                    showTrackActionSheet = false
                    val p = activity?.getPlayer()
                    if (p == null && activity != null) {
                        activity.controllerViewModel.addControllerCallback(activity.lifecycle) { controller, _ ->
                            org.akanework.gramophone.logic.utils.WaveManager.startTrackRadio(
                                context,
                                controller,
                                currentTrackMenu.id,
                                currentTrackMenu.artist,
                                currentTrackMenu.title,
                                currentTrackMenu.cover
                            )
                        }
                    } else {
                        org.akanework.gramophone.logic.utils.WaveManager.startTrackRadio(
                            context,
                            p,
                            currentTrackMenu.id,
                            currentTrackMenu.artist,
                            currentTrackMenu.title,
                            currentTrackMenu.cover
                        )
                    }
                },
                onPlayNext = { addTrackToQueueNext(currentTrackMenu) },
                onAddToQueue = { addTrackToQueueEnd(currentTrackMenu) },
                onAddToPlaylist = {
                    val trackIdInt = currentTrackMenu.id.toIntOrNull()
                    if (trackIdInt != null && activity != null) {
                        val sheet = AddToPlaylistBottomSheet.newInstance(trackIdInt)
                        sheet.show(activity.supportFragmentManager, "ADD_TO_PLAYLIST_SHEET")
                    } else {
                        Toast.makeText(context, "Некорректный ID трека", Toast.LENGTH_SHORT).show()
                    }
                },
                onGoToArtist = {
                    currentTrackMenu.artistId?.let { artistId ->
                        activity?.startFragment(ArtistFragment.newInstance(artistId))
                    } ?: Toast.makeText(context, "Исполнитель неизвестен", Toast.LENGTH_SHORT).show()
                },
                onGoToAlbum = {
                    currentTrackMenu.albumId?.let { albumId ->
                        activity?.startFragment(AlbumFragment.newInstance(albumId))
                    } ?: Toast.makeText(context, "Альбом неизвестен", Toast.LENGTH_SHORT).show()
                },
                onDismiss = { showTrackActionSheet = false }
            )
        }

        // Диалог сортировки
        if (showSortSheet) {
            LibrarySortBottomSheet(
                selectedOption = currentSortOption,
                onOptionSelected = { option ->
                    currentSortOption = option
                    showSortSheet = false
                },
                onlyFlac = onlyFlacFilter,
                onOnlyFlacToggle = { onlyFlacFilter = it },
                showFlacFilter = true,
                onDismiss = { showSortSheet = false }
            )
        }

        // Панель Multi-Select с M3 Expressive выездом
        AnimatedVisibility(
            visible = isSelectionMode && selectedTrackIds.isNotEmpty(),
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = org.akanework.gramophone.ui.theme.SalvationMotion.expressiveSlideUpIn(0.95f),
            exit = org.akanework.gramophone.ui.theme.SalvationMotion.expressiveSlideDownOut(0.95f)
        ) {
            MultiSelectionBottomSheet(
                selectedCount = selectedTrackIds.size,
                isAllSelected = displayedTracks.isNotEmpty() && selectedTrackIds.size == displayedTracks.size,
                onSelectAllToggle = {
                    if (selectedTrackIds.size == displayedTracks.size) {
                        selectedTrackIds.clear()
                    } else {
                        selectedTrackIds.clear()
                        selectedTrackIds.addAll(displayedTracks.map { it.id })
                    }
                },
                onPlayNext = {
                    val selectedTracks = displayedTracks.filter { selectedTrackIds.contains(it.id) }
                    selectedTracks.reversed().forEach { addTrackToQueueNext(it) }
                    selectedTrackIds.clear()
                    isSelectionMode = false
                },
                onAddToQueue = {
                    val selectedTracks = displayedTracks.filter { selectedTrackIds.contains(it.id) }
                    val player = activity?.getPlayer()
                    if (player != null) {
                        val mediaItems = selectedTracks.map { item ->
                            val streamUrl = "http://185.196.41.31/stream/${item.id}"
                            val coverUri = item.cover?.let {
                                (if (it.startsWith("/")) "http://185.196.41.31$it" else it).toUri()
                            }
                            MediaItem.Builder()
                                .setMediaId(item.id)
                                .setUri(streamUrl.toUri())
                                .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setTitle(item.title)
                                        .setArtist(item.artist)
                                        .setAlbumTitle(item.album)
                                        .setArtworkUri(coverUri)
                                        .setExtras(Bundle().apply {
                                            putLong("DURATION", item.duration.toLong())
                                            putBoolean("IS_LOSSLESS", item.is_lossless)
                                        })
                                        .build()
                                )
                                .build()
                        }
                        player.addMediaItems(mediaItems)
                        Toast.makeText(context, "Добавлено в очередь (${selectedTracks.size})", Toast.LENGTH_SHORT).show()
                    }
                    selectedTrackIds.clear()
                    isSelectionMode = false
                },
                onAddToPlaylist = {
                    selectedTrackIds.clear()
                    isSelectionMode = false
                },
                onClearSelection = {
                    selectedTrackIds.clear()
                    isSelectionMode = false
                }
            )
        }

        if (showDownloadProgressSheet) {
            val displayList = if (fullOfflineLibraryTracks.isNotEmpty()) fullOfflineLibraryTracks else tracks
            val totalCount = if (libraryDownloadStatus.totalTracks > 0) libraryDownloadStatus.totalTracks else if (totalTrackCount > 0) totalTrackCount else displayList.size
            val isAllDone = libraryDownloadStatus.isComplete || (totalTrackCount > 0 && downloadedTrackIds.size >= totalTrackCount)
            val doneCount = if (isAllDone) totalCount else if (libraryDownloadStatus.downloadedTracks > 0) libraryDownloadStatus.downloadedTracks else displayList.count { downloadedTrackIds.contains(it.id) }
            val displayPercent = if (isAllDone) 100f else if (libraryDownloadStatus.percent > 0f) libraryDownloadStatus.percent else if (totalCount > 0) (doneCount.toFloat() / totalCount.toFloat()) * 100f else 0f

            org.akanework.gramophone.ui.components.lossless.DownloadProgressBottomSheet(
                title = "Медиатека",
                headerTitle = "Скачивание медиатеки",
                totalTracks = totalCount,
                flacTracks = doneCount,
                percent = displayPercent,
                tracks = displayList,
                isOfflineMode = true,
                onDismiss = { showDownloadProgressSheet = false }
            )
        }
    }
}
