package org.akanework.gramophone.ui.components.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.akanework.gramophone.ui.theme.SalvationMotion
import kotlin.math.roundToInt

@Composable
fun ExpressiveScrollBar(
    listState: LazyListState,
    itemCount: Int,
    labelProvider: ((Int) -> String)? = null,
    onScrollToPosition: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
    thumbMinHeight: Dp = 44.dp,
    thumbThickness: Dp = 4.dp
) {
    if (itemCount <= 0) return

    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val currentLabelProvider by rememberUpdatedState(labelProvider)
    val currentScrollToPosition by rememberUpdatedState(onScrollToPosition)

    var isDragging by remember { mutableStateOf(false) }
    val canScroll by remember(listState) {
        derivedStateOf { listState.canScrollForward || listState.canScrollBackward }
    }
    if (!canScroll && !isDragging) return

    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var currentLabel by remember { mutableStateOf("") }
    var lastHapticLabel by remember { mutableStateOf("") }
    var isThumbVisible by remember { mutableStateOf(false) }

    // Stable scroll observation without restarting coroutine on every pixel
    LaunchedEffect(listState, isDragging) {
        if (isDragging) {
            isThumbVisible = true
            return@LaunchedEffect
        }
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }
            .distinctUntilChanged()
            .drop(1)
            .collectLatest {
                isThumbVisible = true
                delay(1600)
                isThumbVisible = false
            }
    }

    val animatedThumbAlpha by animateFloatAsState(
        targetValue = if (isThumbVisible || isDragging) 1f else 0f,
        animationSpec = SalvationMotion.defaultEffectsFloat(),
        label = "scrollThumbAlpha"
    )

    // Animate thumb scale/thickness in Canvas — zero measure/layout thrashing!
    val thumbExpandFactor by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = SalvationMotion.fastSpatialFloat(),
        label = "thumbExpand"
    )

    val thumbColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        },
        animationSpec = SalvationMotion.fastEffectsColor(),
        label = "thumbColor"
    )

    val scrollProgress by remember(itemCount) {
        derivedStateOf {
            val totalItems = itemCount.coerceAtLeast(1)
            val firstIndex = listState.firstVisibleItemIndex
            val offset = listState.firstVisibleItemScrollOffset
            val firstItemSize = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 1
            ((firstIndex.toFloat() + (offset.toFloat() / firstItemSize.coerceAtLeast(1))) / totalItems)
                .coerceIn(0f, 1f)
        }
    }

    val restingThumbHeightPx = remember(density, thumbMinHeight) { with(density) { thumbMinHeight.toPx() } }
    val expandedThumbHeightPx = remember(density) { with(density) { 58.dp.toPx() } }
    val restingThicknessPx = remember(density, thumbThickness) { with(density) { thumbThickness.toPx() } }
    val expandedThicknessPx = remember(density) { with(density) { 10.dp.toPx() } }
    val endPaddingPx = remember(density) { with(density) { 4.dp.toPx() } }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .padding(bottom = bottomPadding)
            .width(20.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        val totalTrackHeightPx = constraints.maxHeight.toFloat()
        // Constant maxScrollRange prevents thumb jump when expanding!
        val maxScrollRange = (totalTrackHeightPx - restingThumbHeightPx).coerceAtLeast(1f)
        val targetOffsetPx = if (isDragging) dragOffsetPx else scrollProgress * maxScrollRange

        val animatedOffsetPx by animateFloatAsState(
            targetValue = targetOffsetPx,
            animationSpec = if (isDragging) {
                SalvationMotion.fastSpatialFloat()
            } else {
                SalvationMotion.defaultSpatialFloat()
            },
            label = "thumbOffsetPx"
        )

        // Pill Bubble Label
        AnimatedVisibility(
            visible = isDragging && currentLabel.isNotBlank(),
            enter = fadeIn(SalvationMotion.fastEffectsFloat()) + scaleIn(SalvationMotion.playfulSpatialFloat(), initialScale = 0.65f),
            exit = fadeOut(SalvationMotion.fastEffectsFloat()) + scaleOut(SalvationMotion.fastSpatialFloat(), targetScale = 0.65f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset {
                    IntOffset(
                        x = -with(density) { 38.dp.roundToPx() },
                        y = (animatedOffsetPx - with(density) { 6.dp.toPx() }).roundToInt()
                    )
                }
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 8.dp,
                modifier = Modifier.size(56.dp, 46.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = currentLabel,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Black,
                            fontSize = 20.sp
                        ),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }

        // Hit target stays ALWAYS active (users can grab the scrollbar edge even when faded out)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(itemCount, maxScrollRange) {
                    fun handleY(rawY: Float) {
                        val y = rawY.coerceIn(0f, maxScrollRange)
                        dragOffsetPx = y
                        val fraction = (y / maxScrollRange).coerceIn(0f, 1f)
                        val targetIndex = (fraction * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                        val lp = currentLabelProvider
                        if (lp != null) {
                            val label = lp(targetIndex)
                            currentLabel = label
                            if (label != lastHapticLabel) {
                                lastHapticLabel = label
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                        val cb = currentScrollToPosition
                        if (cb != null) {
                            cb(targetIndex)
                        } else {
                            coroutineScope.launch { listState.scrollToItem(targetIndex) }
                        }
                    }

                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            handleY(offset.y)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            handleY(dragOffsetPx + dragAmount)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val alpha = animatedThumbAlpha
                if (alpha <= 0.01f) return@Canvas
                val expand = thumbExpandFactor.coerceIn(0f, 1.3f)
                val w = (restingThicknessPx + (expandedThicknessPx - restingThicknessPx) * expand).coerceAtLeast(restingThicknessPx * 0.8f)
                val h = (restingThumbHeightPx + (expandedThumbHeightPx - restingThumbHeightPx) * expand).coerceAtLeast(restingThumbHeightPx * 0.8f)
                val x = size.width - endPaddingPx - w
                val y = (animatedOffsetPx - (h - restingThumbHeightPx) * 0.5f)
                    .coerceIn(0f, (size.height - h).coerceAtLeast(0f))
                drawRoundRect(
                    color = thumbColor.copy(alpha = thumbColor.alpha * alpha),
                    topLeft = Offset(x, y),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(w / 2f, w / 2f)
                )
            }
        }
    }
}
