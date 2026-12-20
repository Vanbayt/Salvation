package org.akanework.gramophone.ui.components.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import org.akanework.gramophone.ui.components.motion.expressiveClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import org.akanework.gramophone.logic.api.Track

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionBottomSheet(
    track: Track,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onGoToArtist: () -> Unit,
    onGoToAlbum: () -> Unit,
    onDismiss: () -> Unit,
    onStartRadio: (() -> Unit)? = null,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
) {
    val coroutineScope = rememberCoroutineScope()
    val dismissSmoothly: (() -> Unit) -> Unit = { afterDismiss ->
        coroutineScope.launch {
            sheetState.hide()
            onDismiss()
            afterDismiss()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            // Заголовок с миниатюрой трека и метаданными
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val coverUrl = track.cover?.let {
                        if (it.startsWith("/")) "http://185.196.41.31$it" else it
                    }

                    if (!coverUrl.isNullOrEmpty()) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                    val isLossless = org.akanework.gramophone.logic.lossless.LosslessStateManager.rememberIsTrackLossless(track.id, track.is_lossless)
                    if (isLossless) {
                        AudioQualityBadge(text = "FLAC")
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = track.artist + (if (!track.album.isNullOrBlank()) " • ${track.album}" else ""),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Список действий в Expressive стиле
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val isLossless = org.akanework.gramophone.logic.lossless.LosslessStateManager.rememberIsTrackLossless(track.id, track.is_lossless)
            val context = androidx.compose.ui.platform.LocalContext.current

            if (isLossless) {
                SongActionItem(
                    iconRes = org.akanework.gramophone.R.drawable.ic_check_circle,
                    title = "Качество: Lossless FLAC ✓",
                    onClick = {}
                )
            } else {
                SongActionItem(
                    iconRes = org.akanework.gramophone.R.drawable.ic_download,
                    title = "Загрузить в FLAC",
                    onClick = {
                        dismissSmoothly {
                            org.akanework.gramophone.logic.lossless.FlacDownloadManager.downloadTrack(context, track.id, track.title)
                        }
                    }
                )
            }

            SongActionItem(
                icon = Icons.Rounded.Radio,
                title = "Радио по треку",
                onClick = {
                    dismissSmoothly {
                        if (onStartRadio != null) {
                            onStartRadio()
                        } else {
                            var ctx: android.content.Context? = context
                            var mainAct: org.akanework.gramophone.ui.MainActivity? = null
                            while (ctx is android.content.ContextWrapper) {
                                if (ctx is org.akanework.gramophone.ui.MainActivity) {
                                    mainAct = ctx
                                    break
                                }
                                ctx = ctx.baseContext
                            }
                            val player = mainAct?.getPlayer()
                            org.akanework.gramophone.logic.utils.WaveManager.startTrackRadio(
                                context,
                                player,
                                track.id,
                                track.artist,
                                track.title,
                                track.cover
                            )
                        }
                    }
                }
            )

            SongActionItem(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                title = "Включить следующим",
                onClick = { dismissSmoothly(onPlayNext) }
            )

            SongActionItem(
                icon = Icons.Rounded.PlayArrow,
                title = "Добавить в очередь",
                onClick = { dismissSmoothly(onAddToQueue) }
            )

            SongActionItem(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                title = "Добавить в плейлист",
                onClick = { dismissSmoothly(onAddToPlaylist) }
            )

            if (!track.artistId.isNullOrBlank()) {
                SongActionItem(
                    icon = Icons.Rounded.Person,
                    title = "Перейти к исполнителю",
                    onClick = { dismissSmoothly(onGoToArtist) }
                )
            }

            if (!track.albumId.isNullOrBlank()) {
                SongActionItem(
                    icon = Icons.Rounded.Album,
                    title = "Перейти к альбому",
                    onClick = { dismissSmoothly(onGoToAlbum) }
                )
            }
        }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SongActionItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconRes: Int? = null
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .expressiveClickable(pressedScale = 0.965f, enableHaptic = true, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.4f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                } else if (iconRes != null) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(iconRes),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
