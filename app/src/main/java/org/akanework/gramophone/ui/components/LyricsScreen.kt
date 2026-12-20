package org.akanework.gramophone.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.interaction.DragInteraction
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
import androidx.compose.material.icons.rounded.MyLocation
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import kotlinx.coroutines.delay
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

private data class KaraokeToken(
    val text: String,
    val isWord: Boolean,
    val weight: Int,
    val startFraction: Float,
    val endFraction: Float
)

private fun estimateVocalDurationMs(text: String): Long {
    return (text.trim().length * 65L).coerceIn(1400L, 6200L)
}

private fun buildKaraokeTokens(text: String): List<KaraokeToken> {
    if (text.isEmpty()) return emptyList()
    val rawParts = mutableListOf<Pair<String, Boolean>>()
    val sb = StringBuilder()
    var currentIsWord = !text[0].isWhitespace()

    for (ch in text) {
        val isWord = !ch.isWhitespace()
        if (isWord != currentIsWord && sb.isNotEmpty()) {
            rawParts.add(sb.toString() to currentIsWord)
            sb.clear()
        }
        currentIsWord = isWord
        sb.append(ch)
    }
    if (sb.isNotEmpty()) {
        rawParts.add(sb.toString() to currentIsWord)
    }

    val totalWeight = rawParts.sumOf { (part, isWord) ->
        if (isWord) part.count { it.isLetterOrDigit() }.coerceAtLeast(2) else 0
    }.coerceAtLeast(1)

    val tokens = ArrayList<KaraokeToken>(rawParts.size)
    var acc = 0
    for ((part, isWord) in rawParts) {
        if (isWord) {
            val w = part.count { it.isLetterOrDigit() }.coerceAtLeast(2)
            val startF = acc.toFloat() / totalWeight.toFloat()
            acc += w
            val endF = acc.toFloat() / totalWeight.toFloat()
            tokens.add(KaraokeToken(part, true, w, startF, endF))
        } else {
            val f = acc.toFloat() / totalWeight.toFloat()
            tokens.add(KaraokeToken(part, false, 0, f, f))
        }
    }
    return tokens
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
    isTranslating: Boolean = false,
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

    // Monotonic elapsed-realtime clock isolated inside derivedStateOf / provider lambdas
    // Clamped elapsed prevents drift during buffering stalls.
    val syncPositionMs = remember { mutableLongStateOf(currentPositionMs) }
    val syncSysTime = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val currentFrameTime = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(currentPositionMs) {
        val now = SystemClock.elapsedRealtime()
        syncPositionMs.longValue = currentPositionMs
        syncSysTime.longValue = now
        currentFrameTime.longValue = now
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (true) {
                withFrameMillis {
                    currentFrameTime.longValue = SystemClock.elapsedRealtime()
                }
            }
        }
    }

    val adjustedPositionProvider = remember(isPlaying) {
        {
            val base = if (isPlaying) {
                val elapsed = (currentFrameTime.longValue - syncSysTime.longValue).coerceIn(0L, 1200L)
                syncPositionMs.longValue + elapsed
            } else {
                syncPositionMs.longValue
            }
            (base + 60L).coerceAtLeast(0L)
        }
    }

    BackHandler {
        onDismiss()
    }

    // Safe screen-height swipe-to-dismiss attached ONLY to the top handle + header card
    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }
    val safeScreenHeightPx = remember(configuration, density) {
        with(density) { configuration.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)
    }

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
    val isTrueSynced = lyricsResult?.isSynced == true

    val displayItems = remember(validSyncedLines, isTrueSynced) {
        if (!isTrueSynced || validSyncedLines.isEmpty()) return@remember emptyList()
        val list = mutableListOf<LyricsDisplayItem>()
        val firstStart = validSyncedLines.first().start.toLong()
        if (firstStart >= 5000L) {
            list.add(LyricsDisplayItem.InstrumentalInterlude(0L, firstStart))
        }
        for (i in validSyncedLines.indices) {
            val currentLine = validSyncedLines[i]
            list.add(LyricsDisplayItem.NormalLine(currentLine))

            if (i < validSyncedLines.lastIndex) {
                val nextLine = validSyncedLines[i + 1]
                val curStart = currentLine.start.toLong()
                val nextStart = nextLine.start.toLong()
                val vocalEnd = if (currentLine.endIsImplicit) {
                    minOf(nextStart, curStart + estimateVocalDurationMs(currentLine.text))
                } else {
                    currentLine.end.toLong().coerceAtLeast(curStart + 1200L)
                }

                if (nextStart - vocalEnd >= 5000L) {
                    list.add(LyricsDisplayItem.InstrumentalInterlude(vocalEnd, nextStart))
                }
            }
        }
        list
    }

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

    // Track manual drag scrolling so auto-scroll never fights the user
    var isUserScrollingManually by remember { mutableStateOf(false) }
    var lastUserDragTime by remember { mutableLongStateOf(0L) }

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    isUserScrollingManually = true
                    lastUserDragTime = SystemClock.elapsedRealtime()
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    lastUserDragTime = SystemClock.elapsedRealtime()
                }
            }
        }
    }

    LaunchedEffect(isUserScrollingManually, lastUserDragTime) {
        if (isUserScrollingManually) {
            delay(4500L)
            if (SystemClock.elapsedRealtime() - lastUserDragTime >= 4400L) {
                isUserScrollingManually = false
            }
        }
    }

    LaunchedEffect(activeItemIndex, isKaraokeModeEnabled, isUserScrollingManually) {
        if (!isUserScrollingManually && isKaraokeModeEnabled && activeItemIndex in displayItems.indices) {
            val viewportHeight = listState.layoutInfo.viewportSize.height
            val centerOffset = if (viewportHeight > 0) -(viewportHeight / 3) else 0
            listState.animateScrollToItem(
                index = activeItemIndex,
                scrollOffset = centerOffset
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
    val validUnsyncedLines = remember(unsyncedLyrics, validSyncedLines, isTrueSynced) {
        when {
            !isTrueSynced && validSyncedLines.isNotEmpty() -> validSyncedLines.map { it.text to it.translation }
            unsyncedLyrics != null -> unsyncedLyrics.unsyncedText
                .filter { (line, _) -> line.trim() != "null" && line.isNotBlank() }
                .map { (line, _) -> line to null }
            else -> emptyList()
        }
    }

    val viewState = when {
        isLoading -> LyricsViewState.LOADING
        lyricsResult?.isInstrumental == true -> LyricsViewState.INSTRUMENTAL
        isTrueSynced && displayItems.isNotEmpty() -> LyricsViewState.SYNCED
        validUnsyncedLines.isNotEmpty() -> LyricsViewState.UNSYNCED
        else -> LyricsViewState.EMPTY
    }

    val dismissGestureModifier = Modifier.pointerInput(safeScreenHeightPx, dismissThresholdPx) {
        detectVerticalDragGestures(
            onDragEnd = {
                if (dragOffsetY.value > dismissThresholdPx) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    coroutineScope.launch {
                        dragOffsetY.animateTo(
                            targetValue = safeScreenHeightPx,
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
            if (dragAmount > 0f || dragOffsetY.value > 0f) {
                change.consume()
                val newOffset = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                coroutineScope.launch {
                    dragOffsetY.snapTo(newOffset)
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceColor)
            .drawBehind {
                if (bgBrush != null) {
                    drawRect(brush = bgBrush)
                }

                if (size.width > 1f && size.height > 1f) {
                    val pulse = ambientPulseState?.value ?: 1f
                    val centerOffset = Offset(size.width * 0.5f, size.height * 0.28f)
                    val glowRadius = (size.width * 1.05f * pulse).coerceAtLeast(1f)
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
            }
            .graphicsLayer {
                translationY = dragOffsetY.value.coerceAtLeast(0f)
                val dragRatio = (dragOffsetY.value / safeScreenHeightPx).coerceIn(0f, 1f)
                val s = 1f - dragRatio * 0.05f
                scaleX = s
                scaleY = s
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
            // Pull Handle + Floating Header (drag-to-dismiss zone — never conflicts with scrolling)
            Column(modifier = dismissGestureModifier) {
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
                    Column {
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = artistName.ifEmpty { "Неизвестный исполнитель" },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = headerOnCardColor.copy(alpha = 0.75f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    AnimatedVisibility(visible = isTranslating && isAutoTranslateEnabled) {
                                        Surface(
                                            shape = CircleShape,
                                            color = headerPrimaryColor.copy(alpha = 0.18f)
                                        ) {
                                            Text(
                                                text = "Перевод...",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                                color = headerPrimaryColor,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(6.dp))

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
                                        contentDescription = "Перевод на русский",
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
                                            (scaleIn(SalvationMotion.buttonSpatialFloat(), initialScale = 0.65f) +
                                                fadeIn(SalvationMotion.buttonEffectsFloat())) togetherWith
                                                (scaleOut(SalvationMotion.buttonSpatialFloat(), targetScale = 0.65f) +
                                                    fadeOut(SalvationMotion.buttonEffectsFloat()))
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
                            Box(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 88.dp, bottom = 240.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                                val nextStartMs = (displayItems.getOrNull(index + 1) as? LyricsDisplayItem.NormalLine)?.line?.start?.toLong()
                                                    ?: (displayItems.getOrNull(index + 1) as? LyricsDisplayItem.InstrumentalInterlude)?.startMs
                                                val rawEndMs = when {
                                                    line.end > line.start && !line.endIsImplicit -> line.end.toLong()
                                                    nextStartMs != null && nextStartMs > line.start.toLong() -> nextStartMs
                                                    else -> line.start.toLong() + estimateVocalDurationMs(line.text)
                                                }

                                                val targetScale = if (!isHighlightActiveLineEnabled) 1.0f else when (distanceFromCurrent) {
                                                    0 -> 1.04f
                                                    1 -> 0.96f
                                                    else -> 0.93f
                                                }
                                                val targetAlpha = if (!isHighlightActiveLineEnabled) 0.90f else when (distanceFromCurrent) {
                                                    0 -> 1.0f
                                                    1 -> 0.65f
                                                    else -> 0.36f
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

                                                // Critically damped spring + coerceAtLeast(0.dp) prevents negative padding/height crash!
                                                val barHeight by animateDpAsState(
                                                    targetValue = if (isHighlighted) 24.dp else 0.dp,
                                                    animationSpec = androidx.compose.animation.core.spring(
                                                        dampingRatio = 1f,
                                                        stiffness = 450f
                                                    ),
                                                    label = "barHeight"
                                                )
                                                val barAlpha = animateFloatAsState(
                                                    targetValue = if (isHighlighted) 1f else 0f,
                                                    animationSpec = SalvationMotion.fastEffectsFloat(),
                                                    label = "barAlpha"
                                                )
                                                val barPadEnd by animateDpAsState(
                                                    targetValue = if (isHighlighted) 12.dp else 0.dp,
                                                    animationSpec = androidx.compose.animation.core.spring(
                                                        dampingRatio = 1f,
                                                        stiffness = 450f
                                                    ),
                                                    label = "barPad"
                                                )

                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .graphicsLayer {
                                                            val s = lineScale.value
                                                            scaleX = s
                                                            scaleY = s
                                                            alpha = lineAlpha.value
                                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                                        }
                                                        .clip(RoundedCornerShape(18.dp))
                                                        .background(lineBgColor)
                                                        .expressiveClickable(
                                                            pressedScale = 0.96f,
                                                            enableHaptic = true
                                                        ) {
                                                            val targetMs = line.start.toLong()
                                                            // Optimistic instant highlight snap
                                                            syncPositionMs.longValue = targetMs
                                                            syncSysTime.longValue = SystemClock.elapsedRealtime()
                                                            isUserScrollingManually = false
                                                            onSeekTo(targetMs)
                                                        }
                                                        .padding(vertical = 10.dp, horizontal = 16.dp)
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Box(
                                                            modifier = Modifier
                                                                .padding(end = barPadEnd.coerceAtLeast(0.dp))
                                                                .width(4.5.dp)
                                                                .height(barHeight.coerceAtLeast(0.dp))
                                                                .graphicsLayer { alpha = barAlpha.value }
                                                                .clip(CircleShape)
                                                                .background(accentColor)
                                                        )

                                                        Column(modifier = Modifier.weight(1f)) {
                                                            LiquidKaraokeText(
                                                                text = line.text.ifEmpty { "♪" },
                                                                startMs = line.start.toLong(),
                                                                endMs = rawEndMs,
                                                                words = line.words,
                                                                endIsImplicit = line.endIsImplicit,
                                                                adjustedPositionProvider = adjustedPositionProvider,
                                                                isKaraokeMode = isKaraokeModeEnabled,
                                                                isActive = isHighlighted,
                                                                fontSize = 21.sp,
                                                                lineHeight = 30.sp,
                                                                activeColor = accentColor,
                                                                inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f)
                                                            )

                                                            if (isAutoTranslateEnabled && !line.translation.isNullOrBlank()) {
                                                                Spacer(modifier = Modifier.height(4.dp))
                                                                Text(
                                                                    text = line.translation!!,
                                                                    fontSize = 14.5.sp,
                                                                    fontWeight = FontWeight.Medium,
                                                                    color = if (isHighlighted) {
                                                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.92f)
                                                                    } else {
                                                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                                                    },
                                                                    lineHeight = 20.sp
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
                                                    onClick = {
                                                        syncPositionMs.longValue = item.startMs
                                                        syncSysTime.longValue = SystemClock.elapsedRealtime()
                                                        isUserScrollingManually = false
                                                        onSeekTo(item.startMs)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                // Floating pill to jump back to current line when user scrolled manually
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = isUserScrollingManually && activeItemIndex >= 0 && isKaraokeModeEnabled,
                                    enter = fadeIn(SalvationMotion.defaultEffectsFloat()) + scaleIn(SalvationMotion.buttonSpatialFloat(), initialScale = 0.85f),
                                    exit = fadeOut(SalvationMotion.fastEffectsFloat()) + scaleOut(SalvationMotion.fastSpatialFloat(), targetScale = 0.85f),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 24.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        tonalElevation = 6.dp,
                                        shadowElevation = 6.dp,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .expressiveClickable(pressedScale = 0.94f, enableHaptic = true) {
                                                isUserScrollingManually = false
                                                coroutineScope.launch {
                                                    val vh = listState.layoutInfo.viewportSize.height
                                                    val offset = if (vh > 0) -(vh / 3) else 0
                                                    listState.animateScrollToItem(activeItemIndex, offset)
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Text(
                                                text = "К текущей строке",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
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
                                        .padding(horizontal = 20.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            text = "Без таймкодов",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }

                                    ExpressiveFilledTonalButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val fullText = validUnsyncedLines.joinToString("\n") { (orig, tr) ->
                                                if (isAutoTranslateEnabled && !tr.isNullOrBlank()) "$orig\n$tr" else orig
                                            }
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
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    itemsIndexed(
                                        items = validUnsyncedLines,
                                        key = { index, (lineText, _) -> "unsynced_${index}_${lineText.hashCode()}" }
                                    ) { _, (lineText, translation) ->
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = lineText,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                                                fontSize = 19.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                lineHeight = 27.sp,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            if (isAutoTranslateEnabled && !translation.isNullOrBlank()) {
                                                Spacer(modifier = Modifier.height(3.dp))
                                                Text(
                                                    text = translation,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                                    fontSize = 14.5.sp,
                                                    fontWeight = FontWeight.Normal,
                                                    lineHeight = 20.sp,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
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

@Composable
private fun LiquidKaraokeText(
    text: String,
    startMs: Long,
    endMs: Long,
    words: List<SemanticLyrics.Word>?,
    endIsImplicit: Boolean,
    adjustedPositionProvider: () -> Long,
    isKaraokeMode: Boolean,
    isActive: Boolean,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier
) {
    // Constant FontWeight.Bold + fixed fontSize/lineHeight prevents horizontal glyph shifting and LazyColumn jumps!
    if (!isActive || !isKaraokeMode) {
        Text(
            text = text,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            color = if (isActive) activeColor else inactiveColor,
            lineHeight = lineHeight,
            modifier = modifier
        )
        return
    }

    val currentPosMs = adjustedPositionProvider()
    val rawDuration = (endMs - startMs).coerceAtLeast(350L)
    val effectiveDuration = if (endIsImplicit) {
        minOf(rawDuration, estimateVocalDurationMs(text) + 600L).coerceAtLeast(350L)
    } else {
        rawDuration
    }
    val effectiveEndMs = startMs + effectiveDuration

    // Mode A: True word-level LRC/TTML timestamps
    if (!words.isNullOrEmpty()) {
        val annotated = remember(text, words, currentPosMs / 16L, activeColor, inactiveColor) {
            buildAnnotatedString {
                var cursor = 0
                for (idx in words.indices) {
                    val word = words[idx]
                    val rangeStart = word.charRange.first.coerceIn(0, text.length)
                    val rangeEndInclusive = word.charRange.last.coerceIn(0, text.lastIndex)
                    if (rangeEndInclusive < rangeStart) continue

                    if (rangeStart > cursor) {
                        withStyle(SpanStyle(color = inactiveColor, fontWeight = FontWeight.Bold)) {
                            append(text.substring(cursor, rangeStart))
                        }
                    }

                    val wStart = word.begin.toLong()
                    val nextBegin = words.getOrNull(idx + 1)?.begin?.toLong()
                    val wEnd = (word.endInclusive?.toLong() ?: nextBegin ?: effectiveEndMs).coerceAtLeast(wStart + 80L)
                    val rawProg = ((currentPosMs - wStart).toFloat() / (wEnd - wStart).toFloat()).coerceIn(0f, 1f)
                    val smoothProg = SalvationMotion.smoothstep(rawProg)
                    val wColor = lerp(inactiveColor, activeColor, smoothProg)

                    withStyle(SpanStyle(color = wColor, fontWeight = FontWeight.Bold)) {
                        append(text.substring(rangeStart, rangeEndInclusive + 1))
                    }
                    cursor = rangeEndInclusive + 1
                }
                if (cursor < text.length) {
                    withStyle(SpanStyle(color = inactiveColor, fontWeight = FontWeight.Bold)) {
                        append(text.substring(cursor))
                    }
                }
            }
        }
        Text(
            text = annotated,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            lineHeight = lineHeight,
            modifier = modifier
        )
        return
    }

    // Mode B: Line-synced LRC with smooth weight-proportional word fill
    val tokens = remember(text) { buildKaraokeTokens(text) }
    val rawProgress = ((currentPosMs - startMs).toFloat() / effectiveDuration.toFloat()).coerceIn(0f, 1f)
    val quantizedBucket = (rawProgress * 120f).toInt().coerceIn(0, 120)

    val annotatedString = remember(tokens, quantizedBucket, activeColor, inactiveColor) {
        val progress = quantizedBucket / 120f
        buildAnnotatedString {
            var lastWordColor = inactiveColor
            for (token in tokens) {
                if (token.isWord) {
                    val span = (token.endFraction - token.startFraction).coerceAtLeast(0.001f)
                    val wordProgress = ((progress - token.startFraction) / span).coerceIn(0f, 1f)
                    val smoothProg = SalvationMotion.smoothstep(wordProgress)
                    val col = lerp(inactiveColor, activeColor, smoothProg)
                    lastWordColor = col
                    withStyle(SpanStyle(color = col, fontWeight = FontWeight.Bold)) {
                        append(token.text)
                    }
                } else {
                    withStyle(SpanStyle(color = lastWordColor, fontWeight = FontWeight.Bold)) {
                        append(token.text)
                    }
                }
            }
        }
    }

    Text(
        text = annotatedString,
        fontSize = fontSize,
        fontWeight = FontWeight.Bold,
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
