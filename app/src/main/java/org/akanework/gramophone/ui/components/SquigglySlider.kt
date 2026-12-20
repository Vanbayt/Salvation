package org.akanework.gramophone.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.isActive
import org.akanework.gramophone.ui.theme.SalvationMotion
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SquigglySlider(
    position: Float,
    duration: Float,
    isPlaying: Boolean,
    activeColor: Color? = null,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isInteracting = isDragged || isPressed

    // Smooth phase accumulator that pauses cleanly in place with zero idle frame callbacks
    val shouldAnimateWave = isPlaying || isDragged
    var phaseShift by remember { mutableFloatStateOf(0f) }
    val twoPi = (2.0 * PI).toFloat()
    val angularSpeed = twoPi / 1.5f // 1 full cycle per 1.5s

    LaunchedEffect(shouldAnimateWave) {
        if (!shouldAnimateWave) return@LaunchedEffect
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = (frameNanos - lastNanos) / 1_000_000_000f
                    if (dt in 0f..0.1f) {
                        phaseShift = (phaseShift + dt * angularSpeed) % twoPi
                    }
                }
                lastNanos = frameNanos
            }
        }
    }

    // Playful M3 Expressive spring for wave amplitude
    val targetAmplitude = when {
        isDragged -> 18f
        isPlaying -> 10f
        else -> 0f
    }
    val amplitude by animateFloatAsState(
        targetValue = targetAmplitude,
        animationSpec = SalvationMotion.playfulSpatialFloat(),
        label = "amplitude"
    )

    // Tactile vertical-pill morph on thumb when pressed/dragged
    val thumbWidth by animateDpAsState(
        targetValue = if (isInteracting) 8.dp else 18.dp,
        animationSpec = SalvationMotion.fastSpatialDp(),
        label = "thumbWidth"
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (isInteracting) 30.dp else 18.dp,
        animationSpec = SalvationMotion.fastSpatialDp(),
        label = "thumbHeight"
    )
    val haloScale by animateFloatAsState(
        targetValue = if (isInteracting) 1f else 0f,
        animationSpec = SalvationMotion.fastSpatialFloat(),
        label = "thumbHalo"
    )

    val primaryColor = activeColor ?: MaterialTheme.colorScheme.primary
    val inactiveColor = primaryColor.copy(alpha = 0.24f)
    val wavePath = remember { Path() }

    Slider(
        value = position.coerceIn(0f, if (duration > 0f) duration else 1f),
        onValueChange = onValueChange,
        onValueChangeFinished = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onValueChangeFinished()
        },
        valueRange = 0f..(if (duration > 0f) duration else 1f),
        interactionSource = interactionSource,
        thumb = {
            Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center
            ) {
                // Subtle glowing halo while dragging
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .graphicsLayer {
                            val s = haloScale
                            scaleX = s
                            scaleY = s
                            alpha = s * 0.22f
                        }
                        .background(primaryColor, RoundedCornerShape(16.dp))
                )
                Box(
                    modifier = Modifier
                        .size(width = thumbWidth, height = thumbHeight)
                        .background(
                            color = primaryColor,
                            shape = RoundedCornerShape(16.dp)
                        )
                )
            }
        },
        colors = SliderDefaults.colors(
            thumbColor = primaryColor,
            activeTrackColor = Color.Transparent,
            inactiveTrackColor = Color.Transparent
        ),
        track = { sliderState ->
            val range = (sliderState.valueRange.endInclusive - sliderState.valueRange.start)
            val fraction = if (range > 0f) {
                ((sliderState.value - sliderState.valueRange.start) / range).coerceIn(0f, 1f)
            } else 0f

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                val width = size.width
                val centerY = size.height / 2f
                val activeWidth = width * fraction

                if (amplitude < 0.2f) {
                    if (activeWidth > 0f) {
                        drawLine(
                            color = primaryColor,
                            start = Offset(0f, centerY),
                            end = Offset(activeWidth, centerY),
                            strokeWidth = 10f,
                            cap = StrokeCap.Round
                        )
                    }
                } else {
                    wavePath.rewind()
                    wavePath.moveTo(0f, centerY)

                    val frequency = 0.06f
                    var x = 0f
                    while (x <= activeWidth) {
                        val distanceToThumb = activeWidth - x
                        val taper = (distanceToThumb / 80f).coerceIn(0f, 1f)
                        val y = centerY + sin(x * frequency - phaseShift) * amplitude * taper
                        wavePath.lineTo(x, y)
                        x += 3f
                    }
                    wavePath.lineTo(activeWidth, centerY)

                    drawPath(
                        path = wavePath,
                        color = primaryColor,
                        style = Stroke(width = 10f, cap = StrokeCap.Round)
                    )
                }

                drawLine(
                    color = inactiveColor,
                    start = Offset(activeWidth, centerY),
                    end = Offset(width, centerY),
                    strokeWidth = 10f,
                    cap = StrokeCap.Round
                )
            }
        }
    )
}
