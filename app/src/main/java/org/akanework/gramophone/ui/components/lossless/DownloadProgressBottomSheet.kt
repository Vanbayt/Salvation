package org.akanework.gramophone.ui.components.lossless

import androidx.compose.foundation.interaction.MutableInteractionSource
import org.akanework.gramophone.ui.components.motion.ExpressiveFilledTonalButton
import org.akanework.gramophone.ui.components.motion.ExpressiveFilledTonalIconButton
import org.akanework.gramophone.ui.components.motion.ExpressiveIconButton
import org.akanework.gramophone.ui.components.motion.expressivePressScale

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.akanework.gramophone.logic.api.Track
import org.akanework.gramophone.logic.lossless.LosslessStateManager
import org.akanework.gramophone.logic.offline.DownloadSessionState
import org.akanework.gramophone.logic.offline.OfflineDownloadManager
import org.akanework.gramophone.logic.offline.OfflineStateManager
import org.akanework.gramophone.logic.offline.TrackDownloadState
import kotlin.math.PI
import kotlin.math.sin

private enum class DownloadFilterTab(val label: String) {
    ALL("Все"),
    ACTIVE("Активные"),
    DONE("Готово"),
    FAILED("Ошибки")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadProgressBottomSheet(
    title: String,
    totalTracks: Int,
    flacTracks: Int,
    percent: Float,
    tracks: List<Track>,
    headerTitle: String = "Загрузка в Lossless FLAC",
    isOfflineMode: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val libraryDownloadStatus by OfflineDownloadManager.libraryStatus.collectAsState()
    val offlineStates by OfflineDownloadManager.trackStates.collectAsState()
    val trackProgress by OfflineDownloadManager.trackProgress.collectAsState()
    val downloadedIds by OfflineStateManager.downloadedTracksState.collectAsState()
    val downloadedFormats by OfflineStateManager.downloadedFormatsState.collectAsState()

    LaunchedEffect(isOfflineMode) {
        if (isOfflineMode) {
            OfflineDownloadManager.refreshStorageStats(context)
        }
    }

    val effectiveIsDownloading = isOfflineMode && libraryDownloadStatus.isDownloading
    val effectiveIsPaused = isOfflineMode && libraryDownloadStatus.isPaused
    val effectiveFailedCount = if (isOfflineMode) {
        offlineStates.values.count { it == TrackDownloadState.FAILED }
    } else 0

    val effectiveTotal = if (isOfflineMode && libraryDownloadStatus.totalTracks > 0) {
        libraryDownloadStatus.totalTracks
    } else totalTracks
    val effectiveDone = if (isOfflineMode && libraryDownloadStatus.downloadedTracks > 0) {
        libraryDownloadStatus.downloadedTracks
    } else flacTracks
    val effectivePercent = if (isOfflineMode && (libraryDownloadStatus.percent > 0f || libraryDownloadStatus.isComplete)) {
        libraryDownloadStatus.percent
    } else percent

    val isCompleted = (effectiveTotal > 0 && effectiveDone >= effectiveTotal && !effectiveIsDownloading && !effectiveIsPaused) ||
        (effectivePercent >= 100f && !effectiveIsDownloading && !effectiveIsPaused)

    val animatedPercent by animateFloatAsState(
        targetValue = (effectivePercent / 100f).coerceIn(0f, 1f),
        animationSpec = org.akanework.gramophone.ui.theme.SalvationMotion.defaultSpatialFloat(),
        label = "dlProgress"
    )

    var selectedFilter by remember { mutableStateOf(DownloadFilterTab.ALL) }

    val heroContainerColor by animateColorAsState(
        targetValue = when {
            effectiveIsPaused -> colors.tertiaryContainer
            isCompleted -> colors.primaryContainer
            effectiveIsDownloading -> colors.primaryContainer.copy(alpha = 0.85f)
            else -> colors.surfaceContainerHigh
        },
        animationSpec = org.akanework.gramophone.ui.theme.SalvationMotion.defaultEffectsColor(),
        label = "heroBg"
    )
    val heroContentColor by animateColorAsState(
        targetValue = when {
            effectiveIsPaused -> colors.onTertiaryContainer
            isCompleted || effectiveIsDownloading -> colors.onPrimaryContainer
            else -> colors.onSurface
        },
        animationSpec = org.akanework.gramophone.ui.theme.SalvationMotion.defaultEffectsColor(),
        label = "heroFg"
    )

    val badgeCorner by animateDpAsState(
        targetValue = when {
            effectiveIsDownloading -> 16.dp
            effectiveIsPaused -> 14.dp
            else -> 24.dp
        },
        animationSpec = org.akanework.gramophone.ui.theme.SalvationMotion.playfulSpatialDp(),
        label = "badgeMorph"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerLow,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = colors.onSurfaceVariant.copy(alpha = 0.42f)
            )
        },
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 580.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            // 1. Expressive Hero Status Card
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = heroContainerColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(badgeCorner),
                            color = heroContentColor.copy(alpha = 0.14f),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = when {
                                        effectiveIsPaused -> Icons.Rounded.Pause
                                        isCompleted -> Icons.Rounded.CheckCircle
                                        effectiveIsDownloading -> Icons.Rounded.CloudDownload
                                        else -> Icons.Rounded.Download
                                    },
                                    contentDescription = null,
                                    tint = heroContentColor,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    effectiveIsPaused -> "Загрузка на паузе"
                                    isCompleted -> "Оффлайн-библиотека готова"
                                    effectiveIsDownloading -> "Скачивание медиатеки"
                                    isOfflineMode && libraryDownloadStatus.state == DownloadSessionState.CANCELLED -> "Загрузка остановлена"
                                    else -> headerTitle
                                },
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp
                                ),
                                color = heroContentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subText = when {
                                effectiveIsDownloading && !libraryDownloadStatus.currentTrackTitle.isNullOrBlank() ->
                                    "${libraryDownloadStatus.currentTrackArtist.orEmpty()} — ${libraryDownloadStatus.currentTrackTitle}"
                                isOfflineMode -> "$title • $effectiveDone из $effectiveTotal треков"
                                else -> "$title • $effectiveDone из $effectiveTotal готово"
                            }
                            Text(
                                text = subText.trimStart(' ', '—'),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = heroContentColor.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = "${effectivePercent.toInt()}%",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = 26.sp
                            ),
                            color = heroContentColor
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // M3 Expressive Wavy Progress Indicator
                    ExpressiveWavyProgressBar(
                        progress = animatedPercent,
                        isAnimating = effectiveIsDownloading,
                        activeColor = heroContentColor,
                        trackColor = heroContentColor.copy(alpha = 0.18f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Stat Pills Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExpressiveInfoChip(
                            text = "$effectiveDone / $effectiveTotal треков",
                            containerColor = heroContentColor.copy(alpha = 0.12f),
                            contentColor = heroContentColor
                        )
                        if (isOfflineMode && libraryDownloadStatus.totalBytesDownloaded > 0L) {
                            ExpressiveInfoChip(
                                text = formatBytesSize(libraryDownloadStatus.totalBytesDownloaded),
                                containerColor = heroContentColor.copy(alpha = 0.12f),
                                contentColor = heroContentColor
                            )
                        }
                        if (effectiveIsDownloading) {
                            val etaText = formatEtaShort(libraryDownloadStatus.estimatedSecondsRemaining)
                            val speedBytes = libraryDownloadStatus.speedBytesPerSec
                            val speedLabel = buildString {
                                if (speedBytes > 0L) append(formatSpeed(speedBytes))
                                if (etaText.isNotEmpty()) {
                                    if (isNotEmpty()) append(" • ")
                                    append("~$etaText")
                                }
                            }
                            if (speedLabel.isNotEmpty()) {
                                ExpressiveInfoChip(
                                    text = speedLabel,
                                    containerColor = heroContentColor.copy(alpha = 0.12f),
                                    contentColor = heroContentColor
                                )
                            }
                        } else if (effectiveIsPaused) {
                            ExpressiveInfoChip(
                                text = "Пауза",
                                containerColor = heroContentColor.copy(alpha = 0.16f),
                                contentColor = heroContentColor
                            )
                        }
                        if (effectiveFailedCount > 0) {
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedFilter = DownloadFilterTab.FAILED
                                },
                                shape = CircleShape,
                                color = colors.errorContainer
                            ) {
                                Text(
                                    text = "Ошибок: $effectiveFailedCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. M3 Expressive Connected Pill Controls (Offline Mode)
            if (isOfflineMode) {
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasSecondary = effectiveIsDownloading || effectiveIsPaused || effectiveFailedCount > 0
                    val primaryShape = if (hasSecondary) {
                        RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp, topEnd = 10.dp, bottomEnd = 10.dp)
                    } else {
                        CircleShape
                    }
                    val secondaryShape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 26.dp, bottomEnd = 26.dp)

                    val primaryInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            when {
                                effectiveIsDownloading -> OfflineDownloadManager.pauseDownloads(context)
                                effectiveIsPaused -> OfflineDownloadManager.resumeDownloads(context)
                                else -> OfflineDownloadManager.downloadLibrary(context)
                            }
                        },
                        shape = primaryShape,
                        interactionSource = primaryInteraction,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isCompleted && !effectiveIsDownloading && !effectiveIsPaused) {
                                colors.secondaryContainer
                            } else {
                                colors.primary
                            },
                            contentColor = if (isCompleted && !effectiveIsDownloading && !effectiveIsPaused) {
                                colors.onSecondaryContainer
                            } else {
                                colors.onPrimary
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .expressivePressScale(primaryInteraction, pressedScale = 1.04f)
                    ) {
                        Icon(
                            imageVector = when {
                                effectiveIsDownloading -> Icons.Rounded.Pause
                                effectiveIsPaused -> Icons.Rounded.PlayArrow
                                isCompleted -> Icons.Rounded.Refresh
                                else -> Icons.Rounded.CloudDownload
                            },
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val remaining = (effectiveTotal - effectiveDone).coerceAtLeast(0)
                        Text(
                            text = when {
                                effectiveIsDownloading -> "Пауза"
                                effectiveIsPaused -> "Продолжить"
                                isCompleted -> "Проверить обновления"
                                effectiveDone > 0 && remaining > 0 -> "Докачать ($remaining)"
                                else -> "Скачать всё"
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    if (effectiveIsDownloading || effectiveIsPaused) {
                        val stopInteraction = remember { MutableInteractionSource() }
                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                OfflineDownloadManager.cancelDownloads(context)
                            },
                            shape = secondaryShape,
                            interactionSource = stopInteraction,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.errorContainer,
                                contentColor = colors.onErrorContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .expressivePressScale(stopInteraction, pressedScale = 0.94f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "Остановить",
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Стоп",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    } else if (effectiveFailedCount > 0) {
                        val retryInteraction = remember { MutableInteractionSource() }
                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                OfflineDownloadManager.retryFailedDownloads(context)
                            },
                            shape = secondaryShape,
                            interactionSource = retryInteraction,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.tertiaryContainer,
                                contentColor = colors.onTertiaryContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .expressivePressScale(retryInteraction, pressedScale = 0.94f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Повторить",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Повтор ($effectiveFailedCount)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Filter Chips Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DownloadFilterTab.entries.forEach { tab ->
                        val tabCount = when (tab) {
                            DownloadFilterTab.ALL -> tracks.size
                            DownloadFilterTab.ACTIVE -> tracks.count { tr ->
                                val st = offlineStates[tr.id]
                                st == TrackDownloadState.DOWNLOADING || st == TrackDownloadState.PAUSED || st == TrackDownloadState.QUEUED
                            }
                            DownloadFilterTab.DONE -> tracks.count { tr ->
                                downloadedIds.contains(tr.id) || offlineStates[tr.id] == TrackDownloadState.COMPLETED
                            }
                            DownloadFilterTab.FAILED -> tracks.count { tr ->
                                offlineStates[tr.id] == TrackDownloadState.FAILED
                            }
                        }
                        if (tab == DownloadFilterTab.FAILED && tabCount == 0 && selectedFilter != tab) {
                            return@forEach
                        }
                        val selected = selectedFilter == tab
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedFilter = tab
                            },
                            label = {
                                Text(
                                    text = "${tab.label} ($tabCount)",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                )
                            },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            } else null,
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primaryContainer,
                                selectedLabelColor = colors.onPrimaryContainer,
                                selectedLeadingIconColor = colors.onPrimaryContainer
                            )
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Список треков",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    ),
                    color = colors.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            val filteredTracks = remember(tracks, selectedFilter, offlineStates, downloadedIds, isOfflineMode) {
                if (!isOfflineMode || selectedFilter == DownloadFilterTab.ALL) {
                    tracks
                } else {
                    when (selectedFilter) {
                        DownloadFilterTab.ACTIVE -> tracks.filter { tr ->
                            val st = offlineStates[tr.id]
                            st == TrackDownloadState.DOWNLOADING || st == TrackDownloadState.PAUSED || st == TrackDownloadState.QUEUED
                        }
                        DownloadFilterTab.DONE -> tracks.filter { tr ->
                            downloadedIds.contains(tr.id) || offlineStates[tr.id] == TrackDownloadState.COMPLETED
                        }
                        DownloadFilterTab.FAILED -> tracks.filter { tr ->
                            offlineStates[tr.id] == TrackDownloadState.FAILED
                        }
                        DownloadFilterTab.ALL -> tracks
                    }
                }
            }

            // Track Queue List
            if (filteredTracks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "В этой категории треков нет",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 310.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(filteredTracks, key = { index, track -> "dl_track_${track.id}_$index" }) { index, track ->
                        val isDownloaded = if (isOfflineMode) {
                            downloadedIds.contains(track.id)
                        } else {
                            LosslessStateManager.rememberIsTrackLossless(track.id, track.is_lossless)
                        }
                        val currentTrackState = if (isOfflineMode) offlineStates[track.id] else null
                        val singleProgress = trackProgress[track.id] ?: 0f
                        val formatBadge = downloadedFormats[track.id]

                        val isRowActive = currentTrackState == TrackDownloadState.DOWNLOADING
                        val rowContainer by animateColorAsState(
                            targetValue = when {
                                isRowActive -> colors.secondaryContainer.copy(alpha = 0.55f)
                                currentTrackState == TrackDownloadState.FAILED -> colors.errorContainer.copy(alpha = 0.28f)
                                else -> colors.surfaceContainerHigh.copy(alpha = 0.72f)
                            },
                            label = "rowTint"
                        )

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = rowContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colors.onSurfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier.width(28.dp)
                                    )

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = track.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = track.artist,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    when {
                                        isRowActive -> {
                                            Surface(
                                                shape = CircleShape,
                                                color = colors.tertiaryContainer
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(10.dp),
                                                        strokeWidth = 1.8.dp,
                                                        color = colors.onTertiaryContainer
                                                    )
                                                    Text(
                                                        text = if (singleProgress > 0.02f) "${(singleProgress * 100).toInt()}%" else "Загрузка",
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold
                                                        ),
                                                        color = colors.onTertiaryContainer
                                                    )
                                                }
                                            }
                                        }
                                        currentTrackState == TrackDownloadState.PAUSED -> {
                                            Surface(
                                                shape = CircleShape,
                                                color = colors.tertiaryContainer
                                            ) {
                                                Text(
                                                    text = "Пауза",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    ),
                                                    color = colors.onTertiaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        currentTrackState == TrackDownloadState.FAILED -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = colors.errorContainer
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.ErrorOutline,
                                                            contentDescription = null,
                                                            tint = colors.onErrorContainer,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Text(
                                                            text = "Ошибка",
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold
                                                            ),
                                                            color = colors.onErrorContainer
                                                        )
                                                    }
                                                }
                                                if (isOfflineMode) {
                                                    ExpressiveFilledTonalIconButton(
                                                        onClick = {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            OfflineDownloadManager.retrySingleTrack(context, track)
                                                        },
                                                        modifier = Modifier.size(28.dp),
                                                        restingCorner = 14.dp,
                                                        pressedCorner = 8.dp
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Refresh,
                                                            contentDescription = "Повторить",
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        isDownloaded || currentTrackState == TrackDownloadState.COMPLETED -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = colors.primaryContainer
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.CheckCircle,
                                                            contentDescription = null,
                                                            tint = colors.onPrimaryContainer,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Text(
                                                            text = if (isOfflineMode && !formatBadge.isNullOrBlank()) formatBadge else "Готово",
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold
                                                            ),
                                                            color = colors.onPrimaryContainer
                                                        )
                                                    }
                                                }
                                                if (isOfflineMode) {
                                                    ExpressiveIconButton(
                                                        onClick = {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            OfflineDownloadManager.deleteSingleTrack(context, track.id)
                                                        },
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.DeleteOutline,
                                                            contentDescription = "Удалить с устройства",
                                                            tint = colors.onSurfaceVariant,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        else -> {
                                            Surface(
                                                shape = CircleShape,
                                                color = colors.surfaceContainerHighest
                                            ) {
                                                Text(
                                                    text = if (currentTrackState == TrackDownloadState.QUEUED) "В очереди" else "Не скачан",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = colors.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                AnimatedVisibility(visible = isRowActive && singleProgress > 0f) {
                                    Column {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        LinearProgressIndicator(
                                            progress = { singleProgress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(CircleShape),
                                            color = colors.primary,
                                            trackColor = colors.surfaceContainerHighest
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            ExpressiveFilledTonalButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                restingCorner = 24.dp,
                pressedCorner = 12.dp
            ) {
                Text(
                    text = if (effectiveIsDownloading) "Свернуть в фон" else "Закрыть",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ExpressiveInfoChip(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = CircleShape,
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ExpressiveWavyProgressBar(
    progress: Float,
    isAnimating: Boolean,
    activeColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    val shouldRun = isAnimating && clamped > 0.01f && clamped < 0.995f
    var phase by remember { mutableFloatStateOf(0f) }
    val twoPi = (2.0 * PI).toFloat()
    val angularSpeed = twoPi / 1.2f

    LaunchedEffect(shouldRun) {
        if (!shouldRun) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                if (lastNanos != 0L) {
                    val dt = (nanos - lastNanos) / 1_000_000_000f
                    if (dt in 0f..0.1f) {
                        phase = (phase + dt * angularSpeed) % twoPi
                    }
                }
                lastNanos = nanos
            }
        }
    }
    val waveAmplitudeFactor by animateFloatAsState(
        targetValue = if (shouldRun) 1f else 0f,
        animationSpec = org.akanework.gramophone.ui.theme.SalvationMotion.defaultSpatialFloat(),
        label = "waveAmp"
    )
    val wavePath = remember { Path() }

    Canvas(modifier = modifier) {
        val strokeWidth = 5.dp.toPx()
        val centerY = size.height / 2f
        val startX = strokeWidth / 2f
        val endX = (size.width - strokeWidth / 2f).coerceAtLeast(startX)
        val totalSpan = endX - startX
        val activeEndX = startX + totalSpan * clamped

        // Inactive track
        val trackStart = if (clamped > 0.01f) (activeEndX + 6.dp.toPx()).coerceAtMost(endX) else startX
        if (trackStart < endX) {
            drawLine(
                color = trackColor,
                start = Offset(trackStart, centerY),
                end = Offset(endX, centerY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }

        // M3 Expressive stop indicator dot at track end
        if (clamped < 0.99f) {
            drawCircle(
                color = activeColor.copy(alpha = 0.7f),
                radius = strokeWidth / 2.2f,
                center = Offset(endX, centerY)
            )
        }

        // Active wavy / calm pill segment
        if (clamped > 0.005f) {
            val amplitude = 3.5.dp.toPx() * waveAmplitudeFactor
            if (amplitude < 0.25f) {
                drawLine(
                    color = activeColor,
                    start = Offset(startX, centerY),
                    end = Offset(activeEndX, centerY),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
            } else {
                val wavelengthPx = 28.dp.toPx()
                val stepPx = 3f
                wavePath.rewind()
                var x = startX
                var first = true
                while (x <= activeEndX) {
                    val dist = x - startX
                    val edgeEnv = minOf(dist / 12f, (activeEndX - x) / 12f, 1f).coerceAtLeast(0f)
                    val y = centerY + sin((dist / wavelengthPx) * 2.0 * PI + phase).toFloat() * amplitude * edgeEnv
                    if (first) {
                        wavePath.moveTo(x, y)
                        first = false
                    } else {
                        wavePath.lineTo(x, y)
                    }
                    x += stepPx
                }
                wavePath.lineTo(activeEndX, centerY)
                drawPath(
                    path = wavePath,
                    color = activeColor,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }
}

private fun formatBytesSize(bytes: Long): String {
    if (bytes <= 0L) return "0 МБ"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format("%.2f ГБ", gb)
        mb >= 1.0 -> String.format("%.1f МБ", mb)
        else -> String.format("%.0f КБ", kb)
    }
}

private fun formatSpeed(bytesPerSec: Long): String {
    val mb = bytesPerSec / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format("%.1f МБ/с", mb) else String.format("%.0f КБ/с", bytesPerSec / 1024.0)
}

private fun formatEtaShort(seconds: Int): String {
    if (seconds <= 0) return ""
    val mins = seconds / 60
    val secs = seconds % 60
    return when {
        mins >= 60 -> "${mins / 60} ч ${mins % 60} мин"
        mins > 0 -> "$mins мин"
        else -> "$secs сек"
    }
}
