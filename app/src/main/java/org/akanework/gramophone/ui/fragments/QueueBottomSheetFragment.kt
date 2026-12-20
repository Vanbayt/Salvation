package org.akanework.gramophone.ui.fragments

import org.akanework.gramophone.ui.components.motion.ExpressiveFilledTonalIconButton

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.components.library.AudioQualityBadge
import org.akanework.gramophone.ui.components.library.MiniEqualizerIndicator
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

import android.widget.Toast
import org.akanework.gramophone.ui.components.PillSegmentButton
import org.akanework.gramophone.ui.components.PillPosition
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd

class QueueBottomSheetFragment : BottomSheetDialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(viewLifecycleOwner))
            setContent {
                org.akanework.gramophone.ui.theme.AppTheme {
                    val activity = requireActivity() as MainActivity
                    val player = activity.getPlayer()

                    var currentMediaIndex by remember { mutableIntStateOf(player?.currentMediaItemIndex ?: -1) }
                    var isPlaying by remember { mutableStateOf(player?.isPlaying ?: false) }
                    var mediaItemCount by remember { mutableIntStateOf(player?.mediaItemCount ?: 0) }
                    var isShuffle by remember { mutableStateOf(player?.shuffleModeEnabled == true) }
                    var repeatMode by remember { mutableIntStateOf(player?.repeatMode ?: Player.REPEAT_MODE_OFF) }

                    // Live Player Listener
                    DisposableEffect(player) {
                        if (player == null) return@DisposableEffect onDispose {}
                        val listener = object : Player.Listener {
                            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                                currentMediaIndex = player.currentMediaItemIndex
                                mediaItemCount = player.mediaItemCount
                            }

                            override fun onIsPlayingChanged(playing: Boolean) {
                                isPlaying = playing
                            }

                            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                                currentMediaIndex = player.currentMediaItemIndex
                                mediaItemCount = player.mediaItemCount
                            }

                            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                                isShuffle = shuffleModeEnabled
                            }

                            override fun onRepeatModeChanged(newRepeatMode: Int) {
                                repeatMode = newRepeatMode
                            }
                        }
                        player.addListener(listener)
                        onDispose { player.removeListener(listener) }
                    }

                    val currentItem = player?.currentMediaItem
                    val playingFrom = remember(currentItem) {
                        val meta = currentItem?.mediaMetadata
                        val fromExtra = meta?.extras?.getString("PLAYING_FROM")
                        val album = meta?.albumTitle?.toString()?.takeIf { it.isNotBlank() }
                        when {
                            !fromExtra.isNullOrBlank() && fromExtra != "Очередь" -> fromExtra
                            fromExtra == "Очередь" && album != null -> "Очередь ($album)"
                            !fromExtra.isNullOrBlank() -> fromExtra
                            album != null -> "Альбом: $album"
                            else -> "Медиатека"
                        }
                    }

                    val allItems = remember(currentMediaIndex, mediaItemCount) {
                        val list = mutableListOf<MediaItem>()
                        if (player != null) {
                            for (i in 0 until player.mediaItemCount) {
                                list.add(player.getMediaItemAt(i))
                            }
                        }
                        list
                    }

                    QueueScreenContent(
                        items = allItems,
                        currentIndex = currentMediaIndex,
                        isPlaying = isPlaying,
                        playingFrom = playingFrom,
                        isShuffle = isShuffle,
                        repeatMode = repeatMode,
                        onToggleShuffle = {
                            val p = player
                            if (p != null) {
                                val next = org.akanework.gramophone.logic.utils.ShuffleUtils.toggleShuffle(p, requireContext())
                                isShuffle = next
                            }
                        },
                        onToggleRepeat = {
                            val next = when (player?.repeatMode) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                            player?.repeatMode = next
                            repeatMode = next
                        },
                        onSavePlaylist = {
                            val trackIds = allItems.mapNotNull { it.mediaId.toIntOrNull() }
                            if (trackIds.isNotEmpty()) {
                                val context = requireContext()
                                val title = "Очередь ${java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date())}"
                                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                                    try {
                                        val api = org.akanework.gramophone.logic.api.NetworkClient.getApi(context)
                                        val resp = api.createPlaylist(org.akanework.gramophone.logic.api.PlaylistCreateRequest(title = title)).execute()
                                        if (resp.isSuccessful && resp.body() != null) {
                                            val plId = resp.body()!!.id
                                            for (tId in trackIds) {
                                                try {
                                                    api.addTrackToPlaylist(plId, org.akanework.gramophone.logic.api.PlaylistTrackAddRequest(tId)).execute()
                                                } catch (_: Exception) {}
                                            }
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                                Toast.makeText(context, "Сохранено в плейлист «$title»", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    } catch (e: Exception) {
                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                            Toast.makeText(context, "Ошибка сохранения плейлиста", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            } else {
                                Toast.makeText(requireContext(), "Нет треков для сохранения", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onClose = { dismiss() },
                        onItemClick = { index ->
                            player?.seekToDefaultPosition(index)
                            player?.play()
                        },
                        onMoveMediaItem = { fromIndex, toIndex ->
                            if (player != null && fromIndex in 0 until player.mediaItemCount && toIndex in 0 until player.mediaItemCount) {
                                player.moveMediaItem(fromIndex, toIndex)
                            }
                        },
                        onRemoveItem = { index ->
                            if (player != null && index in 0 until player.mediaItemCount) {
                                player.removeMediaItem(index)
                            }
                        },
                        onClearQueue = {
                            player?.clearMediaItems()
                            dismiss()
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? BottomSheetDialog
        val bottomSheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        bottomSheet?.let {
            val behavior = BottomSheetBehavior.from(it)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
            it.layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
            val displayMetrics = resources.displayMetrics
            val screenWidthDp = displayMetrics.widthPixels / displayMetrics.density
            if (screenWidthDp > 600) {
                it.layoutParams.width = (640 * displayMetrics.density).toInt()
            }
            it.requestLayout()
            it.setBackgroundResource(android.R.color.transparent)
        }
    }
}

private data class QueueTrack(
    val originalIndex: Int,
    val mediaItem: MediaItem
)

@Composable
fun DesktopQueueView(
    player: Player?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (player == null) return
    var currentMediaIndex by remember { mutableIntStateOf(player.currentMediaItemIndex) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var mediaItemCount by remember { mutableIntStateOf(player.mediaItemCount) }
    var isShuffle by remember { mutableStateOf(player.shuffleModeEnabled) }
    var repeatMode by remember { mutableIntStateOf(player.repeatMode) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentMediaIndex = player.currentMediaItemIndex
                mediaItemCount = player.mediaItemCount
            }
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                currentMediaIndex = player.currentMediaItemIndex
                mediaItemCount = player.mediaItemCount
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                isShuffle = shuffleModeEnabled
            }
            override fun onRepeatModeChanged(newRepeatMode: Int) {
                repeatMode = newRepeatMode
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    val currentItem = player.currentMediaItem
    val playingFrom = remember(currentItem) {
        val meta = currentItem?.mediaMetadata
        val fromExtra = meta?.extras?.getString("PLAYING_FROM")
        val album = meta?.albumTitle?.toString()?.takeIf { it.isNotBlank() }
        when {
            !fromExtra.isNullOrBlank() && fromExtra != "Очередь" -> fromExtra
            fromExtra == "Очередь" && album != null -> "Очередь ($album)"
            !fromExtra.isNullOrBlank() -> fromExtra
            album != null -> "Альбом: $album"
            else -> "Медиатека"
        }
    }

    val allItems = remember(currentMediaIndex, mediaItemCount) {
        val list = mutableListOf<MediaItem>()
        for (i in 0 until player.mediaItemCount) {
            list.add(player.getMediaItemAt(i))
        }
        list
    }

    QueueScreenContent(
        items = allItems,
        currentIndex = currentMediaIndex,
        isPlaying = isPlaying,
        playingFrom = playingFrom,
        isShuffle = isShuffle,
        repeatMode = repeatMode,
        onToggleShuffle = {
            val next = org.akanework.gramophone.logic.utils.ShuffleUtils.toggleShuffle(player, null)
            isShuffle = next
        },
        onToggleRepeat = {
            val next = when (player.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            player.repeatMode = next
            repeatMode = next
        },
        onSavePlaylist = {
            // Desktop save playlist
        },
        onClose = onClose,
        onItemClick = { targetIndex ->
            player.seekTo(targetIndex, 0L)
            player.play()
        },
        onMoveMediaItem = { from, to ->
            player.moveMediaItem(from, to)
        },
        onRemoveItem = { removeIndex ->
            player.removeMediaItem(removeIndex)
        },
        onClearQueue = {
            val cur = player.currentMediaItemIndex
            if (cur in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(cur)
                player.clearMediaItems()
                player.setMediaItem(item)
            }
        }
    )
}

@Composable
private fun QueueScreenContent(
    items: List<MediaItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    playingFrom: String,
    isShuffle: Boolean,
    repeatMode: Int,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onSavePlaylist: () -> Unit,
    onClose: () -> Unit,
    onItemClick: (Int) -> Unit,
    onMoveMediaItem: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onClearQueue: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    // Local mutable list for smooth reordering animations
    val localUpNext = remember(items, currentIndex) {
        mutableStateListOf<QueueTrack>().apply {
            if (currentIndex in items.indices && currentIndex + 1 < items.size) {
                for (i in (currentIndex + 1) until items.size) {
                    add(QueueTrack(i, items[i]))
                }
            }
        }
    }

    val reorderableState = rememberReorderableLazyListState(
        lazyListState = listState,
        onMove = { from, to ->
            val fromKey = from.key.toString()
            val toKey = to.key.toString()

            if (fromKey.startsWith("up_next_") && toKey.startsWith("up_next_")) {
                val fromIdx = localUpNext.indexOfFirst { "up_next_${it.originalIndex}_${it.mediaItem.mediaId}" == fromKey }
                val toIdx = localUpNext.indexOfFirst { "up_next_${it.originalIndex}_${it.mediaItem.mediaId}" == toKey }

                if (fromIdx != -1 && toIdx != -1 && fromIdx != toIdx) {
                    val fromGlobal = localUpNext[fromIdx].originalIndex
                    val toGlobal = localUpNext[toIdx].originalIndex

                    val item = localUpNext.removeAt(fromIdx)
                    localUpNext.add(toIdx, item)

                    onMoveMediaItem(fromGlobal, toGlobal)
                }
            }
        }
    )

    val currentItem = items.getOrNull(currentIndex)
    val historyItems = remember(items, currentIndex) {
        if (currentIndex in 1..items.size) {
            items.subList(0, currentIndex).mapIndexed { idx, mediaItem ->
                QueueTrack(idx, mediaItem)
            }
        } else emptyList()
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = 640.dp),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = colors.surfaceContainerLow,
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            // Drag Handle
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.onSurfaceVariant.copy(alpha = 0.35f))
            )

            // Header Row (Заголовок, источник и кнопка закрытия)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Очередь",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Black,
                            fontSize = 26.sp,
                            letterSpacing = (-0.5).sp
                        ),
                        color = colors.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainerHighest.copy(alpha = 0.6f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Из: $playingFrom",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.5.sp
                                ),
                                color = colors.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                ExpressiveFilledTonalIconButton(
                    onClick = onClose,
                    restingCorner = 21.dp,
                    pressedCorner = 11.dp,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = colors.surfaceContainerHigh,
                        contentColor = colors.onSurfaceVariant
                    ),
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Закрыть очередь",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 1. Первый ряд тулбара: Режимы воспроизведения [ Перемешать | Повтор ]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val shuffleBg by animateColorAsState(
                    if (isShuffle) colors.primaryContainer else colors.surfaceContainerHigh,
                    org.akanework.gramophone.ui.theme.SalvationMotion.fastEffectsColor(), label = "qShufBg"
                )
                val shuffleFg by animateColorAsState(
                    if (isShuffle) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    org.akanework.gramophone.ui.theme.SalvationMotion.fastEffectsColor(), label = "qShufFg"
                )
                PillSegmentButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleShuffle()
                    },
                    position = PillPosition.START,
                    containerColor = shuffleBg,
                    contentColor = shuffleFg,
                    modifier = Modifier.weight(1f),
                    width = null,
                    height = 40.dp,
                    cornerRadius = 20.dp,
                    innerRadius = 5.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = "Перемешать", modifier = Modifier.size(18.dp))
                        Text(
                            text = "Перемешать",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                            maxLines = 1
                        )
                    }
                }

                val isLoop = repeatMode != Player.REPEAT_MODE_OFF
                val loopBg by animateColorAsState(
                    if (isLoop) colors.secondaryContainer else colors.surfaceContainerHigh,
                    org.akanework.gramophone.ui.theme.SalvationMotion.fastEffectsColor(), label = "qLoopBg"
                )
                val loopFg by animateColorAsState(
                    if (isLoop) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    org.akanework.gramophone.ui.theme.SalvationMotion.fastEffectsColor(), label = "qLoopFg"
                )
                PillSegmentButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleRepeat()
                    },
                    position = PillPosition.END,
                    containerColor = loopBg,
                    contentColor = loopFg,
                    modifier = Modifier.weight(1f),
                    width = null,
                    height = 40.dp,
                    cornerRadius = 20.dp,
                    innerRadius = 5.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = "Повтор",
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (repeatMode == Player.REPEAT_MODE_ONE) "Повтор 1" else "Повтор",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                            maxLines = 1
                        )
                    }
                }
            }

            // 2. Второй ряд тулбара: Действия с очередью [ К текущему | В плейлист | Очистить ]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hasLocate = currentIndex >= 0
                if (hasLocate) {
                    PillSegmentButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            coroutineScope.launch {
                                listState.animateScrollToItem(0)
                            }
                        },
                        position = PillPosition.START,
                        containerColor = colors.surfaceContainerHigh,
                        contentColor = colors.primary,
                        modifier = Modifier.weight(0.9f),
                        width = null,
                        height = 40.dp,
                        cornerRadius = 20.dp,
                        innerRadius = 5.dp
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = "К текущему треку", modifier = Modifier.size(17.dp))
                            Text(
                                text = "Текущий",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                                maxLines = 1
                            )
                        }
                    }
                }

                PillSegmentButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSavePlaylist()
                    },
                    position = if (hasLocate) PillPosition.MIDDLE else PillPosition.START,
                    containerColor = colors.surfaceContainerHigh,
                    contentColor = colors.onSurface,
                    modifier = Modifier.weight(1.1f),
                    width = null,
                    height = 40.dp,
                    cornerRadius = 20.dp,
                    innerRadius = 5.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Сохранить", modifier = Modifier.size(17.dp))
                        Text(
                            text = "В плейлист",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                            maxLines = 1
                        )
                    }
                }

                PillSegmentButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onClearQueue()
                    },
                    position = PillPosition.END,
                    containerColor = colors.surfaceContainerHigh,
                    contentColor = colors.error,
                    modifier = Modifier.weight(1.1f),
                    width = null,
                    height = 40.dp,
                    cornerRadius = 20.dp,
                    innerRadius = 5.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Очистить", modifier = Modifier.size(17.dp))
                        Text(
                            text = "Очистить",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            HorizontalDivider(
                color = colors.outlineVariant.copy(alpha = 0.25f),
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Очередь пуста",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // 1. СЕЙЧАС ИГРАЕТ (Выразительная Bento-карточка)
                    if (currentItem != null) {
                        item(key = "current_playing_track_${currentItem.mediaId}") {
                            NowPlayingQueueCard(
                                mediaItem = currentItem,
                                isPlaying = isPlaying,
                                playingFrom = playingFrom,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onClose()
                                }
                            )
                        }

                        item(key = "divider_after_now_playing") {
                            HorizontalDivider(
                                color = colors.outlineVariant.copy(alpha = 0.2f),
                                modifier = Modifier.padding(vertical = 4.dp, horizontal = 4.dp)
                            )
                        }
                    }

                    // 2. ДАЛЕЕ В ОЧЕРЕДИ
                    if (localUpNext.isNotEmpty()) {
                        item(key = "header_up_next") {
                            Spacer(modifier = Modifier.height(8.dp))
                            QueueSectionHeader(
                                title = "ДАЛЕЕ В ОЧЕРЕДИ",
                                badgeText = "${localUpNext.size}"
                            )
                        }

                        itemsIndexed(
                            items = localUpNext,
                            key = { _, item -> "up_next_${item.originalIndex}_${item.mediaItem.mediaId}" }
                        ) { index, item ->
                            ReorderableItem(
                                state = reorderableState,
                                key = "up_next_${item.originalIndex}_${item.mediaItem.mediaId}"
                            ) { isDragging ->
                                val scale = animateFloatAsState(
                                    targetValue = if (isDragging) 1.03f else 1f,
                                    animationSpec = org.akanework.gramophone.ui.theme.SalvationMotion.fastSpatialFloat(),
                                    label = "queueDragScale"
                                )
                                val dragElev = animateDpAsState(
                                    targetValue = if (isDragging) 10.dp else 0.dp,
                                    animationSpec = org.akanework.gramophone.ui.theme.SalvationMotion.fastSpatialDp(),
                                    label = "queueDragElev"
                                )

                                QueueTrackItem(
                                    mediaItem = item.mediaItem,
                                    positionNumber = index + 1,
                                    isHistory = false,
                                    modifier = Modifier.graphicsLayer {
                                        val s = scale.value
                                        scaleX = s
                                        scaleY = s
                                        shadowElevation = dragElev.value.coerceAtLeast(0.dp).toPx()
                                    },
                                    dragHandle = {
                                        Box(
                                            modifier = Modifier
                                                .draggableHandle(
                                                    onDragStarted = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    },
                                                    onDragStopped = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    }
                                                )
                                                .padding(6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DragIndicator,
                                                contentDescription = "Drag to reorder",
                                                tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    },
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onItemClick(item.originalIndex)
                                    },
                                    onRemove = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onRemoveItem(item.originalIndex)
                                    }
                                )
                            }
                        }
                    }

                    // 3. РАНЕЕ ПРОСЛУШАНО
                    if (historyItems.isNotEmpty()) {
                        item(key = "header_history") {
                            Spacer(modifier = Modifier.height(8.dp))
                            QueueSectionHeader(
                                title = "РАНЕЕ ПРОСЛУШАНО",
                                badgeText = "${historyItems.size}"
                            )
                        }

                        itemsIndexed(
                            items = historyItems,
                            key = { _, item -> "history_${item.originalIndex}_${item.mediaItem.mediaId}" }
                        ) { _, item ->
                            QueueTrackItem(
                                mediaItem = item.mediaItem,
                                positionNumber = null,
                                isHistory = true,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onItemClick(item.originalIndex)
                                },
                                onRemove = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onRemoveItem(item.originalIndex)
                                }
                            )
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(40.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueSectionHeader(
    title: String,
    badgeText: String? = null
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                fontSize = 11.5.sp
            ),
            color = colors.primary
        )

        if (badgeText != null) {
            Surface(
                shape = CircleShape,
                color = colors.primaryContainer.copy(alpha = 0.6f)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp
                    ),
                    color = colors.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun NowPlayingQueueCard(
    mediaItem: MediaItem,
    isPlaying: Boolean,
    playingFrom: String,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val meta = mediaItem.mediaMetadata
    val title = meta.title?.toString() ?: "Неизвестный трек"
    val artist = meta.artist?.toString() ?: "Неизвестный артист"
    val album = meta.albumTitle?.toString() ?: ""
    val trackId = meta.extras?.getString("TRACK_ID") ?: ""
    val isLosslessExtra = meta.extras?.getBoolean("IS_LOSSLESS", false) ?: false
    val isLossless = org.akanework.gramophone.logic.lossless.LosslessStateManager.rememberIsTrackLossless(trackId, isLosslessExtra)

    val originalUri = meta.artworkUri?.toString() ?: ""
    val coverUrl = org.akanework.gramophone.logic.utils.CoverUtils.upgradeCoverQuality(
        org.akanework.gramophone.logic.utils.CoverUtils.getBestCover(
            originalUri,
            org.akanework.gramophone.logic.utils.exoplayer.ClientTrackResolver.getTrackCover(trackId)
        )
    ) ?: ""

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(1.2.dp, colors.primary.copy(alpha = 0.35f)),
        tonalElevation = 3.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Обложка с эквалайзером
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (coverUrl.isNotEmpty()) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        MiniEqualizerIndicator(
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Surface(
                    shape = CircleShape,
                    color = colors.primary.copy(alpha = 0.14f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.primary)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "СЕЙЧАС ИГРАЕТ • $playingFrom",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = 9.5.sp,
                                letterSpacing = 0.6.sp
                            ),
                            color = colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.5.sp
                        ),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (isLossless) {
                        AudioQualityBadge(text = "FLAC")
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = artist + (if (album.isNotBlank()) " • $album" else ""),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    ),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                imageVector = if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun QueueTrackItem(
    mediaItem: MediaItem,
    positionNumber: Int?,
    isHistory: Boolean,
    modifier: Modifier = Modifier,
    dragHandle: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val meta = mediaItem.mediaMetadata
    val title = meta.title?.toString() ?: "Неизвестный трек"
    val artist = meta.artist?.toString() ?: "Неизвестный артист"
    val album = meta.albumTitle?.toString() ?: ""
    val trackId = mediaItem.mediaId.ifEmpty { meta.extras?.getString("TRACK_ID") ?: "" }
    val isLosslessExtra = meta.extras?.getBoolean("IS_LOSSLESS", false) ?: false
    val isLossless = org.akanework.gramophone.logic.lossless.LosslessStateManager.rememberIsTrackLossless(trackId, isLosslessExtra)

    val originalUri = meta.artworkUri?.toString() ?: ""
    val coverUrl = org.akanework.gramophone.logic.utils.CoverUtils.upgradeCoverQuality(
        org.akanework.gramophone.logic.utils.CoverUtils.getBestCover(
            originalUri,
            org.akanework.gramophone.logic.utils.exoplayer.ClientTrackResolver.getTrackCover(trackId)
        )
    ) ?: ""

    val containerColor = if (isHistory) {
        colors.surfaceContainerHighest.copy(alpha = 0.35f)
    } else {
        colors.surfaceContainerHighest.copy(alpha = 0.55f)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Номер позиции или иконка истории
            if (positionNumber != null) {
                Box(
                    modifier = Modifier.width(22.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = "$positionNumber",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        ),
                        color = colors.primary
                    )
                }
            } else if (isHistory) {
                Box(
                    modifier = Modifier.width(22.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Обложка
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(colors.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (coverUrl.isNotEmpty()) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Название и артист
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp
                        ),
                        color = if (isHistory) colors.onSurface.copy(alpha = 0.7f) else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (isLossless) {
                        AudioQualityBadge(text = "FLAC")
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = artist + (if (album.isNotBlank()) " • $album" else ""),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = colors.onSurfaceVariant.copy(alpha = if (isHistory) 0.6f else 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Ручка перетаскивания (Drag Handle)
            if (dragHandle != null) {
                dragHandle()
            }

            // Кнопка удаления из очереди
            ExpressiveFilledTonalIconButton(
                onClick = onRemove,
                restingCorner = 18.dp,
                pressedCorner = 10.dp,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = colors.onSurfaceVariant.copy(alpha = 0.6f)
                ),
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove from Queue",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}