package com.yashpandit.eventradar.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yashpandit.eventradar.ui.theme.LocalIsDarkTheme
import com.yashpandit.eventradar.ui.theme.LocalRadarGlass
import kotlin.math.abs
import kotlin.math.sin

enum class HoloPreset { Gold, Cosmos, Silver }

@Immutable
data class TiltState(val x: Float = 0f, val y: Float = 0f)

private val DefaultTiltState: State<TiltState> = mutableStateOf(TiltState())
private val DefaultDriftState: State<Float> = mutableFloatStateOf(0f)
private val DefaultScrollPaused: State<Boolean> = mutableStateOf(false)

val LocalDeviceTilt = staticCompositionLocalOf<State<TiltState>> { DefaultTiltState }
val LocalHoloDrift = staticCompositionLocalOf<State<Float>> { DefaultDriftState }
val LocalScrollPaused = staticCompositionLocalOf<State<Boolean>> { DefaultScrollPaused }

/**
 * Single shared tilt sensor + shared idle drift phase exposed as State objects.
 * Reading `.value` only inside graphicsLayer / drawWithContent guarantees
 * that light movement does not trigger recomposition of the card contents.
 */
@Composable
fun ProvideDeviceTilt(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reducedMotion = rememberReducedMotion()
    val tiltState = remember { mutableStateOf(TiltState()) }
    val driftState: State<Float> = if (!reducedMotion) {
        rememberInfiniteTransition(label = "shared_holo_drift").animateFloat(
            initialValue = 0f,
            // The two axes run at 1 and 0.7 cycles. Ten orbits wrap both without a jump.
            targetValue = 62.831853f,
            animationSpec = infiniteRepeatable(tween(90_000, easing = LinearEasing), RepeatMode.Restart),
            label = "shared_holo_phase"
        )
    } else {
        DefaultDriftState
    }

    DisposableEffect(lifecycleOwner, reducedMotion) {
        if (reducedMotion) {
            tiltState.value = TiltState()
            return@DisposableEffect onDispose { }
        }
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensor == null) return@DisposableEffect onDispose { }

        var smoothX = 0f
        var smoothY = 0f
        var registered = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val nx = (event.values[0] / 9.81f).coerceIn(-1f, 1f)
                val ny = ((event.values[1] - 4.5f) / 9.81f).coerceIn(-1f, 1f)
                smoothX += (nx - smoothX) * 0.14f
                smoothY += (ny - smoothY) * 0.14f
                val prev = tiltState.value
                if (abs(smoothX - prev.x) > 0.015f || abs(smoothY - prev.y) > 0.015f) {
                    tiltState.value = TiltState(smoothX, smoothY)
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun start() {
            if (!registered) {
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                registered = true
            }
        }
        fun stop() {
            if (registered) {
                sm.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> start()
                Lifecycle.Event.ON_PAUSE -> stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) start()

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stop()
        }
    }

    CompositionLocalProvider(
        LocalDeviceTilt provides tiltState,
        LocalHoloDrift provides driftState,
        content = content
    )
}

/**
 * Restored GPU-accelerated Jetpack Compose port of React Bits' <HoloCard />,
 * recolored to Cream & Burnt Orange theme tokens (no rainbow colors).
 * Uses SrcOver translucent gradients + draw-phase-only State reads and zero
 * pointerInput modifiers so scrolling and swiping stay completely unobstructed.
 */
