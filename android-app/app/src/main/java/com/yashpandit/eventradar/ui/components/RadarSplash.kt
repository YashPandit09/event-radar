package com.yashpandit.eventradar.ui.components

import androidx.compose.ui.res.stringResource
import com.yashpandit.eventradar.R

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.yashpandit.eventradar.ui.theme.RadarSplashTokens
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val RADAR_TAU = (PI * 2.0).toFloat()
private const val RADAR_HISTORY = 4
private const val RADAR_MAX_TARGETS = 16

private val RADAR_BG = RadarSplashTokens.Background
private val RADAR_ACCENT = RadarSplashTokens.Accent
private val RADAR_CORE = RadarSplashTokens.Text
private val RADAR_SUBTITLE = RadarSplashTokens.MutedText
private val RADAR_EXIT_EASE = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private class SeededRng(seed: Int) {
    private var a: UInt = seed.toUInt()
    fun next(): Float {
        a += 0x6d2b79f5u
        var t = a
        t = (t xor (t shr 15)) * (t or 1u)
        t = t xor (t + ((t xor (t shr 7)) * (t or 61u)))
        return ((t xor (t shr 14)).toDouble() / 4294967296.0).toFloat()
    }
}

private class RadarEcho(val x: Float, val y: Float, val time: Float)

private class RadarContact(
    var x: Float,
    var y: Float,
    var heading: Float,
    var velocity: Float,
    var turn: Float,
    val echoes: MutableList<RadarEcho> = mutableListOf()
) {
    fun reset(rng: SeededRng, inward: Boolean) {
        val angle = rng.next() * RADAR_TAU
        val radius = if (inward) 0.94f else 0.2f + rng.next() * 0.68f
        x = sin(angle) * radius
        y = cos(angle) * radius
        heading = if (inward) angle + PI.toFloat() + (rng.next() - 0.5f) * 1.6f else rng.next() * RADAR_TAU
        velocity = 0.012f + rng.next() * 0.03f
        turn = (rng.next() - 0.5f) * 0.18f
    }
}

private class ClutterSpeck(
    val x: Float,
    val y: Float,
    val bearing: Float,
    val radiusDp: Float,
    val strength: Float
)

private fun wrapTau(angle: Float): Float {
    var v = angle % RADAR_TAU
    if (v < 0f) v += RADAR_TAU
    return v
}

private fun radarSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Native Jetpack Compose port of React Bits' <Radar /> used as the cold-launch
 * startup animation for MaukaScout.
 *
 * Features:
 * - Concentric range rings drawn arc-by-arc on intro, outer bezel, 180 bearing ticks,
 *   12 spokes, 4 cardinal axes with range tick marks, and center hub.
 * - Sweeping phosphor beam with exponential trailing afterglow + leading edge glow.
 * - Seeded clutter speckles + 6 moving radar contacts with trailing echoes and
 *   expanding cubic ease-out sonar ping rings when swept.
 * - Touch/drag lights up nearby grid heat and drops a contact ping on sweep pass.
 * - Zero extra dependencies; reads animation state solely inside Canvas draw phase.
 */
