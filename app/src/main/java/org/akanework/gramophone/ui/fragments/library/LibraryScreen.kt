package org.akanework.gramophone.ui.fragments.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import org.akanework.gramophone.ui.components.motion.expressiveClickable
import org.akanework.gramophone.ui.theme.SalvationMotion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import org.akanework.gramophone.ui.components.PillPosition
import org.akanework.gramophone.ui.components.PillSegmentButton
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.fragments.SettingsFragment
import org.akanework.gramophone.ui.fragments.library.tabs.LibraryAlbumsTab
import org.akanework.gramophone.ui.fragments.library.tabs.LibraryArtistsTab
import org.akanework.gramophone.ui.fragments.library.tabs.LibraryPlaylistsTab
import org.akanework.gramophone.ui.fragments.library.tabs.LibrarySongsTab

private val TAB_TITLES = listOf("Треки", "Альбомы", "Плейлисты", "Артисты")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()

    val pagerState = rememberPagerState(initialPage = 0) { TAB_TITLES.size }

    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    BackHandler(enabled = isSearchActive) {
        isSearchActive = false
        searchQuery = ""
        keyboardController?.hide()
    }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            focusRequester.requestFocus()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.statusBars
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1100.dp)
                    .padding(top = innerPadding.calculateTopPadding())
            ) {
            // 1. Верхний Заголовок (Большой Title + Большие Круглые Кнопки)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AnimatedContent(
                    targetState = isSearchActive,
                    transitionSpec = { SalvationMotion.expressiveStateContentTransform(0.96f) },
                    label = "TitleOrSearch",
                    modifier = Modifier.weight(1f)
                ) { searching ->
                    if (searching) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = "Поиск в медиатеке...",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            },
                            singleLine = true,
                            shape = CircleShape,
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedBorderColor = Color.Transparent,
                                focusedBorderColor = Color.Transparent,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .focusRequester(focusRequester)
                        )
                    } else {
                        Text(
                            text = "Медиатека",
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 32.sp,
                                letterSpacing = (-0.5).sp
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    // 1. Кнопка поиска
                    PillSegmentButton(
                        onClick = {
                            if (isSearchActive) {
                                isSearchActive = false
                                searchQuery = ""
                                keyboardController?.hide()
                            } else {
                                isSearchActive = true
                            }
                        },
                        position = if (isSearchActive) PillPosition.STANDALONE else PillPosition.START,
                        containerColor = if (isSearchActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (isSearchActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        width = 46.dp,
                        height = 44.dp
                    ) {
                        Icon(
                            imageVector = if (isSearchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (isSearchActive) "Close Search" else "Search",
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // 2. Кнопка статистики и итогов года
                    AnimatedVisibility(
                        visible = !isSearchActive,
                        enter = fadeIn(SalvationMotion.fastEffectsFloat()) + expandHorizontally(SalvationMotion.fastSpatialIntSize()) + scaleIn(SalvationMotion.fastSpatialFloat(), 0.85f),
                        exit = fadeOut(SalvationMotion.fastEffectsFloat()) + shrinkHorizontally(SalvationMotion.fastSpatialIntSize()) + scaleOut(SalvationMotion.fastSpatialFloat(), 0.85f)
                    ) {
                        PillSegmentButton(
                            onClick = {
                                activity?.startFragment(org.akanework.gramophone.ui.fragments.stats.StatsFragment.newInstance())
                            },
                            position = PillPosition.MIDDLE,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.primary,
                            width = 46.dp,
                            height = 44.dp
                        ) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(id = org.akanework.gramophone.R.drawable.ic_equalizer),
                                contentDescription = "Статистика",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // 3. Кнопка настроек
                    AnimatedVisibility(
                        visible = !isSearchActive,
                        enter = fadeIn(SalvationMotion.fastEffectsFloat()) + expandHorizontally(SalvationMotion.fastSpatialIntSize()) + scaleIn(SalvationMotion.fastSpatialFloat(), 0.85f),
                        exit = fadeOut(SalvationMotion.fastEffectsFloat()) + shrinkHorizontally(SalvationMotion.fastSpatialIntSize()) + scaleOut(SalvationMotion.fastSpatialFloat(), 0.85f)
                    ) {
                        PillSegmentButton(
                            onClick = {
                                activity?.startFragment(SettingsFragment())
                            },
                            position = PillPosition.END,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            width = 46.dp,
                            height = 44.dp
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // 2. Вкладки в форме таблеток (Компактные Pill-shaped Tabs)
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 20.dp)
            ) {
                itemsIndexed(TAB_TITLES) { index, title ->
                    val isSelected = pagerState.currentPage == index
                    val tabContainerColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                        animationSpec = SalvationMotion.fastEffectsColor(),
                        label = "pillTabColor"
                    )
                    val tabContentColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = SalvationMotion.fastEffectsColor(),
                        label = "pillTabTextColor"
                    )
                    val selectedScale = animateFloatAsState(
                        targetValue = if (isSelected) 1.04f else 1f,
                        animationSpec = SalvationMotion.fastSpatialFloat(),
                        label = "libTabScale"
                    )

                    Surface(
                        shape = CircleShape,
                        color = tabContainerColor,
                        modifier = Modifier
                            .graphicsLayer {
                                val s = selectedScale.value
                                scaleX = s
                                scaleY = s
                            }
                            .clip(CircleShape)
                            .expressiveClickable(pressedScale = 0.92f) {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(
                                        page = index,
                                        animationSpec = SalvationMotion.defaultSpatialFloat()
                                    )
                                }
                            }
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.5.sp
                            ),
                            color = tabContentColor,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Увеличенный отступ от вкладок до контейнера
            Spacer(modifier = Modifier.height(14.dp))

            // 3. Выделенный контейнер со скругленным фоном для контента
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val pageModifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val pageOffset = kotlin.math.abs(pagerState.getOffsetDistanceInPages(page)).coerceIn(0f, 1f)
                            val t = SalvationMotion.smoothstep(1f - pageOffset)
                            val s = 0.96f + 0.04f * t
                            scaleX = s
                            scaleY = s
                            alpha = 0.72f + 0.28f * t
                        }
                    Box(modifier = pageModifier) {
                        when (page) {
                            0 -> LibrarySongsTab(searchQuery = searchQuery, bottomPadding = innerPadding)
                            1 -> LibraryAlbumsTab(searchQuery = searchQuery, bottomPadding = innerPadding)
                            2 -> LibraryPlaylistsTab(searchQuery = searchQuery, bottomPadding = innerPadding)
                            3 -> LibraryArtistsTab(searchQuery = searchQuery, bottomPadding = innerPadding)
                        }
                    }
                }
            }
        }
    }
}
}
