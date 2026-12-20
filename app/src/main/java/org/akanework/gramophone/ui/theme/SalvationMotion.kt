package org.akanework.gramophone.ui.theme

import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.android.material.transition.MaterialSharedAxis

/**
 * Official Material 3 Expressive spring-physics motion tokens for Salvation.
 *
 * Spatial springs govern movement, scale, size, rotation, and shape morphing
 * (underdamped — intentionally overshoot and settle organically).
 *
 * Effects springs govern color, alpha, and scrim fades
 * (critically damped, dampingRatio = 1.0f — NEVER overshoot).
 */
object SalvationMotion {

    // ─── Spatial Physics Tokens (Expressive Scheme) ───
    // Tactile button physics: silky, unhurried springy feel instead of twitchy
    const val BUTTON_SPATIAL_DAMPING = 0.58f
    const val BUTTON_SPATIAL_STIFFNESS = 140f

    const val FAST_SPATIAL_DAMPING = 0.68f
    const val FAST_SPATIAL_STIFFNESS = 280f

    const val DEFAULT_SPATIAL_DAMPING = 0.76f
    const val DEFAULT_SPATIAL_STIFFNESS = 230f

    const val SLOW_SPATIAL_DAMPING = 0.78f
    const val SLOW_SPATIAL_STIFFNESS = 150f

    const val PLAYFUL_SPATIAL_DAMPING = 0.55f
    const val PLAYFUL_SPATIAL_STIFFNESS = 170f

    // ─── Effects Physics Tokens (Critically Damped) ───
    const val EFFECTS_DAMPING = Spring.DampingRatioNoBouncy // 1.0f

    const val BUTTON_EFFECTS_STIFFNESS = 380f
    const val FAST_EFFECTS_STIFFNESS = 650f
    const val DEFAULT_EFFECTS_STIFFNESS = 450f
    const val SLOW_EFFECTS_STIFFNESS = 260f

