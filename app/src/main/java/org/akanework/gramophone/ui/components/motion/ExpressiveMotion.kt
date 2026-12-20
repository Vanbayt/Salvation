package org.akanework.gramophone.ui.components.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.akanework.gramophone.ui.theme.SalvationMotion

/**
 * State-backed rounded-rectangle shape that reads animated corner radii strictly in [createOutline],
 * eliminating per-frame [androidx.compose.foundation.shape.RoundedCornerShape] allocations during
 * spring morphing animations.
 */
class DynamicRoundedShape(
    private val topStart: State<Dp>,
    private val topEnd: State<Dp>,
    private val bottomEnd: State<Dp>,
    private val bottomStart: State<Dp>
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val maxRadius = minOf(size.width, size.height) / 2f
        val ts = with(density) { topStart.value.toPx() }.coerceIn(0f, maxRadius)
        val te = with(density) { topEnd.value.toPx() }.coerceIn(0f, maxRadius)
        val be = with(density) { bottomEnd.value.toPx() }.coerceIn(0f, maxRadius)
        val bs = with(density) { bottomStart.value.toPx() }.coerceIn(0f, maxRadius)
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val tl = if (isRtl) te else ts
        val tr = if (isRtl) ts else te
        val br = if (isRtl) bs else be
        val bl = if (isRtl) be else bs
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                topLeftCornerRadius = CornerRadius(tl, tl),
                topRightCornerRadius = CornerRadius(tr, tr),
                bottomRightCornerRadius = CornerRadius(br, br),
                bottomLeftCornerRadius = CornerRadius(bl, bl)
            )
        )
    }
}

/**
 * State-backed uniform rounded shape that reads a single animated corner [Dp] in [createOutline].
 */
class DynamicUniformRoundedShape(
    private val cornerRadius: State<Dp>
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val maxRadius = minOf(size.width, size.height) / 2f
        val r = with(density) { cornerRadius.value.toPx() }.coerceIn(0f, maxRadius)
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(r, r)
            )
        )
    }
}

/**
 * State-backed rounded shape whose radius is computed from a float provider (zero allocation per frame).
 */
class ProviderRoundedShape(
    private val cornerRadiusPxProvider: () -> Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val maxRadius = minOf(size.width, size.height) / 2f
        val r = cornerRadiusPxProvider().coerceIn(0f, maxRadius)
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(r, r)
            )
        )
    }
}

/**
 * Tracks visual pressed state with a minimum hold duration on [PressInteraction.Release] so
 * quick taps always display a readable press animation, while [PressInteraction.Cancel]
 * releases immediately so list scrolling never feels sticky.
 */
@Composable
fun rememberExpressivePressedState(
    interactionSource: MutableInteractionSource,
    minPressDurationMs: Long = 145L
): State<Boolean> {
    val visualPressed = remember(interactionSource) { mutableStateOf(false) }
    LaunchedEffect(interactionSource, minPressDurationMs) {
        var pressStartNanos = 0L
        var releaseJob: Job? = null
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    releaseJob?.cancel()
                    releaseJob = null
                    pressStartNanos = System.nanoTime()
                    visualPressed.value = true
                }
                is PressInteraction.Release -> {
                    val elapsedMs = (System.nanoTime() - pressStartNanos) / 1_000_000L
                    val remainingMs = (minPressDurationMs - elapsedMs).coerceAtLeast(0L)
                    releaseJob?.cancel()
                    if (remainingMs > 0L) {
                        releaseJob = launch {
                            delay(remainingMs)
                            visualPressed.value = false
                        }
                    } else {
                        visualPressed.value = false
                    }
                }
                is PressInteraction.Cancel -> {
                    releaseJob?.cancel()
                    releaseJob = null
                    visualPressed.value = false
                }
            }
        }
    }
    return visualPressed
}

/**
 * Remembers a zero-allocation morphing [Shape] that springs between [restingCorner] and [pressedCorner].
 */