@Composable
fun RadarSplash(
    visible: Boolean,
    onFinished: () -> Unit,
    color: Color = RADAR_ACCENT,
    durationMs: Long = 2200L,
    scale: Float = 0.9f,
    ringCount: Int = 6,
    spokeCount: Int = 12,
    targets: Int = 6,
    clutter: Float = 0.35f,
    trail: Float = 0.35f,
    speed: Float = 1.4f
) {
    val reducedMotion = rememberReducedMotion()

    val clockState = remember { mutableFloatStateOf(0f) }
    val sweepState = remember { mutableFloatStateOf(0f) }
    val sweptState = remember { mutableFloatStateOf(0f) }
    val introState = remember { mutableFloatStateOf(if (reducedMotion) 1f else 0f) }
    val touchPlaneState = remember { mutableStateOf<Offset?>(null) }
    val heatState = remember { mutableFloatStateOf(0f) }
    val titleAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }

    val safeTargets = targets.coerceIn(0, RADAR_MAX_TARGETS)
    val safeRings = ringCount.coerceIn(1, 12)
    val safeSpokes = spokeCount.coerceIn(0, 36)
    val trailRad = (trail.coerceIn(0.05f, 1f) * RADAR_TAU * 0.5f)

    // Pre-seeded deterministic contacts + clutter specks (zero allocations per frame)
    val rng = remember { SeededRng(7919) }
    val contacts = remember(safeTargets) {
        val localRng = SeededRng(7919)
        List(safeTargets) {
            RadarContact(0f, 0f, 0f, 0f, 0f).apply {
                reset(localRng, inward = false)
            }
        }
    }
    val cursorEchoes = remember { mutableListOf<RadarEcho>() }
    val clutterSpecks = remember(clutter) {
        val localRng = SeededRng(31337)
        val count = (clutter.coerceIn(0f, 1f) * 260f).toInt()
        buildList(count) {
            repeat(count) {
                val r = 0.14f + localRng.next().pow(0.75f) * 0.81f
                val a = localRng.next() * RADAR_TAU
                val x = sin(a) * r
                val y = cos(a) * r
                val edgeFade = 1f - radarSmoothstep(0.6f, 0.98f, r)
                add(
                    ClutterSpeck(
                        x = x,
                        y = y,
                        bearing = wrapTau(a),
                        radiusDp = 0.7f + localRng.next() * 1.4f,
                        strength = (0.28f + localRng.next() * 0.72f) * (0.4f + 0.6f * edgeFade)
                    )
                )
            }
        }
    }

    // Precompute sweep gradient stops for smooth exponential decay trailing behind 1.0f (+X)
    val sweepStops = remember(color, trail) {
        val arcFrac = (trail.coerceIn(0.05f, 1f) * 0.5f).coerceIn(0.08f, 0.55f)
        val start = (1f - arcFrac).coerceIn(0f, 0.9f)
        arrayOf(
            0.0f to Color.Transparent,
            start to Color.Transparent,
            start + arcFrac * 0.30f to color.copy(alpha = 0.03f),
            start + arcFrac * 0.58f to color.copy(alpha = 0.09f),
            start + arcFrac * 0.82f to color.copy(alpha = 0.21f),
            start + arcFrac * 0.95f to color.copy(alpha = 0.38f),
            1.0f to color.copy(alpha = 0.56f)
        )
    }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        if (reducedMotion) {
            // Seed a couple of visible echoes for the static frame.
            contacts.forEachIndexed { idx, c ->
                c.echoes.clear()
                c.echoes.add(RadarEcho(c.x, c.y, -idx * 0.2f))
            }
            delay(350L)
            onFinished()
            return@LaunchedEffect
        }
        val finishSec = durationMs.coerceAtLeast(800L) / 1000f
        val introSec = min(finishSec * 0.78f, 1.85f)
        val periodSec = 2.6f // Crisp full rotation inside the splash window
        val direction = if (speed < 0f) -1f else 1f
        val absSpeed = abs(speed).coerceAtLeast(0.1f)

        var lastSec = 0f
        val t0 = System.nanoTime()
        while (true) {
            val nanos = withFrameNanos { it }
            val sec = ((nanos - t0) / 1_000_000_000.0).toFloat().coerceAtLeast(0f)
            val dt = (sec - lastSec).coerceIn(0f, 0.05f)
            lastSec = sec

            val intro = (sec / introSec).coerceIn(0f, 1f)
            val ramp = 0.32f + 0.68f * ((intro - 0.2f) / 0.8f).coerceIn(0f, 1f)
            val step = dt * absSpeed * ramp
            val delta = (step / periodSec) * RADAR_TAU
            val prevSweep = sweepState.floatValue
            val nextSwept = sweptState.floatValue + delta

            fun record(list: MutableList<RadarEcho>, ex: Float, ey: Float) {
                list.add(0, RadarEcho(ex, ey, sec))
                if (list.size > RADAR_HISTORY) list.removeAt(list.lastIndex)
            }
            fun passed(px: Float, py: Float): Boolean {
                val bearing = atan2(px, py)
                val gap = wrapTau(direction * (bearing - prevSweep))
                return gap > 0f && gap <= delta
            }

            for (i in contacts.indices) {
                val c = contacts[i]
                c.heading += c.turn * step
                c.x += sin(c.heading) * c.velocity * step
                c.y += cos(c.heading) * c.velocity * step
                if (hypot(c.x, c.y) > 0.96f) c.reset(rng, inward = true)
                if (passed(c.x, c.y)) record(c.echoes, c.x, c.y)
            }
            touchPlaneState.value?.let { tp ->
                if (hypot(tp.x, tp.y) < 0.98f && passed(tp.x, tp.y)) {
                    record(cursorEchoes, tp.x, tp.y)
                }
            }

            val goalHeat = if (touchPlaneState.value != null) 1f else 0f
            heatState.floatValue += (goalHeat - heatState.floatValue) * (1f - exp(-dt * 8f))

            clockState.floatValue = sec
            introState.floatValue = intro
            sweptState.floatValue = nextSwept
            sweepState.floatValue = wrapTau(prevSweep + direction * delta)

            titleAlpha.snapTo(radarSmoothstep(0.10f, 0.58f, sec))

            if (sec >= finishSec) break
        }
        onFinished()
    }

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(durationMillis = 340, easing = RADAR_EXIT_EASE))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RADAR_BG)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onFinished() })
                }
                .pointerInput(scale) {
                    detectDragGestures(
                        onDragStart = { pos ->
                            val r = min(size.width, size.height) * 0.5f * scale
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            touchPlaneState.value = Offset((pos.x - cx) / r, (cy - pos.y) / r)
                        },
                        onDrag = { change, _ ->
                            val r = min(size.width, size.height) * 0.5f * scale
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            touchPlaneState.value = Offset((change.position.x - cx) / r, (cy - change.position.y) / r)
                        },
                        onDragEnd = { touchPlaneState.value = null },
                        onDragCancel = { touchPlaneState.value = null }
                    )
                }
        ) {
            // Full-screen phosphor Radar scope
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val center = Offset(w * 0.5f, h * 0.5f)
                val radius = min(w, h) * 0.5f * scale
                val linePx = 1.dp.toPx()

                val intro = introState.floatValue
                val sweepRad = sweepState.floatValue
                val swept = sweptState.floatValue
                val now = clockState.floatValue
                val dir = if (speed < 0f) -1f else 1f
                val sweepIn = radarSmoothstep(0.32f, 0.92f, intro)
                val spokesIn = radarSmoothstep(0.28f, 0.78f, intro)
                val ticksIn = radarSmoothstep(0.45f, 0.88f, intro)
                val bezelIn = radarSmoothstep(0.55f, 0.92f, intro)

                // Solid always-dark Ink Black backdrop matching system splash
                drawRect(color = RADAR_BG)

                // Soft outer ambient radar glow
                if (sweepIn > 0.01f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to color.copy(alpha = 0.07f * sweepIn),
                            0.65f to color.copy(alpha = 0.03f * sweepIn),
                            1.0f to Color.Transparent,
                            center = center,
                            radius = radius * 1.18f
                        ),
                        radius = radius * 1.18f,
                        center = center
                    )
                }

                // Sweep trailing afterglow + leading ray
                if (sweepIn > 0.01f) {
                    val sweepDeg = Math.toDegrees(sweepRad.toDouble()).toFloat()
                    rotate(degrees = sweepDeg - 90f, pivot = center) {
                        val trailScale = (swept / trailRad).coerceIn(0f, 1f)
                        drawCircle(
                            brush = Brush.sweepGradient(*sweepStops, center = center),
                            radius = radius,
                            center = center,
                            alpha = (sweepIn * (0.28f + 0.72f * trailScale)).coerceIn(0f, 1f)
                        )
                        // Soft bloom behind leading edge
                        drawLine(
                            color = color.copy(alpha = 0.42f * sweepIn),
                            start = center,
                            end = Offset(center.x + radius, center.y),
                            strokeWidth = linePx * 4.5f,
                            cap = StrokeCap.Round
                        )
                        // Crisp phosphor leading beam
                        drawLine(
                            color = RADAR_CORE.copy(alpha = 0.92f * sweepIn),
                            start = center,
                            end = Offset(center.x + radius, center.y),
                            strokeWidth = linePx * 1.45f,
                            cap = StrokeCap.Round
                        )
                    }
                }

                // Concentric range rings drawn in arc-by-arc on intro
                for (i in 1 until safeRings) {
                    val ringR = radius * (i.toFloat() / safeRings)
                    val arc = (intro * (safeRings + 3f) - i).coerceIn(0f, 1f)
                    if (arc <= 0.005f) continue
                    val sweepAngle = arc * 360f
                    drawArc(
                        color = color.copy(alpha = 0.14f),
                        startAngle = -90f,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        topLeft = Offset(center.x - ringR, center.y - ringR),
                        size = Size(ringR * 2f, ringR * 2f),
                        style = Stroke(width = linePx)
                    )
                }

                // Outer scope ring
                val outerArc = (intro * (safeRings + 3f) - safeRings).coerceIn(0f, 1f)
                if (outerArc > 0.005f) {
                    drawArc(
                        color = color.copy(alpha = 0.28f),
                        startAngle = -90f,
                        sweepAngle = outerArc * 360f,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = linePx * 1.2f)
                    )
                }

                // Outer bezel circle
                if (bezelIn > 0.01f) {
                    drawCircle(
                        color = color.copy(alpha = 0.10f * bezelIn),
                        radius = radius * 1.065f,
                        center = center,
                        style = Stroke(width = linePx)
                    )
                }

                // Radial spokes + 4 cardinal axes + range tick marks
                if (spokesIn > 0.01f) {
                    if (safeSpokes > 0) {
                        val innerStart = radius * 0.10f
                        for (s in 0 until safeSpokes) {
                            val angle = (s.toFloat() / safeSpokes) * RADAR_TAU
                            val dx = sin(angle)
                            val dy = -cos(angle)
                            val isCardinal = (safeSpokes % 4 == 0) && (s % (safeSpokes / 4) == 0)
                            drawLine(
                                color = color.copy(alpha = (if (isCardinal) 0.12f else 0.06f) * spokesIn),
                                start = Offset(center.x + dx * innerStart, center.y + dy * innerStart),
                                end = Offset(center.x + dx * radius, center.y + dy * radius),
                                strokeWidth = linePx
                            )
                        }
                    }
                    // Range ticks along the 4 cardinal axes
                    val totalTicks = safeRings * 5
                    val tickHalf = 2.6.dp.toPx()
                    for (t in 2 until totalTicks) {
                        val frac = t.toFloat() / totalTicks
                        val rr = radius * frac
                        val a = (if (t % 5 == 0) 0.24f else 0.12f) * spokesIn
                        drawLine(color.copy(alpha = a), Offset(center.x - tickHalf, center.y - rr), Offset(center.x + tickHalf, center.y - rr), linePx)
                        drawLine(color.copy(alpha = a), Offset(center.x - tickHalf, center.y + rr), Offset(center.x + tickHalf, center.y + rr), linePx)
                        drawLine(color.copy(alpha = a), Offset(center.x - rr, center.y - tickHalf), Offset(center.x - rr, center.y + tickHalf), linePx)
                        drawLine(color.copy(alpha = a), Offset(center.x + rr, center.y - tickHalf), Offset(center.x + rr, center.y + tickHalf), linePx)
                    }
                    // Center hub
                    drawCircle(
                        color = color.copy(alpha = 0.28f * spokesIn),
                        radius = radius * 0.022f,
                        center = center,
                        style = Stroke(width = linePx)
                    )
                    drawCircle(
                        color = RADAR_CORE.copy(alpha = 0.65f * spokesIn),
                        radius = 2.2.dp.toPx(),
                        center = center
                    )
                }

                // 180 bearing ticks around perimeter
                if (ticksIn > 0.01f) {
                    val tickCount = 180
                    for (i in 0 until tickCount) {
                        val angle = (i.toFloat() / tickCount) * RADAR_TAU
                        val dx = sin(angle)
                        val dy = -cos(angle)
                        val isMajor = i % 15 == 0
                        val isMid = i % 5 == 0
                        val len = radius * when {
                            isMajor -> 0.05f
                            isMid -> 0.03f
                            else -> 0.016f
                        }
                        val alpha = when {
                            isMajor -> 0.30f
                            isMid -> 0.20f
                            else -> 0.10f
                        } * ticksIn
                        drawLine(
                            color = color.copy(alpha = alpha),
                            start = Offset(center.x + dx * radius, center.y + dy * radius),
                            end = Offset(center.x + dx * (radius + len), center.y + dy * (radius + len)),
                            strokeWidth = if (isMajor) linePx * 1.2f else linePx * 0.85f
                        )
                    }
                }

                // Speckled clutter returns lit behind the beam
                if (sweepIn > 0.01f && clutterSpecks.isNotEmpty()) {
                    for (i in clutterSpecks.indices) {
                        val sp = clutterSpecks[i]
                        val behind = wrapTau(dir * (sweepRad - sp.bearing))
                        if (behind > swept || behind > trailRad * 1.35f) continue
                        val tr = exp(-behind / trailRad) * sweepIn
                        if (tr < 0.04f) continue
                        val sx = center.x + sp.x * radius
                        val sy = center.y - sp.y * radius
                        drawCircle(
                            color = color.copy(alpha = (tr * sp.strength * 0.48f).coerceIn(0f, 1f)),
                            radius = sp.radiusDp.dp.toPx(),
                            center = Offset(sx, sy)
                        )
                    }
                }

                // Touch heat illumination glow
                val heat = heatState.floatValue
                val tp = touchPlaneState.value
                if (heat > 0.01f && tp != null) {
                    val hp = Offset(center.x + tp.x * radius, center.y - tp.y * radius)
                    val hr = radius * 0.28f
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to color.copy(alpha = 0.28f * heat),
                            1f to Color.Transparent,
                            center = hp,
                            radius = hr
                        ),
                        radius = hr,
                        center = hp
                    )
                }

                // Radar target echoes + expanding sonar ping rings
                val persistSec = 2.6f / abs(speed).coerceAtLeast(0.1f) * 1.1f
                fun drawContactEchoes(echoes: List<RadarEcho>, strength: Float) {
                    for (idx in echoes.indices) {
                        val echo = echoes[idx]
                        val age = (now - echo.time).coerceAtLeast(0f)
                        val fade = exp(-age / persistSec) * (if (idx == 0) 1f else 0.72f)
                        if (fade < 0.015f) continue
                        val ep = Offset(center.x + echo.x * radius, center.y - echo.y * radius)
                        val glowR = (if (idx == 0) 10.dp else 6.dp).toPx()
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to color.copy(alpha = (0.55f * fade * strength).coerceIn(0f, 1f)),
                                1f to Color.Transparent,
                                center = ep,
                                radius = glowR
                            ),
                            radius = glowR,
                            center = ep
                        )
                        drawCircle(
                            color = (if (idx == 0) RADAR_CORE else color).copy(alpha = (fade * strength).coerceIn(0f, 1f)),
                            radius = (if (idx == 0) 3.2.dp else 2.1.dp).toPx(),
                            center = ep
                        )
                        if (idx == 0 && age < 1.35f) {
                            val prog = (age / 1.35f).coerceIn(0f, 1f)
                            val eased = 1f - (1f - prog).pow(3)
                            val ringAlpha = (1f - prog) * (1f - prog) * strength * 0.85f
                            drawCircle(
                                color = color.copy(alpha = ringAlpha.coerceIn(0f, 1f)),
                                radius = (4.dp + 24.dp * eased).toPx(),
                                center = ep,
                                style = Stroke(width = linePx * 1.25f)
                            )
                        }
                    }
                }

                for (i in contacts.indices) {
                    drawContactEchoes(contacts[i].echoes, 1f)
                }
                drawContactEchoes(cursorEchoes, 1.25f)
            }

            // Keep the wordmark below the scope so the hub and sweep stay unobstructed.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(bottom = 52.dp)
                    .graphicsLayer { alpha = titleAlpha.value }
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    color = RADAR_CORE,
                    style = MaterialTheme.typography.titleLarge,
                    letterSpacing = 0.6.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Scanning events & internships",
                    color = RADAR_SUBTITLE,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}