    // ─── Typed Spatial Spring Specs ───
    fun buttonSpatialFloat(visibilityThreshold: Float = 0.001f): FiniteAnimationSpec<Float> = spring(
        dampingRatio = BUTTON_SPATIAL_DAMPING,
        stiffness = BUTTON_SPATIAL_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun buttonSpatialDp(): FiniteAnimationSpec<Dp> = spring(
        dampingRatio = BUTTON_SPATIAL_DAMPING,
        stiffness = BUTTON_SPATIAL_STIFFNESS,
        visibilityThreshold = Dp.VisibilityThreshold
    )

    fun fastSpatialFloat(visibilityThreshold: Float = 0.001f): FiniteAnimationSpec<Float> = spring(
        dampingRatio = FAST_SPATIAL_DAMPING,
        stiffness = FAST_SPATIAL_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun fastSpatialDp(): FiniteAnimationSpec<Dp> = spring(
        dampingRatio = FAST_SPATIAL_DAMPING,
        stiffness = FAST_SPATIAL_STIFFNESS,
        visibilityThreshold = Dp.VisibilityThreshold
    )

    fun fastSpatialIntOffset(): FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = FAST_SPATIAL_DAMPING,
        stiffness = FAST_SPATIAL_STIFFNESS,
        visibilityThreshold = IntOffset.VisibilityThreshold
    )

    fun fastSpatialIntSize(): FiniteAnimationSpec<IntSize> = spring(
        dampingRatio = FAST_SPATIAL_DAMPING,
        stiffness = FAST_SPATIAL_STIFFNESS,
        visibilityThreshold = IntSize.VisibilityThreshold
    )

    fun defaultSpatialFloat(visibilityThreshold: Float = 0.001f): FiniteAnimationSpec<Float> = spring(
        dampingRatio = DEFAULT_SPATIAL_DAMPING,
        stiffness = DEFAULT_SPATIAL_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun defaultSpatialDp(): FiniteAnimationSpec<Dp> = spring(
        dampingRatio = DEFAULT_SPATIAL_DAMPING,
        stiffness = DEFAULT_SPATIAL_STIFFNESS,
        visibilityThreshold = Dp.VisibilityThreshold
    )

    fun defaultSpatialIntOffset(): FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = DEFAULT_SPATIAL_DAMPING,
        stiffness = DEFAULT_SPATIAL_STIFFNESS,
        visibilityThreshold = IntOffset.VisibilityThreshold
    )

    fun defaultSpatialIntSize(): FiniteAnimationSpec<IntSize> = spring(
        dampingRatio = DEFAULT_SPATIAL_DAMPING,
        stiffness = DEFAULT_SPATIAL_STIFFNESS,
        visibilityThreshold = IntSize.VisibilityThreshold
    )

    fun slowSpatialFloat(visibilityThreshold: Float = 0.001f): FiniteAnimationSpec<Float> = spring(
        dampingRatio = SLOW_SPATIAL_DAMPING,
        stiffness = SLOW_SPATIAL_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun slowSpatialDp(): FiniteAnimationSpec<Dp> = spring(
        dampingRatio = SLOW_SPATIAL_DAMPING,
        stiffness = SLOW_SPATIAL_STIFFNESS,
        visibilityThreshold = Dp.VisibilityThreshold
    )

    fun slowSpatialIntOffset(): FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = SLOW_SPATIAL_DAMPING,
        stiffness = SLOW_SPATIAL_STIFFNESS,
        visibilityThreshold = IntOffset.VisibilityThreshold
    )

    fun playfulSpatialFloat(visibilityThreshold: Float = 0.001f): FiniteAnimationSpec<Float> = spring(
        dampingRatio = PLAYFUL_SPATIAL_DAMPING,
        stiffness = PLAYFUL_SPATIAL_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun playfulSpatialDp(): FiniteAnimationSpec<Dp> = spring(
        dampingRatio = PLAYFUL_SPATIAL_DAMPING,
        stiffness = PLAYFUL_SPATIAL_STIFFNESS,
        visibilityThreshold = Dp.VisibilityThreshold
    )

    // ─── Typed Effects Spring Specs ───
    fun buttonEffectsFloat(visibilityThreshold: Float = 0.001f): FiniteAnimationSpec<Float> = spring(
        dampingRatio = EFFECTS_DAMPING,
        stiffness = BUTTON_EFFECTS_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun buttonEffectsColor(): FiniteAnimationSpec<Color> = spring(
        dampingRatio = EFFECTS_DAMPING,
        stiffness = BUTTON_EFFECTS_STIFFNESS
    )

    fun fastEffectsFloat(visibilityThreshold: Float = 0.001f): FiniteAnimationSpec<Float> = spring(
        dampingRatio = EFFECTS_DAMPING,
        stiffness = FAST_EFFECTS_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun fastEffectsColor(): FiniteAnimationSpec<Color> = spring(
        dampingRatio = EFFECTS_DAMPING,
        stiffness = FAST_EFFECTS_STIFFNESS
    )

    fun defaultEffectsFloat(visibilityThreshold: Float = 0.001f): FiniteAnimationSpec<Float> = spring(
        dampingRatio = EFFECTS_DAMPING,
        stiffness = DEFAULT_EFFECTS_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun defaultEffectsColor(): FiniteAnimationSpec<Color> = spring(
        dampingRatio = EFFECTS_DAMPING,
        stiffness = DEFAULT_EFFECTS_STIFFNESS
    )

    fun slowEffectsFloat(visibilityThreshold: Float = 0.001f): FiniteAnimationSpec<Float> = spring(
        dampingRatio = EFFECTS_DAMPING,
        stiffness = SLOW_EFFECTS_STIFFNESS,
        visibilityThreshold = visibilityThreshold
    )

    fun slowEffectsColor(): FiniteAnimationSpec<Color> = spring(
        dampingRatio = EFFECTS_DAMPING,
        stiffness = SLOW_EFFECTS_STIFFNESS
    )

    // ─── Reusable Transition Presets ───
    fun expressiveFadeScaleIn(initialScale: Float = 0.94f): EnterTransition =
        fadeIn(animationSpec = fastEffectsFloat()) +
            scaleIn(animationSpec = fastSpatialFloat(), initialScale = initialScale)

    fun expressiveFadeScaleOut(targetScale: Float = 0.94f): ExitTransition =
        fadeOut(animationSpec = fastEffectsFloat()) +
            scaleOut(animationSpec = fastSpatialFloat(), targetScale = targetScale)

    fun expressiveSlideUpIn(initialScale: Float = 0.96f): EnterTransition =
        slideInVertically(animationSpec = defaultSpatialIntOffset(), initialOffsetY = { it }) +
            fadeIn(animationSpec = defaultEffectsFloat()) +
            scaleIn(animationSpec = defaultSpatialFloat(), initialScale = initialScale)

    fun expressiveSlideDownOut(targetScale: Float = 0.96f): ExitTransition =
        slideOutVertically(animationSpec = defaultSpatialIntOffset(), targetOffsetY = { it }) +
            fadeOut(animationSpec = fastEffectsFloat()) +
            scaleOut(animationSpec = defaultSpatialFloat(), targetScale = targetScale)

    fun expressiveExpandIn(): EnterTransition =
        expandVertically(animationSpec = defaultSpatialIntSize(), expandFrom = Alignment.Top) +
            fadeIn(animationSpec = defaultEffectsFloat())

    fun expressiveShrinkOut(): ExitTransition =
        shrinkVertically(animationSpec = defaultSpatialIntSize(), shrinkTowards = Alignment.Top) +
            fadeOut(animationSpec = fastEffectsFloat())

    fun expressiveTabContentTransform(forward: Boolean): ContentTransform {
        val enterOffset = { fullWidth: Int -> if (forward) fullWidth / 10 else -fullWidth / 10 }
        val exitOffset = { fullWidth: Int -> if (forward) -fullWidth / 12 else fullWidth / 12 }
        return (slideInHorizontally(defaultSpatialIntOffset(), enterOffset) +
            fadeIn(defaultEffectsFloat()) +
            scaleIn(defaultSpatialFloat(), initialScale = 0.97f)) togetherWith
            (slideOutHorizontally(defaultSpatialIntOffset(), exitOffset) +
                fadeOut(fastEffectsFloat()) +
                scaleOut(defaultSpatialFloat(), targetScale = 0.97f))
    }

    fun expressiveStateContentTransform(initialScale: Float = 0.96f): ContentTransform =
        (fadeIn(defaultEffectsFloat()) + scaleIn(defaultSpatialFloat(), initialScale = initialScale)) togetherWith
            (fadeOut(fastEffectsFloat()) + scaleOut(fastSpatialFloat(), targetScale = initialScale))

    // ─── View / XML M3 Emphasized Curves ───
    fun emphasizedDecelerateInterpolator(): Interpolator =
        PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)

    fun emphasizedAccelerateInterpolator(): Interpolator =
        PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f)

    fun emphasizedStandardInterpolator(): Interpolator =
        PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f)

    fun createExpressiveSharedAxis(axis: Int, forward: Boolean): MaterialSharedAxis {
        return MaterialSharedAxis(axis, forward).apply {
            duration = if (forward) 380L else 290L
            interpolator = if (forward) emphasizedDecelerateInterpolator() else emphasizedAccelerateInterpolator()
        }
    }

    /**
     * Smoothstep curve (3t^2 - 2t^3) for ViewPager2 / gesture depth transforms.
     */
    fun smoothstep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    /** Convenience default corner radius constants (M3 Expressive scale). */
    val HeroCornerResting: Dp = 32.dp
    val CardCornerResting: Dp = 24.dp
    val CardCornerPressed: Dp = 18.dp
    val PillCornerPressed: Dp = 12.dp
}