@Composable
fun rememberExpressiveMorphShape(
    interactionSource: MutableInteractionSource,
    restingCorner: Dp,
    pressedCorner: Dp,
    spec: FiniteAnimationSpec<Dp> = SalvationMotion.buttonSpatialDp(),
    minPressDurationMs: Long = 145L
): Shape {
    val isPressed by rememberExpressivePressedState(interactionSource, minPressDurationMs)
    val cornerState = animateDpAsState(
        targetValue = if (isPressed) pressedCorner else restingCorner,
        animationSpec = spec,
        label = "morphCorner"
    )
    return remember(cornerState) { DynamicUniformRoundedShape(cornerState) }
}

/**
 * GPU-only M3 Expressive press scale modifier. Reads the animated scale strictly inside
 * [graphicsLayer] so pressing or springing back never recomposes the wrapped subtree.
 *
 * Pass [pressedScale] > 1f (e.g., 1.05f) for hero/icon subtle expand-on-press,
 * or < 1f (e.g., 0.94f) for tactile squish + bouncy overshoot on release.
 */
fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.95f,
    spec: FiniteAnimationSpec<Float> = SalvationMotion.buttonSpatialFloat(),
    enabled: Boolean = true,
    minPressDurationMs: Long = 145L
): Modifier = composed {
    val isPressed by rememberExpressivePressedState(interactionSource, minPressDurationMs)
    val scale = animateFloatAsState(
        targetValue = if (enabled && isPressed) pressedScale else 1f,
        animationSpec = spec,
        label = "pressScale"
    )
    this.graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Clickable modifier combining ripple indication, M3 Expressive spring press scale,
 * and optional subtle haptic feedback.
 */
fun Modifier.expressiveClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    enableHaptic: Boolean = false,
    showIndication: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    interactionSource: MutableInteractionSource? = null,
    onClick: () -> Unit
): Modifier = composed {
    val actualInteraction = interactionSource ?: remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val indication = if (showIndication) LocalIndication.current else null
    this
        .expressivePressScale(actualInteraction, pressedScale = pressedScale, enabled = enabled)
        .clickable(
            interactionSource = actualInteraction,
            indication = indication,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = {
                if (enableHaptic) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
        )
}

/**
 * CombinedClickable modifier with ripple indication, M3 Expressive spring press scale,
 * and haptic feedback on click/long-click.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.expressiveCombinedClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.975f,
    enableHaptic: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    onClick: () -> Unit
): Modifier = composed {
    val actualInteraction = interactionSource ?: remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    this
        .expressivePressScale(actualInteraction, pressedScale = pressedScale, enabled = enabled, minPressDurationMs = 95L)
        .combinedClickable(
            interactionSource = actualInteraction,
            indication = LocalIndication.current,
            enabled = enabled,
            onLongClick = onLongClick?.let {
                {
                    if (enableHaptic) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    it()
                }
            },
            onClick = onClick
        )
}

/**
 * GPU-only subtle edge reveal for items scrolling into a [LazyListState] viewport.
 * Reads [LazyListState.layoutInfo] strictly inside [graphicsLayer] — zero recomposition during scroll.
 */
fun Modifier.expressiveScrollReveal(
    lazyListState: LazyListState,
    itemKey: Any,
    minScale: Float = 0.95f,
    minAlpha: Float = 0.82f
): Modifier = this.graphicsLayer {
    val layoutInfo = lazyListState.layoutInfo
    val viewportEnd = layoutInfo.viewportEndOffset.toFloat()
    if (viewportEnd <= 0f) return@graphicsLayer
    val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == itemKey } ?: return@graphicsLayer
    val itemSize = itemInfo.size.coerceAtLeast(1).toFloat()
    val distanceFromBottom = (viewportEnd - itemInfo.offset) / itemSize
    val visibility = distanceFromBottom.coerceIn(0f, 1f)
    val eased = SalvationMotion.smoothstep(visibility)
    val s = minScale + (1f - minScale) * eased
    scaleX = s
    scaleY = s
    alpha = minAlpha + (1f - minAlpha) * eased
}

/**
 * Builds deterministic unique LazyList keys `"${id}#${occurrenceIndex}"` so duplicate IDs
 * in playlists/queues never crash Compose while remaining stable across sort/filter/reorder.
 */
