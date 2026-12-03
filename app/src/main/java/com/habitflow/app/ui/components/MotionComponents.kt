package com.habitflow.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Provides the user's haptic feedback preference throughout the Compose tree so interactive
 * cards and bouncy buttons can respond consistently without changing screen signatures.
 */
val LocalHabitFlowHapticsEnabled = compositionLocalOf { true }

object HabitFlowMotion {
    val BouncySpring = spring<Float>(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessMediumLow
    )

    val PressSpring = spring<Float>(
        dampingRatio = 0.56f,
        stiffness = Spring.StiffnessMedium
    )

    val ScreenSlideSpring = spring<IntOffset>(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMediumLow
    )

    val ScreenExitSlideTween = tween<IntOffset>(durationMillis = 200)
    val ScreenFadeInTween = tween<Float>(durationMillis = 220)
    val ScreenFadeOutTween = tween<Float>(durationMillis = 170)
}

/**
 * Checks Android's system animator scale so animations respect reduced-motion preferences.
 */
@Composable
fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        }.getOrDefault(false)
    }
}

/**
 * Subtle spring scale-down on press and spring-back on release, respecting reduced motion.
 */
fun Modifier.bouncyPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.965f,
    enabled: Boolean = true
): Modifier = composed {
    val reducedMotion = rememberReducedMotionEnabled()
    val isPressed by interactionSource.collectIsPressedAsState()
    val targetScale = if (enabled && !reducedMotion && isPressed) pressedScale else 1f
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (reducedMotion) tween(0) else HabitFlowMotion.PressSpring,
        label = "bouncyPressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Lightweight, one-shot spring entrance animation for cards and sections:
 * fades in with subtle upward glide and gentle spring scale settle.
 */
@Composable
fun AnimatedForestEntry(
    index: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val reducedMotion = rememberReducedMotionEnabled()
    val density = LocalDensity.current
    val initialOffsetPx = with(density) { 16.dp.toPx() }

    val alphaAnim = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val offsetAnim = remember { Animatable(if (reducedMotion) 0f else initialOffsetPx) }
    val scaleAnim = remember { Animatable(if (reducedMotion) 1f else 0.965f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            alphaAnim.snapTo(1f)
            offsetAnim.snapTo(0f)
            scaleAnim.snapTo(1f)
            return@LaunchedEffect
        }
        val staggerMs = (index.coerceIn(0, 6) * 35L)
        if (staggerMs > 0L) delay(staggerMs)
        launch {
            alphaAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240)
            )
        }
        launch {
            offsetAnim.animateTo(
                targetValue = 0f,
                animationSpec = HabitFlowMotion.BouncySpring
            )
        }
        launch {
            scaleAnim.animateTo(
                targetValue = 1f,
                animationSpec = HabitFlowMotion.BouncySpring
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            alpha = alphaAnim.value
            translationY = offsetAnim.value
            scaleX = scaleAnim.value
            scaleY = scaleAnim.value
        }
    ) {
        content()
    }
}

/**
 * Crisp custom brand vector icons for Facebook and Instagram inside the About & Developer section.
 */
object SocialBrandIcons {
    val Facebook: ImageVector by lazy {
        ImageVector.Builder(
            name = "Facebook",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(14.5f, 4.5f)
                horizontalLineTo(17f)
                verticalLineTo(2f)
                horizontalLineTo(14f)
                curveTo(11.51f, 2f, 10f, 3.63f, 10f, 6.2f)
                verticalLineTo(9f)
                horizontalLineTo(7.5f)
                verticalLineTo(12.2f)
                horizontalLineTo(10f)
                verticalLineTo(22f)
                horizontalLineTo(13.4f)
                verticalLineTo(12.2f)
                horizontalLineTo(16.4f)
                lineTo(16.9f, 9f)
                horizontalLineTo(13.4f)
                verticalLineTo(6.6f)
                curveTo(13.4f, 5.45f, 13.78f, 4.5f, 14.5f, 4.5f)
                close()
            }
        }.build()
    }

    val Instagram: ImageVector by lazy {
        ImageVector.Builder(
            name = "Instagram",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Rounded outer camera frame
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.5f, 3f)
                horizontalLineTo(16.5f)
                curveTo(18.99f, 3f, 21f, 5.01f, 21f, 7.5f)
                verticalLineTo(16.5f)
                curveTo(21f, 18.99f, 18.99f, 21f, 16.5f, 21f)
                horizontalLineTo(7.5f)
                curveTo(5.01f, 21f, 3f, 18.99f, 3f, 16.5f)
                verticalLineTo(7.5f)
                curveTo(3f, 5.01f, 5.01f, 3f, 7.5f, 3f)
                close()
            }
            // Center lens circle
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 8f)
                curveTo(14.21f, 8f, 16f, 9.79f, 16f, 12f)
                curveTo(16f, 14.21f, 14.21f, 16f, 12f, 16f)
                curveTo(9.79f, 16f, 8f, 14.21f, 8f, 12f)
                curveTo(8f, 9.79f, 9.79f, 8f, 12f, 8f)
                close()
            }
            // Top-right flash dot
            path(fill = SolidColor(Color.White)) {
                moveTo(17.2f, 6.2f)
                curveTo(17.75f, 6.2f, 18.2f, 6.65f, 18.2f, 7.2f)
                curveTo(18.2f, 7.75f, 17.75f, 8.2f, 17.2f, 8.2f)
                curveTo(16.65f, 8.2f, 16.2f, 7.75f, 16.2f, 7.2f)
                curveTo(16.2f, 6.65f, 16.65f, 6.2f, 17.2f, 6.2f)
                close()
            }
        }.build()
    }
}
