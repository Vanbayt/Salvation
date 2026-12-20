package org.akanework.gramophone.ui.components.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import org.akanework.gramophone.logic.api.Track
import org.akanework.gramophone.ui.components.motion.DynamicUniformRoundedShape
import org.akanework.gramophone.ui.components.motion.ExpressiveIconButton
import org.akanework.gramophone.ui.components.motion.ExpressiveLikeButton
import org.akanework.gramophone.ui.components.motion.expressiveCombinedClickable
import org.akanework.gramophone.ui.theme.SalvationMotion

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EnhancedSongListItem(
    track: Track,
    isPlaying: Boolean,
    isCurrentTrack: Boolean = false,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    selectionIndex: Int? = null,
    showCover: Boolean = true,
    coverSize: Dp = 52.dp,
    onTrackClick: () -> Unit,
    onLongPress: () -> Unit = {},
    onMoreClick: () -> Unit = {},
    onLikeClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }

    // 1. Zero-allocation morphing card: 16.dp -> 50.dp (capsule-pill) when playing
    val animatedCornerRadius = animateDpAsState(
        targetValue = if (isCurrentTrack) 50.dp else 16.dp,
        animationSpec = SalvationMotion.defaultSpatialDp(),
        label = "itemCornerRadius"
    )

    // 2. Zero-allocation morphing cover: 12.dp -> 50.dp (circle) when playing
    val animatedCoverRadius = animateDpAsState(
        targetValue = if (isCurrentTrack) 50.dp else 12.dp,
        animationSpec = SalvationMotion.defaultSpatialDp(),
        label = "coverCornerRadius"
    )

    // 3. Spring micro-scale in Multi-Select mode (read in graphicsLayer)
    val itemScale = animateFloatAsState(
        targetValue = if (isSelected) 0.97f else 1f,
        animationSpec = SalvationMotion.fastSpatialFloat(),
        label = "itemScale"
    )

    val colors = MaterialTheme.colorScheme
    val targetContainerColor = when {
        isSelected -> colors.secondaryContainer
        isCurrentTrack -> colors.primaryContainer
        else -> colors.surfaceContainerHighest.copy(alpha = 0.5f)
    }

    val animatedContainerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = SalvationMotion.fastEffectsColor(),
        label = "containerColor"
    )

    val targetContentColor = when {
        isSelected -> colors.onSecondaryContainer
        isCurrentTrack -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    val animatedContentColor by animateColorAsState(
        targetValue = targetContentColor,
        animationSpec = SalvationMotion.fastEffectsColor(),
        label = "contentColor"
    )

    val borderAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = SalvationMotion.fastEffectsFloat(),
        label = "borderAlpha"
    )

    val itemShape = remember(animatedCornerRadius) { DynamicUniformRoundedShape(animatedCornerRadius) }
    val coverShape = remember(animatedCoverRadius) { DynamicUniformRoundedShape(animatedCoverRadius) }

    val borderModifier = if (borderAlpha > 0.01f) {
        Modifier.border(width = 2.dp, color = colors.primary.copy(alpha = borderAlpha), shape = itemShape)
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = itemScale.value
                scaleX = s
                scaleY = s
            }
            .then(borderModifier)
            .clip(itemShape)
            .expressiveCombinedClickable(
                pressedScale = 0.975f,
                enableHaptic = true,
                interactionSource = interactionSource,
                onClick = onTrackClick,
                onLongClick = onLongPress
            ),
        shape = itemShape,
        color = animatedContainerColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Cover / Multi-select animated badge
            if (showCover || (isSelectionMode && isSelected)) {
                Box(
                    modifier = Modifier.size(coverSize),
                    contentAlignment = Alignment.Center
                ) {
                    if (showCover) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(coverShape)
                                .background(colors.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            val coverUrl = remember(track.cover) {
                                org.akanework.gramophone.logic.utils.CoverUtils.resolveCoverUrl(track.cover)
                            }
                            if (!coverUrl.isNullOrEmpty()) {
                                val imageRequest = remember(coverUrl, context) {
                                    ImageRequest.Builder(context)
                                        .data(coverUrl)
                                        .crossfade(220)
                                        .build()
                                }
                                AsyncImage(
                                    model = imageRequest,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = isCurrentTrack && isPlaying && !(isSelectionMode && isSelected),
                                enter = fadeIn(SalvationMotion.fastEffectsFloat()),
                                exit = fadeOut(SalvationMotion.fastEffectsFloat())
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    MiniEqualizerIndicator(
                                        tint = Color.White,
                                        isPlaying = isPlaying,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isSelectionMode && isSelected,
                        enter = scaleIn(SalvationMotion.fastSpatialFloat(), initialScale = 0.55f) +
                            fadeIn(SalvationMotion.fastEffectsFloat()),
                        exit = scaleOut(SalvationMotion.fastSpatialFloat(), targetScale = 0.55f) +
                            fadeOut(SalvationMotion.fastEffectsFloat())
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(colors.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selectionIndex != null && selectionIndex > 0) {
                                Text(
                                    text = selectionIndex.toString(),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.onPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = colors.onPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Track info
            val isLossless = org.akanework.gramophone.logic.lossless.LosslessStateManager.rememberIsTrackLossless(track.id, track.is_lossless)
            val isDownloaded = org.akanework.gramophone.logic.offline.OfflineStateManager.rememberIsTrackDownloaded(track.id)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (isCurrentTrack) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 15.sp
                        ),
                        color = animatedContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    AnimatedVisibility(
                        visible = isDownloaded,
                        enter = scaleIn(SalvationMotion.fastSpatialFloat(), initialScale = 0.5f) +
                            fadeIn(SalvationMotion.fastEffectsFloat()),
                        exit = scaleOut(SalvationMotion.fastSpatialFloat(), targetScale = 0.5f) +
                            fadeOut(SalvationMotion.fastEffectsFloat())
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isCurrentTrack) colors.onPrimaryContainer.copy(alpha = 0.15f) else colors.primaryContainer.copy(alpha = 0.75f),
                            modifier = Modifier.size(17.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = androidx.compose.ui.res.painterResource(org.akanework.gramophone.R.drawable.ic_check_circle),
                                    contentDescription = "Скачан",
                                    tint = if (isCurrentTrack) colors.onPrimaryContainer else colors.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }

                    if (isLossless) {
                        AudioQualityBadge(text = "FLAC")
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = if (isCurrentTrack) animatedContentColor.copy(alpha = 0.8f) else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!track.album.isNullOrBlank()) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                        Text(
                            text = track.album,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = colors.onSurfaceVariant.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Like button with playful burst pop
            if (onLikeClick != null) {
                ExpressiveLikeButton(
                    isLiked = track.is_liked,
                    onClick = onLikeClick,
                    iconSize = 20.dp,
                    likedColor = colors.primary,
                    unlikedColor = colors.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(38.dp)
                )
            }

            // Context menu button
            ExpressiveIconButton(
                onClick = onMoreClick,
                pressedScale = 1.12f,
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "More Options",
                    tint = if (isCurrentTrack) animatedContentColor.copy(alpha = 0.85f) else colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun AudioQualityBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

/**
 * GPU-only equalizer indicator: uses graphicsLayer { scaleY = ... } instead of fillMaxHeight()
 * so animating bars cause ZERO measure/layout passes.
 */
@Composable
fun MiniEqualizerIndicator(
    tint: Color = MaterialTheme.colorScheme.primary,
    isPlaying: Boolean = true,
    modifier: Modifier = Modifier
) {
    val barScales = if (isPlaying) {
        val infiniteTransition = rememberInfiniteTransition(label = "equalizer")
        val b1 = infiniteTransition.animateFloat(
            initialValue = 0.2f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(450, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar1"
        )
        val b2 = infiniteTransition.animateFloat(
            initialValue = 0.82f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(380, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar2"
        )
        val b3 = infiniteTransition.animateFloat(
            initialValue = 0.3f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(520, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar3"
        )
        Triple(b1, b2, b3)
    } else {
        null
    }

    val bottomOrigin = remember { TransformOrigin(0.5f, 1f) }
    val barShape = remember { RoundedCornerShape(2.dp) }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .graphicsLayer {
                    scaleY = barScales?.first?.value ?: 0.25f
                    transformOrigin = bottomOrigin
                }
                .clip(barShape)
                .background(tint)
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .graphicsLayer {
                    scaleY = barScales?.second?.value ?: 0.45f
                    transformOrigin = bottomOrigin
                }
                .clip(barShape)
                .background(tint)
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .graphicsLayer {
                    scaleY = barScales?.third?.value ?: 0.3f
                    transformOrigin = bottomOrigin
                }
                .clip(barShape)
                .background(tint)
        )
    }
}
