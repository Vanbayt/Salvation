package org.akanework.gramophone.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.akanework.gramophone.ui.components.motion.DynamicRoundedShape
import org.akanework.gramophone.ui.components.motion.expressivePressScale
import org.akanework.gramophone.ui.components.motion.rememberExpressivePressedState
import org.akanework.gramophone.ui.theme.SalvationMotion

enum class PillPosition {
    START,
    MIDDLE,
    END,
    STANDALONE
}

fun pillShape(
    position: PillPosition,
    cornerRadius: Dp = 24.dp,
    innerRadius: Dp = 6.dp
): RoundedCornerShape {
    return when (position) {
        PillPosition.STANDALONE -> RoundedCornerShape(cornerRadius)
        PillPosition.START -> RoundedCornerShape(
            topStart = cornerRadius,
            bottomStart = cornerRadius,
            topEnd = innerRadius,
            bottomEnd = innerRadius
        )
        PillPosition.MIDDLE -> RoundedCornerShape(innerRadius)
        PillPosition.END -> RoundedCornerShape(
            topStart = innerRadius,
            bottomStart = innerRadius,
            topEnd = cornerRadius,
            bottomEnd = cornerRadius
        )
    }
}

@Composable
fun PillSegmentButton(
    onClick: () -> Unit,
    position: PillPosition,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    width: Dp? = 48.dp,
    height: Dp = 44.dp,
    cornerRadius: Dp = 24.dp,
    innerRadius: Dp = 6.dp,
    pressedScale: Float = 0.93f,
    enableHaptic: Boolean = false,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val isPressed by rememberExpressivePressedState(interactionSource, minPressDurationMs = 145L)

    val pressedOuter = (cornerRadius * 0.55f).coerceAtLeast(10.dp)
    val pressedInner = (innerRadius + 4.dp).coerceAtMost(cornerRadius)

    val targetStart = when (position) {
        PillPosition.STANDALONE, PillPosition.START -> if (isPressed) pressedOuter else cornerRadius
        PillPosition.MIDDLE, PillPosition.END -> if (isPressed) pressedInner else innerRadius
    }
    val targetEnd = when (position) {
        PillPosition.STANDALONE, PillPosition.END -> if (isPressed) pressedOuter else cornerRadius
        PillPosition.MIDDLE, PillPosition.START -> if (isPressed) pressedInner else innerRadius
    }

    val spatialSpec = SalvationMotion.buttonSpatialDp()
    val startRadius = animateDpAsState(targetValue = targetStart, animationSpec = spatialSpec, label = "pillStart")
    val endRadius = animateDpAsState(targetValue = targetEnd, animationSpec = spatialSpec, label = "pillEnd")

    val shape = remember(startRadius, endRadius) {
        DynamicRoundedShape(
            topStart = startRadius,
            topEnd = endRadius,
            bottomEnd = endRadius,
            bottomStart = startRadius
        )
    }

    val animatedContainerColor by animateColorAsState(
        targetValue = containerColor,
        animationSpec = SalvationMotion.buttonEffectsColor(),
        label = "pillContainerColor"
    )
    val animatedContentColor by animateColorAsState(
        targetValue = contentColor,
        animationSpec = SalvationMotion.buttonEffectsColor(),
        label = "pillContentColor"
    )

    val sizeModifier = if (width != null) {
        modifier.size(width = width, height = height)
    } else {
        modifier.height(height)
    }

    Surface(
        onClick = {
            if (enableHaptic) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        shape = shape,
        color = animatedContainerColor,
        contentColor = animatedContentColor,
        interactionSource = interactionSource,
        modifier = sizeModifier
            .expressivePressScale(
                interactionSource = interactionSource,
                pressedScale = pressedScale
            )
            .clip(shape)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}
