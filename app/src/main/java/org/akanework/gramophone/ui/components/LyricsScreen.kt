package org.akanework.gramophone.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.launch
import org.akanework.gramophone.logic.utils.LyricsResult
import org.akanework.gramophone.logic.utils.LyricsSource
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.ui.components.motion.ExpressiveFilledTonalButton
import org.akanework.gramophone.ui.components.motion.expressiveClickable
import org.akanework.gramophone.ui.theme.SalvationMotion
import kotlin.math.abs

sealed class LyricsDisplayItem {
    data class NormalLine(val line: SemanticLyrics.LyricLine) : LyricsDisplayItem()
    data class InstrumentalInterlude(
        val startMs: Long,
        val endMs: Long
    ) : LyricsDisplayItem()
}

private enum class LyricsViewState {
    LOADING,
    INSTRUMENTAL,
    SYNCED,
    UNSYNCED,
    EMPTY
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsScreen(
    trackTitle: String,
    artistName: String,
    coverUrl: String = "",
    isPlaying: Boolean = false,
    lyricsResult: LyricsResult?,
    isLoading: Boolean,
    currentPositionMs: Long,
    selectedSource: LyricsSource = LyricsSource.ALL,
    dynamicArtworkColors: org.akanework.gramophone.ui.theme.DynamicArtworkTheme.ArtworkColors? = null,
    onSourceSelected: (LyricsSource) -> Unit = {},
    onPlayPauseToggle: () -> Unit = {},
    onSkipNext: () -> Unit = {},
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current

    val defaultPrefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var isAutoTranslateEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("lyrics_auto_translate", true))
    }
    var isKaraokeModeEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("lyrics_karaoke_mode", true))
    }
    var isHighlightActiveLineEnabled by remember {
        mutableStateOf(defaultPrefs.getBoolean("lyrics_highlight_active_line", true))
    }

    // Sub-frame 120 FPS clock isolated inside derivedStateOf / provider lambdas
    // so the root LyricsScreen & inactive rows do NOT recompose every frame!
    val syncPositionMs = remember { mutableLongStateOf(currentPositionMs) }
    val syncSysTime = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val currentFrameTime = remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(currentPositionMs) {
        syncPositionMs.longValue = currentPositionMs
        val now = System.currentTimeMillis()
        syncSysTime.longValue = now
        currentFrameTime.longValue = now
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (true) {
                withFrameMillis {
                    currentFrameTime.longValue = System.currentTimeMillis()
                }
            }
        }
    }

    // 350ms Predictive Vocal Lead Compensation (lambda — avoids root recomposition!)
    val adjustedPositionProvider = remember(isPlaying) {
        {
            val base = if (isPlaying) {
                val elapsed = (currentFrameTime.longValue - syncSysTime.longValue).coerceAtLeast(0L)
                syncPositionMs.longValue + elapsed
            } else {
                syncPositionMs.longValue
            }
            base + 350L
        }
    }

    BackHandler {
        onDismiss()
    }

    // Physics-based swipe down to dismiss using real screen height
    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = remember(density) { with(density) { 150.dp.toPx() } }
    val screenHeightPx = remember(configuration, density) { with(density) { configuration.screenHeightDp.dp.toPx() } }

    // Ambient pulsing glow (only active while playing!)
    val ambientPulseState = if (isPlaying) {
        val ambientTransition = rememberInfiniteTransition(label = "ambientAura")
        ambientTransition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.14f,
            animationSpec = infiniteRepeatable(tween(4500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "ambientPulse"
        )
    } else null

    val syncedLyrics = lyricsResult?.lyrics as? SemanticLyrics.SyncedLyrics
    val validSyncedLines = remember(syncedLyrics) {
        syncedLyrics?.text?.filter { it.text.trim() != "null" && it.text.isNotBlank() } ?: emptyList()
    }

    val displayItems = remember(validSyncedLines) {
        val list = mutableListOf<LyricsDisplayItem>()
        for (i in validSyncedLines.indices) {
            val currentLine = validSyncedLines[i]
            list.add(LyricsDisplayItem.NormalLine(currentLine))

            if (i < validSyncedLines.lastIndex) {
                val nextLine = validSyncedLines[i + 1]
                val gapStart = currentLine.end.toLong().coerceAtLeast(currentLine.start.toLong() + 2000L)
                val gapEnd = nextLine.start.toLong()

                if (gapEnd - gapStart >= 4000L) {
                    list.add(LyricsDisplayItem.InstrumentalInterlude(gapStart, gapEnd))
                }
            }
        }
        list
    }

    // Recomputes ONLY when active index actually changes (~every 2–4 seconds), NOT 120x/sec!
    val activeItemIndex by remember(displayItems, isPlaying) {
        derivedStateOf {
            if (displayItems.isEmpty()) -1
            else {
                val pos = adjustedPositionProvider()
                val idx = displayItems.indexOfLast { item ->
                    when (item) {
                        is LyricsDisplayItem.NormalLine -> pos >= item.line.start.toLong()
                        is LyricsDisplayItem.InstrumentalInterlude -> pos >= item.startMs
                    }
                }
                if (idx >= 0) idx else 0
            }
        }
    }

    LaunchedEffect(activeItemIndex, isKaraokeModeEnabled) {
        if (isKaraokeModeEnabled && activeItemIndex >= 0 && activeItemIndex < displayItems.size) {
            listState.animateScrollToItem(
                index = (activeItemIndex - 2).coerceAtLeast(0)
            )
        }
    }

    val gradientTop = dynamicArtworkColors?.fullPlayerGradientTop ?: MaterialTheme.colorScheme.surface
    val secondaryGlow = dynamicArtworkColors?.fullPlayerSecondaryGlow ?: MaterialTheme.colorScheme.surfaceContainer
    val gradientBottom = dynamicArtworkColors?.fullPlayerGradientBottom ?: MaterialTheme.colorScheme.surfaceContainerHigh
    val accentColor = dynamicArtworkColors?.accentColor ?: MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface

    val bgBrush = remember(dynamicArtworkColors, gradientTop, secondaryGlow, gradientBottom) {
        if (dynamicArtworkColors != null) {
            Brush.verticalGradient(
                colors = listOf(
                    gradientTop.copy(alpha = 0.95f),
                    secondaryGlow.copy(alpha = 0.85f),
                    gradientBottom.copy(alpha = 0.95f)
                )
            )
        } else null
    }

    val unsyncedLyrics = lyricsResult?.lyrics as? SemanticLyrics.UnsyncedLyrics
    val validUnsyncedLines = remember(unsyncedLyrics) {
        unsyncedLyrics?.unsyncedText?.filter { (line, _) -> line.trim() != "null" && line.isNotBlank() } ?: emptyList()
    }

    val viewState = when {
        isLoading -> LyricsViewState.LOADING
        lyricsResult?.isInstrumental == true -> LyricsViewState.INSTRUMENTAL
        displayItems.isNotEmpty() -> LyricsViewState.SYNCED
        validUnsyncedLines.isNotEmpty() -> LyricsViewState.UNSYNCED
        else -> LyricsViewState.EMPTY
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceColor)
            .drawBehind {
                if (bgBrush != null) {
                    drawRect(brush = bgBrush)
                }

                val pulse = ambientPulseState?.value ?: 1f
                val centerOffset = Offset(size.width * 0.5f, size.height * 0.28f)
                val glowRadius = size.width * 1.05f * pulse
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.24f),
                            accentColor.copy(alpha = 0.07f),
                            Color.Transparent
                        ),
                        center = centerOffset,
                        radius = glowRadius
                    ),
                    center = centerOffset,
                    radius = glowRadius
                )
            }
            .graphicsLayer {
                translationY = dragOffsetY.value.coerceAtLeast(0f)
                val dragRatio = (dragOffsetY.value / screenHeightPx).coerceIn(0f, 1f)
                val s = 1f - dragRatio * 0.05f
                scaleX = s
                scaleY = s
            }
            .pointerInput(screenHeightPx, dismissThresholdPx) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragOffsetY.value > dismissThresholdPx) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            coroutineScope.launch {
                                dragOffsetY.animateTo(
                                    targetValue = screenHeightPx,
                                    animationSpec = SalvationMotion.defaultSpatialFloat()
                                )
                                onDismiss()
                                dragOffsetY.snapTo(0f)
                            }
                        } else {
                            coroutineScope.launch {
                                dragOffsetY.animateTo(0f, SalvationMotion.playfulSpatialFloat())
                            }
                        }
                    },
                    onDragCancel = {
                        coroutineScope.launch {
                            dragOffsetY.animateTo(0f, SalvationMotion.playfulSpatialFloat())
                        }
                    }
                ) { change, dragAmount ->
                    if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) {
                        if (dragAmount > 0 || dragOffsetY.value > 0) {
                            change.consume()
                            val newOffset = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                            coroutineScope.launch {
                                dragOffsetY.snapTo(newOffset)
                            }
                        }
                    }
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 680.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // M3 Expressive Pull Handle Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f))
                )
            }

            // Top Floating Header Card
            val headerCardColor = dynamicArtworkColors?.miniPlayerContainer
                ?: dynamicArtworkColors?.playerContainer
                ?: MaterialTheme.colorScheme.surfaceContainerHigh
            val headerOnCardColor = dynamicArtworkColors?.playerOnContainer
                ?: MaterialTheme.colorScheme.onSurface
            val headerPrimaryColor = dynamicArtworkColors?.playerPrimary
                ?: MaterialTheme.colorScheme.primary
            val headerOnPrimaryColor = dynamicArtworkColors?.playerOnPrimary
                ?: MaterialTheme.colorScheme.onPrimary

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = 16.dp, bottomEnd = 16.dp),
                color = headerCardColor,
                tonalElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (coverUrl.isNotEmpty()) {
                            val coverReq = remember(coverUrl, context) {
                                ImageRequest.Builder(context)
                                    .data(coverUrl)
                                    .crossfade(220)
                                    .build()
                            }
                            AsyncImage(
                                model = coverReq,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = headerOnCardColor.copy(alpha = 0.7f),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = trackTitle.ifEmpty { "Загрузка..." },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = headerOnCardColor,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                        Text(
                            text = artistName.ifEmpty { "Неизвестный исполнитель" },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = headerOnCardColor.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PillSegmentButton(
                            onClick = {
                                val next = !isAutoTranslateEnabled
                                isAutoTranslateEnabled = next
                                defaultPrefs.edit().putBoolean("lyrics_auto_translate", next).apply()
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            position = PillPosition.START,
                            containerColor = if (isAutoTranslateEnabled) headerPrimaryColor.copy(alpha = 0.22f) else headerOnCardColor.copy(alpha = 0.10f),
                            contentColor = if (isAutoTranslateEnabled) headerPrimaryColor else headerOnCardColor.copy(alpha = 0.65f),
                            width = 40.dp,
                            height = 38.dp,
                            cornerRadius = 19.dp,
                            innerRadius = 4.dp
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = "Translate",
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        PillSegmentButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onPlayPauseToggle()
                            },
                            position = PillPosition.END,
                            containerColor = headerPrimaryColor,
                            contentColor = headerOnPrimaryColor,
                            width = 40.dp,
                            height = 38.dp,
                            cornerRadius = 19.dp,
                            innerRadius = 4.dp
                        ) {
                            AnimatedContent(
                                targetState = isPlaying,
                                transitionSpec = {
                                    (scaleIn(SalvationMotion.fastSpatialFloat(), initialScale = 0.65f) +
                                        fadeIn(SalvationMotion.fastEffectsFloat())) togetherWith
                                        (scaleOut(SalvationMotion.fastSpatialFloat(), targetScale = 0.65f) +
                                            fadeOut(SalvationMotion.fastEffectsFloat()))
                                },
                                label = "lyricsPlayIcon"
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Main Content Area with smooth state crossfade
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = viewState,
                    transitionSpec = { SalvationMotion.expressiveStateContentTransform(0.97f) },
                    label = "lyricsViewState",
                    modifier = Modifier.fillMaxSize()
                ) { state ->
                    when (state) {
                        LyricsViewState.LOADING -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(
                                        strokeWidth = 3.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = "Поиск текста в агрегаторах...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        LyricsViewState.INSTRUMENTAL -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                EmptyLyricsState(
                                    message = "Инструментальный трек (без текста)",
                                    onRetry = { onSourceSelected(selectedSource) }
                                )
                            }
                        }

                        LyricsViewState.SYNCED -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(
                                    items = displayItems,
                                    key = { index, item ->
                                        when (item) {
                                            is LyricsDisplayItem.NormalLine -> "line_${item.line.start}_$index"
                                            is LyricsDisplayItem.InstrumentalInterlude -> "gap_${item.startMs}_$index"
                                        }
                                    }
                                ) { index, item ->
                                    val isActive = index == activeItemIndex
                                    val isHighlighted = isActive && isHighlightActiveLineEnabled
                                    val distanceFromCurrent = if (activeItemIndex != -1) abs(activeItemIndex - index) else 100

                                    when (item) {
                                        is LyricsDisplayItem.NormalLine -> {
                                            val line = item.line
                                            val targetScale = if (!isHighlightActiveLineEnabled) 1.0f else when (distanceFromCurrent) {
                                                0 -> 1.05f
                                                1 -> 0.98f
                                                else -> 0.92f
                                            }
                                            val targetAlpha = if (!isHighlightActiveLineEnabled) 0.90f else when (distanceFromCurrent) {
                                                0 -> 1.0f
                                                1 -> 0.65f
                                                else -> 0.35f
                                            }

                                            val lineScale = animateFloatAsState(
                                                targetValue = targetScale,
                                                animationSpec = SalvationMotion.defaultSpatialFloat(),
                                                label = "lineScale"
                                            )
                                            val lineAlpha = animateFloatAsState(
                                                targetValue = targetAlpha,
                                                animationSpec = SalvationMotion.defaultEffectsFloat(),
                                                label = "lineAlpha"
                                            )
                                            val lineBgColor by animateColorAsState(
                                                targetValue = if (isHighlighted) {
                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                                                } else {
                                                    Color.Transparent
                                                },
                                                animationSpec = SalvationMotion.defaultEffectsColor(),
                                                label = "lineBgColor"
                                            )

                                            // Always composed so height & alpha animate cleanly 0.dp <-> 24.dp!
                                            val barHeight by animateDpAsState(
                                                targetValue = if (isHighlighted) 24.dp else 0.dp,
                                                animationSpec = SalvationMotion.fastSpatialDp(),
                                                label = "barHeight"
                                            )
                                            val barAlpha = animateFloatAsState(
                                                targetValue = if (isHighlighted) 1f else 0f,
                                                animationSpec = SalvationMotion.fastEffectsFloat(),
                                                label = "barAlpha"
                                            )
                                            val barPadEnd by animateDpAsState(
                                                targetValue = if (isHighlighted) 12.dp else 0.dp,
                                                animationSpec = SalvationMotion.fastSpatialDp(),
                                                label = "barPad"
                                            )

                                            val fontSize = if (isHighlighted) 23.sp else 18.sp
                                            val fontWeight = if (isHighlighted) FontWeight.ExtraBold else FontWeight.SemiBold
                                            val lineHeight = if (isHighlighted) 32.sp else 25.sp

                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .graphicsLayer {
                                                        val s = lineScale.value
                                                        scaleX = s
                                                        scaleY = s
                                                        alpha = lineAlpha.value
                                                    }
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(lineBgColor)
                                                    .expressiveClickable(
                                                        pressedScale = 0.96f,
                                                        enableHaptic = true
                                                    ) {
                                                        onSeekTo(line.start.toLong())
                                                    }
                                                    .padding(vertical = 10.dp, horizontal = 16.dp)
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Box(
                                                        modifier = Modifier
                                                            .padding(end = barPadEnd)
                                                            .width(4.5.dp)
                                                            .height(barHeight)
                                                            .graphicsLayer { alpha = barAlpha.value }
                                                            .clip(CircleShape)
                                                            .background(accentColor)
                                                    )

                                                    Column(modifier = Modifier.weight(1f)) {
                                                        LiquidKaraokeText(
                                                            text = line.text.ifEmpty { "♪" },
                                                            startMs = line.start.toLong(),
                                                            endMs = if (line.end > line.start) line.end.toLong() else line.start.toLong() + 3200L,
                                                            adjustedPositionProvider = adjustedPositionProvider,
                                                            isKaraokeMode = isKaraokeModeEnabled,
                                                            isActive = isHighlighted,
                                                            fontSize = fontSize,
                                                            fontWeight = fontWeight,
                                                            lineHeight = lineHeight,
                                                            activeColor = accentColor,
                                                            inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                                                        )

                                                        if (isAutoTranslateEnabled && !line.translation.isNullOrBlank()) {
                                                            Spacer(modifier = Modifier.height(4.dp))
                                                            Text(
                                                                text = line.translation!!,
                                                                fontSize = if (isHighlighted) 15.5.sp else 13.5.sp,
                                                                fontWeight = if (isHighlighted) FontWeight.Medium else FontWeight.Normal,
                                                                color = if (isHighlighted) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.90f)
                                                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.50f),
                                                                lineHeight = if (isHighlighted) 21.sp else 18.sp
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        is LyricsDisplayItem.InstrumentalInterlude -> {
                                            InstrumentalInterludeCard(
                                                startMs = item.startMs,
                                                endMs = item.endMs,
                                                isActive = isActive,
                                                isPlaying = isPlaying,
                                                adjustedPositionProvider = adjustedPositionProvider,
                                                onClick = { onSeekTo(item.startMs) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        LyricsViewState.UNSYNCED -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    ExpressiveFilledTonalButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val fullText = validUnsyncedLines.joinToString("\n") { it.first }
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("Lyrics", fullText))
                                            Toast.makeText(context, "Текст скопирован в буфер", Toast.LENGTH_SHORT).show()
                                        },
                                        restingCorner = 24.dp,
                                        pressedCorner = 12.dp,
                                        pressedScale = 0.95f,
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Скопировать текст", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                                    }
                                }

                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    itemsIndexed(
                                        items = validUnsyncedLines,
                                        key = { index, (lineText, _) -> "unsynced_${index}_${lineText.hashCode()}" }
                                    ) { _, (lineText, _) ->
                                        Text(
                                            text = lineText,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f),
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            lineHeight = 28.sp,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }

                        LyricsViewState.EMPTY -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                EmptyLyricsState(
                                    message = "Текст для этой песни не найден",
                                    onRetry = { onSourceSelected(selectedSource) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstrumentalInterludeCard(
    startMs: Long,
    endMs: Long,
    isActive: Boolean,
    isPlaying: Boolean,
    adjustedPositionProvider: () -> Long,
    onClick: () -> Unit
) {
    val cardBgColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.30f)
        },
        animationSpec = SalvationMotion.defaultEffectsColor(),
        label = "cardBgColor"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .expressiveClickable(
                pressedScale = 0.96f,
                enableHaptic = true,
                onClick = onClick
            ),
        shape = RoundedCornerShape(20.dp),
        color = cardBgColor,
        tonalElevation = if (isActive) 3.dp else 0.dp
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 20.dp)
        ) {
            ExpressiveRhythmDots(
                isActive = isActive,
                isPlaying = isPlaying,
                dotColor = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
            )

            if (isActive) {
                val totalDuration = (endMs - startMs).coerceAtLeast(1L)
                val progressFraction = ((adjustedPositionProvider() - startMs).coerceAtLeast(0L).toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .fillMaxWidth(0.45f)
                        .height(3.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                )
            }
        }
    }
}

private fun calculateVocalProgress(elapsedMs: Long, totalDurationMs: Long): Float {
    if (totalDurationMs <= 0) return 0f
    val raw = (elapsedMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
    return if (raw < 0.60f) {
        (raw / 0.60f) * 0.80f
    } else {
        0.80f + ((raw - 0.60f) / 0.40f) * 0.20f
    }
}

@Composable
private fun LiquidKaraokeText(
    text: String,
    startMs: Long,
    endMs: Long,
    adjustedPositionProvider: () -> Long,
    isKaraokeMode: Boolean,
    isActive: Boolean,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    lineHeight: TextUnit,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier
) {
    if (!isActive) {
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = inactiveColor,
            lineHeight = lineHeight,
            modifier = modifier
        )
        return
    }

    val totalDurationMs = (endMs - startMs).coerceAtLeast(100L)
    val progressFraction = if (isKaraokeMode) {
        calculateVocalProgress((adjustedPositionProvider() - startMs).coerceAtLeast(0L), totalDurationMs)
    } else 1f

    val totalLength = text.length
    val charProgress = totalLength * progressFraction.coerceIn(0f, 1f)
    val fullSungCount = charProgress.toInt().coerceIn(0, totalLength)
    val partialCharFraction = charProgress - fullSungCount
    val quantizedAlphaStep = (partialCharFraction * 10f).toInt().coerceIn(0, 10)

    val annotatedString = remember(text, fullSungCount, quantizedAlphaStep, activeColor, inactiveColor) {
        val currentAlpha = 0.45f + (0.55f * (quantizedAlphaStep / 10f))
        buildAnnotatedString {
            for (i in 0 until totalLength) {
                val ch = text[i]
                when {
                    i < fullSungCount -> {
                        withStyle(SpanStyle(color = activeColor, fontWeight = FontWeight.ExtraBold)) {
                            append(ch)
                        }
                    }
                    i == fullSungCount -> {
                        withStyle(SpanStyle(color = activeColor.copy(alpha = currentAlpha), fontWeight = FontWeight.ExtraBold)) {
                            append(ch)
                        }
                    }
                    else -> {
                        withStyle(SpanStyle(color = inactiveColor, fontWeight = FontWeight.SemiBold)) {
                            append(ch)
                        }
                    }
                }
            }
        }
    }

    Text(
        text = annotatedString,
        fontSize = fontSize,
        lineHeight = lineHeight,
        modifier = modifier
    )
}

@Composable
private fun ExpressiveRhythmDots(
    isActive: Boolean,
    isPlaying: Boolean,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    val activeState = isPlaying && isActive

    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        if (activeState) {
            val infiniteTransition = rememberInfiniteTransition(label = "rhythmDots")
            val scale1 by infiniteTransition.animateFloat(
                initialValue = 0.65f, targetValue = 1.28f,
                animationSpec = infiniteRepeatable(tween(600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "d1"
            )
            val scale2 by infiniteTransition.animateFloat(
                initialValue = 1.28f, targetValue = 0.65f,
                animationSpec = infiniteRepeatable(tween(600, delayMillis = 200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "d2"
            )
            val scale3 by infiniteTransition.animateFloat(
                initialValue = 0.65f, targetValue = 1.28f,
                animationSpec = infiniteRepeatable(tween(600, delayMillis = 400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "d3"
            )
            val alpha1 by infiniteTransition.animateFloat(
                initialValue = 0.35f, targetValue = 1.0f,
                animationSpec = infiniteRepeatable(tween(600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "a1"
            )
            val alpha2 by infiniteTransition.animateFloat(
                initialValue = 1.0f, targetValue = 0.35f,
                animationSpec = infiniteRepeatable(tween(600, delayMillis = 200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "a2"
            )
            val alpha3 by infiniteTransition.animateFloat(
                initialValue = 0.35f, targetValue = 1.0f,
                animationSpec = infiniteRepeatable(tween(600, delayMillis = 400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "a3"
            )
            val scales = floatArrayOf(scale1, scale2, scale3)
            val alphas = floatArrayOf(alpha1, alpha2, alpha3)
            for (i in 0..2) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .graphicsLayer {
                            val s = scales[i]
                            scaleX = s
                            scaleY = s
                            alpha = alphas[i]
                        }
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        } else {
            for (i in 0..2) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .graphicsLayer { alpha = 0.4f }
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }
    }
}

@Composable
private fun EmptyLyricsState(
    message: String,
    onRetry: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(32.dp)
    ) {
        Icon(
            imageVector = Icons.Default.MusicNote,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        ExpressiveFilledTonalButton(
            onClick = onRetry,
            restingCorner = 28.dp,
            pressedCorner = 14.dp,
            pressedScale = 1.04f,
            enableHaptic = true,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Обновить поиск", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
        }
    }
}