@Composable
fun <T> rememberStableKeys(
    items: List<T>,
    idSelector: (T) -> Any?
): List<String> = remember(items) {
    val counts = HashMap<String, Int>(items.size)
    ArrayList<String>(items.size).apply {
        for (item in items) {
            val base = idSelector(item)?.toString().orEmpty()
            val seen = counts[base] ?: 0
            counts[base] = seen + 1
            add(if (seen == 0) base else "$base#$seen")
        }
    }
}

// ─── Drop-in M3 Expressive Buttons & Controls ───

@Composable
fun ExpressiveButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    restingCorner: Dp = 28.dp,
    pressedCorner: Dp = 14.dp,
    pressedScale: Float = 1.05f,
    enableHaptic: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val shape = rememberExpressiveMorphShape(interactionSource, restingCorner, pressedCorner)
    Button(
        onClick = {
            if (enableHaptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = modifier.expressivePressScale(
            interactionSource = interactionSource,
            pressedScale = pressedScale,
            enabled = enabled
        ),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
}

@Composable
fun ExpressiveFilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    restingCorner: Dp = 28.dp,
    pressedCorner: Dp = 14.dp,
    pressedScale: Float = 0.94f,
    enableHaptic: Boolean = false,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    elevation: ButtonElevation? = ButtonDefaults.filledTonalButtonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val shape = rememberExpressiveMorphShape(interactionSource, restingCorner, pressedCorner)
    FilledTonalButton(
        onClick = {
            if (enableHaptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = modifier.expressivePressScale(
            interactionSource = interactionSource,
            pressedScale = pressedScale,
            enabled = enabled
        ),
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
}

@Composable
fun ExpressiveOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    restingCorner: Dp = 28.dp,
    pressedCorner: Dp = 14.dp,
    pressedScale: Float = 0.94f,
    enableHaptic: Boolean = false,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val shape = rememberExpressiveMorphShape(interactionSource, restingCorner, pressedCorner)
    OutlinedButton(
        onClick = {
            if (enableHaptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = modifier.expressivePressScale(
            interactionSource = interactionSource,
            pressedScale = pressedScale,
            enabled = enabled
        ),
        enabled = enabled,
        shape = shape,
        colors = colors,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
}

@Composable
fun ExpressiveTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pressedScale: Float = 0.93f,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.expressivePressScale(
            interactionSource = interactionSource,
            pressedScale = pressedScale,
            enabled = enabled
        ),
        enabled = enabled,
        colors = colors,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content
    )
}

@Composable
fun ExpressiveIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pressedScale: Float = 1.15f,
    enableHaptic: Boolean = false,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    IconButton(
        onClick = {
            if (enableHaptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = modifier.expressivePressScale(
            interactionSource = interactionSource,
            pressedScale = pressedScale,
            enabled = enabled
        ),
        enabled = enabled,
        colors = colors,
        interactionSource = interactionSource,
        content = content
    )
}

@Composable
fun ExpressiveFilledTonalIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    restingCorner: Dp = 28.dp,
    pressedCorner: Dp = 12.dp,
    pressedScale: Float = 1.10f,
    enableHaptic: Boolean = false,
    colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val shape = rememberExpressiveMorphShape(interactionSource, restingCorner, pressedCorner)
    FilledTonalIconButton(
        onClick = {
            if (enableHaptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = modifier.expressivePressScale(
            interactionSource = interactionSource,
            pressedScale = pressedScale,
            enabled = enabled
        ),
        enabled = enabled,
        shape = shape,
        colors = colors,
        interactionSource = interactionSource,
        content = content
    )
}

/**
 * M3 Expressive Like button with playful heart burst pop, color spring, and haptic feedback.
 */
@Composable
fun ExpressiveLikeButton(
    isLiked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp,
    likedColor: Color = MaterialTheme.colorScheme.primary,
    unlikedColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    tonal: Boolean = false,
    tonalContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalLikedContainerColor: Color = MaterialTheme.colorScheme.primaryContainer
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val burstScale = remember { Animatable(1f) }
    var wasLiked by remember { mutableStateOf(isLiked) }

    LaunchedEffect(isLiked) {
        if (isLiked && !wasLiked) {
            burstScale.snapTo(0.75f)
            burstScale.animateTo(1.28f, SalvationMotion.buttonSpatialFloat())
            burstScale.animateTo(1f, SalvationMotion.playfulSpatialFloat())
        } else if (!isLiked && wasLiked) {
            burstScale.snapTo(1.0f)
            burstScale.animateTo(0.86f, SalvationMotion.buttonSpatialFloat())
            burstScale.animateTo(1f, SalvationMotion.buttonSpatialFloat())
        }
        wasLiked = isLiked
    }

    val tint by animateColorAsState(
        targetValue = if (isLiked) likedColor else unlikedColor,
        animationSpec = SalvationMotion.buttonEffectsColor(),
        label = "likeTint"
    )

    val iconContent: @Composable () -> Unit = {
        AnimatedContent(
            targetState = isLiked,
            transitionSpec = {
                (scaleIn(SalvationMotion.buttonSpatialFloat(), initialScale = 0.65f) +
                    fadeIn(SalvationMotion.buttonEffectsFloat())) togetherWith
                    (scaleOut(SalvationMotion.buttonSpatialFloat(), targetScale = 0.65f) +
                        fadeOut(SalvationMotion.buttonEffectsFloat()))
            },
            label = "likeIcon"
        ) { liked ->
            Icon(
                imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (liked) "Убрать из избранного" else "В избранное",
                tint = tint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        val b = burstScale.value
                        scaleX = b
                        scaleY = b
                    }
            )
        }
    }

    if (tonal) {
        val bg by animateColorAsState(
            targetValue = if (isLiked) tonalLikedContainerColor else tonalContainerColor,
            animationSpec = SalvationMotion.buttonEffectsColor(),
            label = "likeTonalBg"
        )
        ExpressiveFilledTonalIconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
            modifier = modifier,
            pressedScale = 1.09f,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = bg,
                contentColor = tint
            ),
            interactionSource = interactionSource,
            content = iconContent
        )
    } else {
        ExpressiveIconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
            modifier = modifier,
            pressedScale = 1.15f,
            interactionSource = interactionSource,
            content = iconContent
        )
    }
}

/**
 * M3 Expressive Switch with animated check/close thumb icon and haptic feedback.
 */
@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() }
) {
    val haptic = LocalHapticFeedback.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange?.let { callback ->
            { next ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                callback(next)
            }
        },
        modifier = modifier.expressivePressScale(
            interactionSource = interactionSource,
            pressedScale = 1.05f,
            enabled = enabled
        ),
        enabled = enabled,
        colors = colors,
        interactionSource = interactionSource,
        thumbContent = {
            AnimatedContent(
                targetState = checked,
                transitionSpec = {
                    (scaleIn(SalvationMotion.buttonSpatialFloat(), initialScale = 0.4f) +
                        fadeIn(SalvationMotion.buttonEffectsFloat())) togetherWith
                        (scaleOut(SalvationMotion.buttonSpatialFloat(), targetScale = 0.4f) +
                            fadeOut(SalvationMotion.buttonEffectsFloat()))
                },
                label = "switchThumb"
            ) { isOn ->
                Icon(
                    imageVector = if (isOn) Icons.Rounded.Check else Icons.Rounded.Close,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize)
                )
            }
        }
    )
}

/**
 * Smooth vertical rolling counter for numeric labels (selected count, timer ticks, stats).
 */
@Composable
fun AnimatedCounterText(
    value: Int,
    modifier: Modifier = Modifier,
    prefix: String = "",
    suffix: String = "",
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current
) {
    AnimatedContent(
        targetState = value,
        modifier = modifier,
        transitionSpec = {
            val forward = targetState >= initialState
            (slideInVertically(SalvationMotion.fastSpatialIntOffset()) { if (forward) it else -it } +
                fadeIn(SalvationMotion.fastEffectsFloat())) togetherWith
                (slideOutVertically(SalvationMotion.fastSpatialIntOffset()) { if (forward) -it else it } +
                    fadeOut(SalvationMotion.fastEffectsFloat()))
        },
        label = "counterText"
    ) { count ->
        Text(
            text = "$prefix$count$suffix",
            color = color,
            style = style
        )
    }
}
