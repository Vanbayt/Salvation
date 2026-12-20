package org.akanework.gramophone.ui.fragments.library.tabs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import org.akanework.gramophone.ui.components.motion.ExpressiveFilledTonalIconButton
import org.akanework.gramophone.ui.components.motion.expressiveClickable
import org.akanework.gramophone.ui.components.motion.rememberStableKeys
import org.akanework.gramophone.ui.theme.SalvationMotion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.logic.LibraryCacheManager
import org.akanework.gramophone.logic.api.Artist
import org.akanework.gramophone.logic.api.NetworkClient
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.components.library.ExpressiveScrollBar
import org.akanework.gramophone.ui.components.library.LibraryEmptyState
import org.akanework.gramophone.ui.components.library.LibraryTabType
import org.akanework.gramophone.ui.fragments.ArtistFragment

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryArtistsTab(
    searchQuery: String = "",
    bottomPadding: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val coroutineScope = rememberCoroutineScope()

    val artists = remember { mutableStateListOf<Artist>() }
    var isLoading by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()

    fun loadArtists(refresh: Boolean = false) {
        if (isLoading) return
        isLoading = true
        if (refresh) isRefreshing = true

        coroutineScope.launch(Dispatchers.IO) {
            val cached = LibraryCacheManager.loadCachedArtists(context)
            if (cached.isNotEmpty() && artists.isEmpty()) {
                withContext(Dispatchers.Main) {
                    artists.clear()
                    artists.addAll(cached)
                }
            }

            try {
                val response = NetworkClient.getApi(context).getFavoriteArtists().execute()
                if (response.isSuccessful) {
                    val freshArtists = response.body() ?: emptyList()
                    LibraryCacheManager.saveCachedArtists(context, freshArtists)
                    withContext(Dispatchers.Main) {
                        artists.clear()
                        artists.addAll(freshArtists)
                    }
                }
            } catch (e: Exception) {
                // Ignore network error gracefully
            } finally {
                withContext(Dispatchers.Main) {
                    isLoading = false
                    isRefreshing = false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        loadArtists()
    }

    val filteredArtists = remember(artists.size, searchQuery, artists.firstOrNull()?.id) {
        if (searchQuery.isBlank()) artists.toList()
        else artists.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }
    val artistKeys = rememberStableKeys(filteredArtists) { it.id }

    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val configuration = LocalConfiguration.current
    val isDesktop = configuration.screenWidthDp >= 840
    var isGridMode by remember { mutableStateOf(true) }

    val pullToRefreshState = rememberPullToRefreshState()

    Box(modifier = modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { loadArtists(refresh = true) },
            state = pullToRefreshState,
            modifier = Modifier.fillMaxSize()
        ) {
            if (filteredArtists.isEmpty() && !isLoading) {
                LibraryEmptyState(
                    type = LibraryTabType.ARTISTS,
                    onActionClick = { loadArtists(refresh = true) }
                )
            } else {
                AnimatedContent(
                    targetState = isGridMode || isDesktop,
                    transitionSpec = { SalvationMotion.expressiveStateContentTransform(0.97f) },
                    label = "artistsViewMode"
                ) { gridMode ->
                    if (gridMode) {
                        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                            state = gridState,
                            columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(minSize = 160.dp),
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                end = 14.dp,
                                top = 14.dp,
                                bottom = bottomPadding.calculateBottomPadding() + 220.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }, key = "artists_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                                    ) {
                                        val count = filteredArtists.size
                                        val label = when {
                                            count % 10 == 1 && count % 100 != 11 -> "исполнитель"
                                            count % 10 in 2..4 && (count % 100 < 10 || count % 100 >= 20) -> "исполнителя"
                                            else -> "исполнителей"
                                        }
                                        Text(
                                            text = "$count $label",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.5.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }

                                    if (!isDesktop) {
                                        ExpressiveFilledTonalIconButton(
                                            onClick = { isGridMode = !isGridMode },
                                            restingCorner = 20.dp,
                                            pressedCorner = 12.dp,
                                            pressedScale = 1.08f,
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ViewList,
                                                contentDescription = "Toggle Grid/List View",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            gridItemsIndexed(
                                items = filteredArtists,
                                key = { index, _ -> "artist_grid_${artistKeys[index]}" },
                                contentType = { _, _ -> "artist_grid_item" }
                            ) { _, artist ->
                                ArtistGridCard(
                                    artist = artist,
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = SalvationMotion.fastEffectsFloat(),
                                        placementSpec = SalvationMotion.defaultSpatialIntOffset(),
                                        fadeOutSpec = SalvationMotion.fastEffectsFloat()
                                    ),
                                    onClick = {
                                        activity?.startFragment(ArtistFragment.newInstance(artist.id))
                                    }
                                )
                            }
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(
                                    start = 14.dp,
                                    end = 14.dp,
                                    top = 14.dp,
                                    bottom = bottomPadding.calculateBottomPadding() + 220.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                item(key = "artists_header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                                        ) {
                                            val count = filteredArtists.size
                                            val label = when {
                                                count % 10 == 1 && count % 100 != 11 -> "исполнитель"
                                                count % 10 in 2..4 && (count % 100 < 10 || count % 100 >= 20) -> "исполнителя"
                                                else -> "исполнителей"
                                            }
                                            Text(
                                                text = "$count $label",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 12.5.sp
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }

                                        ExpressiveFilledTonalIconButton(
                                            onClick = { isGridMode = !isGridMode },
                                            restingCorner = 20.dp,
                                            pressedCorner = 12.dp,
                                            pressedScale = 1.08f,
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.GridView,
                                                contentDescription = "Toggle Grid/List View",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                itemsIndexed(
                                    items = filteredArtists,
                                    key = { index, _ -> "artist_${artistKeys[index]}" },
                                    contentType = { _, _ -> "artist_item" }
                                ) { _, artist ->
                                    ArtistListItem(
                                        artist = artist,
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = SalvationMotion.fastEffectsFloat(),
                                            placementSpec = SalvationMotion.defaultSpatialIntOffset(),
                                            fadeOutSpec = SalvationMotion.fastEffectsFloat()
                                        ),
                                        onClick = {
                                            activity?.startFragment(ArtistFragment.newInstance(artist.id))
                                        }
                                    )
                                }
                            }

                            ExpressiveScrollBar(
                                listState = listState,
                                itemCount = filteredArtists.size,
                                bottomPadding = bottomPadding.calculateBottomPadding() + 200.dp,
                                labelProvider = { index ->
                                    filteredArtists.getOrNull(index)?.name?.firstOrNull()?.uppercase() ?: "#"
                                },
                                modifier = Modifier.align(Alignment.CenterEnd)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ArtistGridCard(
    artist: Artist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .expressiveClickable(pressedScale = 0.95f) { onClick() },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val photoUrl = (artist.cover ?: artist.picture)?.let {
                    if (it.startsWith("/")) "http://185.196.41.31$it" else it
                }

                if (!photoUrl.isNullOrEmpty()) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = "Исполнитель",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
fun ArtistListItem(
    artist: Artist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .expressiveClickable(pressedScale = 0.95f) { onClick() },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val photoUrl = (artist.cover ?: artist.picture)?.let {
                    if (it.startsWith("/")) "http://185.196.41.31$it" else it
                }

                if (!photoUrl.isNullOrEmpty()) {
                    AsyncImage(
                        model = photoUrl,
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "Исполнитель",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
