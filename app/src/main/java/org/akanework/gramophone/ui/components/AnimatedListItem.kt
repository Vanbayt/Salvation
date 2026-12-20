package org.akanework.gramophone.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.ui.theme.SalvationMotion

/**
 * Timestamp (in `System.nanoTime()`) when the enclosing screen/mode began composing.
 * Items inside a LazyColumn that compose after the initial screen-open window (e.g., while
 * scrolling) skip entrance animation so they never pop/fade in mid-scroll.
 */
val LocalEntranceOriginNanos = compositionLocalOf { 0L }

@Composable
fun ProvideInitialEntranceScope(
    key: Any? = Unit,
    content: @Composable () -> Unit
) {
    val originNanos = remember(key) { System.nanoTime() }
    CompositionLocalProvider(LocalEntranceOriginNanos provides originNanos, content = content)
}

/**
 * One-shot Material 3 Expressive spring entrance wrapper.
 * Only animates items composed within the initial screen-open window provided by
 * [ProvideInitialEntranceScope], and remembers completion via [rememberSaveable]
 * so scrolling or LazyColumn recycling never causes mid-scroll pop-ins or replays.
 */
@Composable
fun AnimatedListItem(
    index: Int,
    modifier: Modifier = Modifier,
    saveKey: Any? = index,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val startOffsetPx = remember(density) { with(density) { 18.dp.toPx() } }

    val originNanos = LocalEntranceOriginNanos.current
    val skipEntrance = remember(saveKey) {
        originNanos == 0L || index > 3 || (System.nanoTime() - originNanos) > 220_000_000L
    }
    var hasAnimated by rememberSaveable(saveKey) { mutableStateOf(skipEntrance) }

    val offsetY = remember(saveKey) { Animatable(if (hasAnimated) 0f else startOffsetPx) }
    val alpha = remember(saveKey) { Animatable(if (hasAnimated) 1f else 0f) }
    val scale = remember(saveKey) { Animatable(if (hasAnimated) 1f else 0.97f) }

    LaunchedEffect(saveKey) {
        if (!hasAnimated) {
            hasAnimated = true
            try {
                val cappedIndex = index.coerceIn(0, 3)
                if (cappedIndex > 0) {
                    delay(cappedIndex * 35L)
                }
                coroutineScope {
                    launch { alpha.animateTo(1f, SalvationMotion.defaultEffectsFloat()) }
                    launch { offsetY.animateTo(0f, SalvationMotion.defaultSpatialFloat(visibilityThreshold = 0.5f)) }
                    launch { scale.animateTo(1f, SalvationMotion.defaultSpatialFloat()) }
                }
            } finally {
                withContext(NonCancellable) {
                    if (alpha.value < 1f) alpha.snapTo(1f)
                    if (offsetY.value != 0f) offsetY.snapTo(0f)
                    if (scale.value != 1f) scale.snapTo(1f)
                }
            }
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            translationY = offsetY.value
            this.alpha = alpha.value
            val s = scale.value
            scaleX = s
            scaleY = s
        }
    ) {
        content()
    }
}
