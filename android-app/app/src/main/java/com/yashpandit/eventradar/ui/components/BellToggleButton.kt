package com.yashpandit.eventradar.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.pow

private val BellEase = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

/**
 * Native Jetpack Compose port of React Bits' <BellToggle />:
 * - Damped 5-pass pendulum bell swing pivoted at the crown (16%)
 * - Lagging clapper (55ms delay, 1.6x amplitude) + radiating left/right sound waves
 * - Crossfading pill colors/labels + spring-popping red count badge
 * - Zero extra dependencies; respects system reduced-motion setting.
 */
@Composable
fun BellToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    offLabel: String = "Notify me",
    onLabel: String = "You'll be notified",
    count: Int = 0,
    showBadge: Boolean = true,
    showWaves: Boolean = true,
    showClapper: Boolean = true,
    offColor: Color = MaterialTheme.colorScheme.onSurface,
    offBackground: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
    onColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    onBackground: Color = MaterialTheme.colorScheme.secondaryContainer,
    badgeColor: Color = MaterialTheme.colorScheme.tertiary,
    badgeTextColor: Color = MaterialTheme.colorScheme.onTertiary,
    height: Dp = 48.dp,
    radius: Dp = 16.dp,
    ringAmplitudeDeg: Float = 17f,
    ringPasses: Int = 5,
    ringDurationMs: Int = 820,
    enabled: Boolean = true
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val reducedMotion = rememberReducedMotion()

    val bellAngle = remember { Animatable(0f) }
    val clapperAngle = remember { Animatable(0f) }
    val leftWave = remember { Animatable(0f) }
    val rightWave = remember { Animatable(0f) }
    var prevCount by remember { mutableIntStateOf(count) }
    var userInitiated by remember { mutableStateOf(false) }

    suspend fun runSwing(amplitude: Float, passes: Int, totalMs: Int) {
        if (reducedMotion || passes <= 0 || totalMs <= 0) return
        val passMs = (totalMs / (passes + 1)).coerceAtLeast(45)

        val clapperJob = if (showClapper) {
            scope.launch {
                delay(55L)
                for (k in 0 until passes) {
                    val target = amplitude * 1.6f * (1f - k.toFloat() / passes).pow(1f) * if (k % 2 == 1) 1f else -1f
                    clapperAngle.animateTo(target, tween(passMs, easing = BellEase))
                }
                clapperAngle.animateTo(0f, tween(passMs, easing = BellEase))
            }
        } else null

        val waveJob = if (showWaves) {
            scope.launch {
                for (k in 0 until passes) {
                    val strength = (1f - k.toFloat() / passes)
                    val target = if (k % 2 == 1) rightWave else leftWave
                    launch {
                        target.snapTo(0.05f * strength)
                        target.animateTo(strength, tween(130))
                        target.animateTo(0f, tween(220))
                    }
                    delay(passMs.toLong())
                }
            }
        } else null

        for (k in 0 until passes) {
            val target = amplitude * (1f - k.toFloat() / passes).pow(1f) * if (k % 2 == 1) 1f else -1f
            bellAngle.animateTo(target, tween(passMs, easing = BellEase))
        }
        bellAngle.animateTo(0f, tween(passMs, easing = BellEase))
        clapperJob?.join()
        waveJob?.join()
    }

    LaunchedEffect(checked) {
        if (checked && userInitiated && !reducedMotion) {
            runSwing(ringAmplitudeDeg, ringPasses, ringDurationMs)
        }
        userInitiated = false
    }

    LaunchedEffect(count) {
        if (count > prevCount && checked && !reducedMotion) {
            runSwing(ringAmplitudeDeg * 0.4f, 3, 420)
        }
        prevCount = count
    }

    val bg by animateColorAsState(if (checked) onBackground else offBackground, tween(200), label = "bt_bg")
    val ink by animateColorAsState(if (checked) onColor else offColor, tween(200), label = "bt_ink")
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = spring(stiffness = 600f, dampingRatio = 0.72f),
        label = "bt_press"
    )
    val labelText = if (checked) onLabel else offLabel
    val showCountBadge = showBadge && checked && count > 0

    Surface(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.55f
            }
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy))
            .semantics { contentDescription = labelText },
        shape = RoundedCornerShape(radius),
        color = bg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .semantics { toggleableState = ToggleableState(checked) }
                .clickable(
                    enabled = enabled,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Switch
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    userInitiated = true
                    onCheckedChange(!checked)
                }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                // Sound wave arcs radiating left & right on each swing
                if (showWaves) {
                    Canvas(modifier = Modifier.size(30.dp)) {
                        val lw = leftWave.value
                        val rw = rightWave.value
                        val sw = 1.4.dp.toPx()
                        if (lw > 0.02f) {
                            val pad = (1f - lw) * 3.dp.toPx()
                            drawArc(
                                color = ink.copy(alpha = lw * 0.85f),
                                startAngle = 145f,
                                sweepAngle = 60f,
                                useCenter = false,
                                topLeft = Offset(pad, pad + 3.dp.toPx()),
                                size = androidx.compose.ui.geometry.Size(12.dp.toPx(), 12.dp.toPx()),
                                style = Stroke(sw, cap = StrokeCap.Round)
                            )
                        }
                        if (rw > 0.02f) {
                            val pad = (1f - rw) * 3.dp.toPx()
                            drawArc(
                                color = ink.copy(alpha = rw * 0.85f),
                                startAngle = -25f,
                                sweepAngle = 60f,
                                useCenter = false,
                                topLeft = Offset(size.width - 12.dp.toPx() - pad, pad + 3.dp.toPx()),
                                size = androidx.compose.ui.geometry.Size(12.dp.toPx(), 12.dp.toPx()),
                                style = Stroke(sw, cap = StrokeCap.Round)
                            )
                        }
                    }
                }

                // Bell body pivoted at crown (16%)
                Canvas(
                    modifier = Modifier
                        .size(19.dp)
                        .graphicsLayer {
                            rotationZ = bellAngle.value
                            transformOrigin = TransformOrigin(0.5f, 0.16f)
                        }
                ) {
                    val u = size.minDimension / 24f
                    val body = Path().apply {
                        moveTo(6f * u, 16.5f * u)
                        lineTo(6f * u, 10f * u)
                        arcTo(
                            Rect(6f * u, 4f * u, 18f * u, 16f * u),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = false
                        )
                        lineTo(18f * u, 16.5f * u)
                        lineTo(19.6f * u, 18.8f * u)
                        lineTo(4.4f * u, 18.8f * u)
                        close()
                    }
                    drawPath(body, color = ink, style = Stroke(2.0f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawLine(ink, Offset(12f * u, 2.5f * u), Offset(12f * u, 4.0f * u), strokeWidth = 2.0f * u, cap = StrokeCap.Round)
                }

                // Lagging clapper swinging a beat behind the bell body
                if (showClapper) {
                    Canvas(
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer {
                                rotationZ = clapperAngle.value
                                transformOrigin = TransformOrigin(0.5f, 0.16f)
                            }
                    ) {
                        val u = size.minDimension / 24f
                        rotate(0f) {
                            drawCircle(color = ink, radius = 1.85f * u, center = Offset(12f * u, 20.6f * u))
                        }
                    }
                }

                // Animated unread / armed reminder badge
                this@Row.AnimatedVisibility(
                    visible = showCountBadge,
                    enter = scaleIn(spring(dampingRatio = 0.55f, stiffness = 420f)) + fadeIn(tween(120)),
                    exit = scaleOut(tween(120)) + fadeOut(tween(100)),
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 9.dp, y = (-10).dp)
                ) {
                    Surface(shape = CircleShape, color = badgeColor) {
                        Text(
                            text = if (count > 9) "9+" else "$count",
                            color = badgeTextColor,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = labelText,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(100)) },
                label = "bt_label"
            ) { txt ->
                Text(
                    text = txt,
                    color = ink,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
