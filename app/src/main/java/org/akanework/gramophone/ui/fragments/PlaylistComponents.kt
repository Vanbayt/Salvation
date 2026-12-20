package org.akanework.gramophone.ui.fragments

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.api.Playlist // <-- Вот он, наш Плейлист!

@Composable
fun PlaylistCover(
    playlist: Playlist,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .aspectRatio(1f) // Всегда квадратный
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        when {
            // 1. Есть кастомная обложка пользователя
            !playlist.coverUrl.isNullOrEmpty() -> {
                val req = remember(playlist.coverUrl, context) {
                    ImageRequest.Builder(context).data(playlist.coverUrl).crossfade(220).build()
                }
                AsyncImage(
                    model = req,
                    contentDescription = playlist.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // 2. Нет кастомной, но есть треки (рисуем коллаж)
            playlist.autoCovers.isNotEmpty() -> {
                val covers = playlist.autoCovers.take(4) // Берем максимум 4

                if (covers.size == 1) {
                    // Если только 1 трек - рисуем его на весь квадрат
                    val req = remember(covers[0], context) {
                        ImageRequest.Builder(context).data(covers[0]).crossfade(220).build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // Рисуем сетку 2x2
                    val reqs = remember(covers, context) {
                        List(4) { i ->
                            covers.getOrNull(i)?.let { url ->
                                ImageRequest.Builder(context).data(url).crossfade(220).build()
                            }
                        }
                    }
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(modifier = Modifier.weight(1f)) {
                            AsyncImage(model = reqs[0], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxHeight())
                            AsyncImage(model = reqs[1], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxHeight())
                        }
                        Row(modifier = Modifier.weight(1f)) {
                            AsyncImage(model = reqs[2], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxHeight())
                            AsyncImage(model = reqs[3], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
            }
            // 3. Плейлист абсолютно пустой
            else -> {
                Icon(
                    painter = painterResource(id = R.drawable.ic_library),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(48.dp)
                )
            }
        }

        // Золотистый угловой бейдж FLAC
        val isFlac = org.akanework.gramophone.logic.lossless.LosslessStateManager.isPlaylistLossless(playlist.id)
        if (isFlac) {
            androidx.compose.material3.Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                shape = RoundedCornerShape(6.dp),
                color = androidx.compose.ui.graphics.Color(0xFF1E1B18).copy(alpha = 0.88f),
                border = androidx.compose.foundation.BorderStroke(0.5.dp, androidx.compose.ui.graphics.Color(0xFFD4AF37).copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check_circle),
                        contentDescription = null,
                        tint = androidx.compose.ui.graphics.Color(0xFFD4AF37),
                        modifier = Modifier.size(9.dp)
                    )
                    androidx.compose.material3.Text(
                        text = "FLAC",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.5.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Black,
                            letterSpacing = 0.5.sp
                        ),
                        color = androidx.compose.ui.graphics.Color(0xFFD4AF37)
                    )
                }
            }
        }
    }
}