@Composable
fun HoloCardFrame(
    preset: HoloPreset,
    modifier: Modifier = Modifier,
    radius: Dp = 20.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalRadarGlass.current
    val dark = LocalIsDarkTheme.current
    val tiltState = LocalDeviceTilt.current
    val driftState = LocalHoloDrift.current
    val scrollPaused = LocalScrollPaused.current
    val reducedMotion = rememberReducedMotion()

    val foilAlpha = when (preset) {
        HoloPreset.Gold -> if (dark) 0.14f else 0.12f
        HoloPreset.Cosmos -> if (dark) 0.09f else 0.08f
        HoloPreset.Silver -> if (dark) 0.04f else 0.04f
    }
    val borderStrokeWidth = when (preset) {
        HoloPreset.Gold -> 1.35.dp
        HoloPreset.Cosmos -> 1.1.dp
        HoloPreset.Silver -> 1.0.dp
    }

    val creamTone = if (dark) colors.primary else colors.surfaceBright
    val warmCream = colors.secondaryContainer
    val orangeTone = colors.tertiary
    val defaultOutline = colors.outlineVariant

    val foilOverlayColors = remember(preset, foilAlpha, creamTone, warmCream, orangeTone) {
        when (preset) {
            HoloPreset.Gold -> listOf(
                orangeTone, creamTone, orangeTone.copy(alpha = 0.72f), warmCream, orangeTone
            )
            HoloPreset.Cosmos -> listOf(
                warmCream, orangeTone.copy(alpha = 0.75f), creamTone, warmCream
            )
            HoloPreset.Silver -> listOf(
                creamTone, warmCream, creamTone
            )
        }.map { it.copy(alpha = foilAlpha) }
    }

    val rimColors = remember(preset, dark, creamTone, orangeTone, defaultOutline, glass.edgeTop, glass.edgeBottom) {
        when (preset) {
            HoloPreset.Gold -> listOf(
                orangeTone.copy(alpha = if (dark) 0.65f else 0.55f),
                glass.edgeTop,
                orangeTone.copy(alpha = if (dark) 0.35f else 0.28f),
                creamTone.copy(alpha = if (dark) 0.30f else 0.55f),
                orangeTone.copy(alpha = if (dark) 0.55f else 0.45f)
            )
            HoloPreset.Cosmos -> listOf(
                orangeTone.copy(alpha = if (dark) 0.40f else 0.34f),
                glass.edgeTop,
                defaultOutline,
                glass.edgeBottom,
                orangeTone.copy(alpha = if (dark) 0.28f else 0.24f)
            )
            HoloPreset.Silver -> listOf(
                if (dark) glass.edgeTop else defaultOutline,
                if (dark) glass.edgeBottom else glass.edgeTop,
                if (dark) glass.edgeBottom else defaultOutline
            )
        }
    }

    val glareColors = remember(preset, creamTone, orangeTone, dark) {
        val alpha = when (preset) {
            HoloPreset.Gold -> if (dark) 0.11f else 0.16f
            HoloPreset.Cosmos -> if (dark) 0.08f else 0.12f
            HoloPreset.Silver -> if (dark) 0.05f else 0.08f
        }
        val glareTint = if (preset == HoloPreset.Gold) orangeTone else creamTone
        listOf(glareTint.copy(alpha = alpha), Color.Transparent)
    }

    val shape = RoundedCornerShape(radius)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                if (!reducedMotion && preset != HoloPreset.Silver && !scrollPaused.value) {
                    val t = tiltState.value
                    rotationY = (t.x * 3.6f).coerceIn(-4.2f, 4.2f)
                    rotationX = (t.y * 2.4f).coerceIn(-3.0f, 3.0f)
                    cameraDistance = 16f * density
                }
            }
            .clip(shape)
            .drawWithContent {
                drawContent()

                val isPaused = scrollPaused.value
                val t = if (reducedMotion || isPaused) TiltState() else tiltState.value
                val d = if (reducedMotion || isPaused || preset == HoloPreset.Silver) 0f else driftState.value
                val lightX = (0.5f - t.x * 0.65f + sin(d) * 0.16f).coerceIn(0f, 1f)
                val lightY = (0.45f + t.y * 0.65f + sin(d * 0.7f + 1.2f) * 0.14f).coerceIn(0f, 1f)
                val w = size.width
                val h = size.height
                val cr = CornerRadius(radius.toPx(), radius.toPx())
                val shiftX = (lightX - 0.5f) * w * 1.15f
                val shiftY = (lightY - 0.5f) * h * 0.9f

                // Cream & Burnt Orange foil sheen (no offscreen readback)
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = foilOverlayColors,
                        start = Offset(shiftX - w * 0.25f, shiftY - h * 0.35f),
                        end = Offset(shiftX + w * 1.15f, shiftY + h * 1.25f)
                    ),
                    cornerRadius = cr
                )

                // Soft specular glare following tilt light
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = glareColors,
                        center = Offset(w * lightX, h * lightY),
                        radius = w * 0.68f
                    ),
                    cornerRadius = cr
                )

                // Cream & Burnt Orange sheen rim
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = rimColors,
                        start = Offset(shiftX, 0f),
                        end = Offset(w + shiftX * 0.6f, h + shiftY * 0.5f)
                    ),
                    cornerRadius = cr,
                    style = Stroke(width = borderStrokeWidth.toPx())
                )
            },
        content = content
    )
}
