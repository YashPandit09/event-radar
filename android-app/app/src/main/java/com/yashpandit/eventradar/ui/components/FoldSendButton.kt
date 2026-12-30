package com.yashpandit.eventradar.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class FoldStage { Ready, Fold, Wait, Fly, Done, Error }

private val FoldEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun triLerp(start: Float, mid: Float, end: Float, t: Float): Float =
    if (t < 0.5f) lerpF(start, mid, t * 2f) else lerpF(mid, end, (t - 0.5f) * 2f)

/**
 * Native Jetpack Compose port of React Bits' <FoldSend /> animated action button:
 * folds the paper plane, collapses the matte pill while awaiting async action,
 * launches diagonally with contrail ribbons on success -> checkmark, or shows
 * a retry arrow on failure. Zero extra dependencies; respects system reduced motion.
 */
@Composable
fun FoldSendButton(
    onSend: suspend () -> Result<Unit>,
    label: String,
    modifier: Modifier = Modifier,
    pendingLabel: String = "Sending",
    successLabel: String = "Sent",
    retryLabel: String = "Try again",
    background: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    borderColor: Color = background,
    successColor: Color = contentColor,
    errorColor: Color = MaterialTheme.colorScheme.error,
    height: Dp = 48.dp,
    radius: Dp = 16.dp,
    foldDurationMs: Int = 480,
    flightDurationMs: Int = 570,
    resetDelayMs: Long = 1700L,
    enabled: Boolean = true,
    onSuccess: (() -> Unit)? = null,
    onError: ((Throwable?) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val reducedMotion = rememberReducedMotion()

    var stage by remember { mutableStateOf(FoldStage.Ready) }
    var busy by remember { mutableStateOf(false) }

    val foldProgress = remember { Animatable(0f) }
    val flyProgress = remember { Animatable(0f) }
    val checkProgress = remember { Animatable(0f) }

    val pending = stage == FoldStage.Fold || stage == FoldStage.Wait || stage == FoldStage.Fly
    val done = stage == FoldStage.Done
    val failed = stage == FoldStage.Error

    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled && !pending && !done) 0.965f else 1f,
        animationSpec = spring(stiffness = 520f, dampingRatio = 0.72f),
        label = "fold_press_scale"
    )

    val effectiveFoldMs = if (reducedMotion) 0 else foldDurationMs.coerceAtLeast(0)
    val effectiveFlightMs = if (reducedMotion) 0 else flightDurationMs.coerceAtLeast(0)
    val surfaceAnimMs = if (reducedMotion) 0 else effectiveFoldMs.coerceAtMost(320)

    val currentRadius by animateDpAsState(
        targetValue = if (pending) (radius + 4.dp).coerceAtMost(height / 2) else radius.coerceAtMost(height / 2),
        animationSpec = tween(durationMillis = surfaceAnimMs, easing = FoldEase),
        label = "surface_radius"
    )

    val hoverY = if (stage == FoldStage.Wait && !reducedMotion) {
        rememberInfiniteTransition(label = "wait_hover").animateFloat(
            initialValue = 0f,
            targetValue = -2.5f,
            animationSpec = infiniteRepeatable(tween(580, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "hover_y"
        ).value
    } else 0f

    val activeText = when (stage) {
        FoldStage.Done -> successLabel
        FoldStage.Error -> retryLabel
        FoldStage.Fold, FoldStage.Wait, FoldStage.Fly -> pendingLabel
        FoldStage.Ready -> label
    }

    fun trigger() {
        if (!enabled || busy) return
        busy = true
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            foldProgress.snapTo(0f)
            flyProgress.snapTo(0f)
            checkProgress.snapTo(0f)
            stage = FoldStage.Fold

            // Start async request concurrently with the fold animation.
            var outcome: Result<Unit>? = null
            val requestJob = launch { outcome = onSend() }

            if (effectiveFoldMs > 0) {
                foldProgress.animateTo(1f, tween(effectiveFoldMs, easing = FastOutSlowInEasing))
            } else {
                foldProgress.snapTo(1f)
            }

            if (outcome == null) {
                stage = FoldStage.Wait
                requestJob.join()
            }

            val finalRes = outcome ?: Result.failure(IllegalStateException("No result"))
            if (finalRes.isFailure) {
                stage = FoldStage.Error
                busy = false
                if (!reducedMotion) {
                    checkProgress.animateTo(1f, tween(surfaceAnimMs.coerceAtLeast(180), easing = FoldEase))
                } else {
                    checkProgress.snapTo(1f)
                }
                onError?.invoke(finalRes.exceptionOrNull())
                return@launch
            }

            if (effectiveFlightMs > 0) {
                stage = FoldStage.Fly
                flyProgress.animateTo(1f, tween(effectiveFlightMs, easing = FastOutLinearInEasing))
            }
            stage = FoldStage.Done
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (!reducedMotion) {
                checkProgress.animateTo(1f, tween(surfaceAnimMs.coerceAtLeast(220), easing = FoldEase))
            } else {
                checkProgress.snapTo(1f)
            }
            onSuccess?.invoke()
            delay(resetDelayMs.coerceAtLeast(400L))
            stage = FoldStage.Ready
            foldProgress.snapTo(0f)
            flyProgress.snapTo(0f)
            checkProgress.snapTo(0f)
            busy = false
        }
    }

    LaunchedEffect(enabled) {
        if (!enabled && stage == FoldStage.Error) {
            stage = FoldStage.Ready
            busy = false
        }
    }

    val glyphSize = (height * 0.46f).coerceIn(18.dp, 26.dp)
    val a11yText = if (failed) "Send failed. $retryLabel" else activeText

    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                transformOrigin = TransformOrigin.Center
            }
            .alpha(if (enabled) 1f else 0.48f)
            .semantics { contentDescription = a11yText },
        contentAlignment = Alignment.Center
    ) {
        val targetSurfaceWidth = when {
            pending -> (height + 12.dp).coerceAtMost(maxWidth)
            done -> (height + 44.dp + (successLabel.length * 8.5f).dp).coerceAtMost(maxWidth)
            else -> maxWidth
        }
        val surfaceWidth by animateDpAsState(
            targetValue = targetSurfaceWidth,
            animationSpec = tween(durationMillis = surfaceAnimMs, easing = FoldEase),
            label = "surface_width_dp"
        )

        // Collapsing matte pill surface
        Box(
            modifier = Modifier
                .width(surfaceWidth)
                .height(height)
                .clip(RoundedCornerShape(currentRadius))
                .background(background)
                .border(1.dp, borderColor, RoundedCornerShape(currentRadius))
                .clickable(
                    enabled = enabled && !pending && !done,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = { trigger() }
                )
        )

        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            // Morphing plane / takeoff / checkmark / retry icon
            Canvas(modifier = Modifier.size(glyphSize)) {
                val u = size.minDimension / 32f
                val strokeW = 2.15f * u

                when {
                    done -> {
                        val full = Path().apply {
                            moveTo(5.5f * u, 16f * u)
                            lineTo(12.5f * u, 23f * u)
                            lineTo(26.5f * u, 9f * u)
                        }
                        val out = Path()
                        PathMeasure().apply {
                            setPath(full, false)
                            getSegment(0f, length * checkProgress.value, out, true)
                        }
                        drawPath(
                            path = out,
                            color = successColor,
                            style = Stroke(width = 2.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }

                    failed -> {
                        val rot = lerpF(-110f, 0f, checkProgress.value)
                        rotate(rot, pivot = Offset(16f * u, 16f * u)) {
                            val arrow = Path().apply {
                                arcTo(
                                    androidx.compose.ui.geometry.Rect(
                                        left = 5f * u, top = 5f * u, right = 27f * u, bottom = 27f * u
                                    ),
                                    startAngleDegrees = 205f,
                                    sweepAngleDegrees = 305f,
                                    forceMoveTo = false
                                )
                            }
                            drawPath(
                                path = arrow,
                                color = errorColor,
                                style = Stroke(width = 2.5f * u, cap = StrokeCap.Round)
                            )
                            val head = Path().apply {
                                moveTo(5f * u, 4f * u)
                                lineTo(5f * u, 12f * u)
                                lineTo(13f * u, 12f * u)
                            }
                            drawPath(
                                path = head,
                                color = errorColor,
                                style = Stroke(width = 2.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }

                    else -> {
                        val ft = if (stage == FoldStage.Fold) foldProgress.value else if (pending) 1f else 0f
                        val flyT = if (stage == FoldStage.Fly) flyProgress.value else 0f

                        // Flight contrail ribbons
                        if (stage == FoldStage.Fly && !reducedMotion) {
                            val trailAlpha = (1f - flyT).coerceIn(0f, 1f) * 0.55f
                            val p1 = Path().apply {
                                moveTo(-6f * u, 17f * u)
                                quadraticTo(42f * u, 12f * u, 118f * u, -86f * u)
                            }
                            val p2 = Path().apply {
                                moveTo(2f * u, 23f * u)
                                quadraticTo(38f * u, 18f * u, 92f * u, -42f * u)
                            }
                            val seg1 = Path()
                            val seg2 = Path()
                            PathMeasure().apply {
                                setPath(p1, false)
                                getSegment(length * (flyT * 0.55f), length * (flyT * 0.95f), seg1, true)
                                setPath(p2, false)
                                getSegment(length * (flyT * 0.45f), length * (flyT * 0.85f), seg2, true)
                            }
                            drawPath(seg1, contentColor.copy(alpha = trailAlpha), style = Stroke(1.9f * u, cap = StrokeCap.Round))
                            drawPath(seg2, contentColor.copy(alpha = trailAlpha * 0.7f), style = Stroke(1.4f * u, cap = StrokeCap.Round))
                        }

                        val tx = if (stage == FoldStage.Fly) flyT * size.width * 2.1f else 0f
                        val ty = when (stage) {
                            FoldStage.Fly -> -flyT * size.height * 2.0f
                            FoldStage.Wait -> if (reducedMotion) 0f else hoverY * u
                            else -> 0f
                        }
                        val rotDeg = when (stage) {
                            FoldStage.Fly -> lerpF(0f, -38f, flyT)
                            FoldStage.Fold -> -14f * kotlin.math.sin(ft * Math.PI).toFloat()
                            FoldStage.Wait -> if (reducedMotion) 0f else hoverY * 1.4f
                            else -> 0f
                        }
                        val planeScale = when (stage) {
                            FoldStage.Fly -> lerpF(1.04f, 0.55f, flyT)
                            FoldStage.Fold -> 1f - 0.13f * kotlin.math.sin(ft * Math.PI).toFloat()
                            else -> 1f
                        }
                        val planeAlpha = if (stage == FoldStage.Fly) (1f - flyT * 1.15f).coerceIn(0f, 1f) else 1f
                        val drawColor = contentColor.copy(alpha = planeAlpha)

                        translate(left = tx, top = ty) {
                            rotate(rotDeg, pivot = Offset(16f * u, 16f * u)) {
                                scale(planeScale, pivot = Offset(16f * u, 16f * u)) {
                                    // Outer wing polygon morph (exact React Bits coordinates)
                                    val body = Path().apply {
                                        moveTo(triLerp(4f, 4f, 4f, ft) * u, triLerp(12f, 11f, 9f, ft) * u)
                                        lineTo(triLerp(27f, 28f, 29f, ft) * u, triLerp(4f, 9f, 11.5f, ft) * u)
                                        lineTo(triLerp(20.5f, 9f, 9f, ft) * u, triLerp(28f, 23f, 27f, ft) * u)
                                        lineTo(triLerp(14f, 12f, 11f, ft) * u, triLerp(18f, 16f, 16f, ft) * u)
                                        close()
                                    }
                                    drawPath(
                                        path = body,
                                        color = drawColor,
                                        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )

                                    // Center fold crease
                                    val crease = Path().apply {
                                        moveTo(triLerp(14f, 12f, 11f, ft) * u, triLerp(18f, 15f, 15.5f, ft) * u)
                                        lineTo(triLerp(27.5f, 28f, 29f, ft) * u, triLerp(4.5f, 10f, 12f, ft) * u)
                                    }
                                    drawPath(
                                        path = crease,
                                        color = drawColor,
                                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                    )

                                    // Under-wing shadow flap appears as paper folds
                                    if (ft > 0.05f) {
                                        val flap = Path().apply {
                                            moveTo(triLerp(14f, 12f, 11f, ft) * u, triLerp(18f, 15f, 15.5f, ft) * u)
                                            lineTo(triLerp(14f, 9f, 16f, ft) * u, triLerp(18f, 22f, 22f, ft) * u)
                                            lineTo(triLerp(14f, 15f, 17f, ft) * u, triLerp(18f, 18f, 14.5f, ft) * u)
                                            close()
                                        }
                                        drawPath(flap, color = drawColor.copy(alpha = planeAlpha * 0.29f * ft))
                                        drawPath(flap, color = drawColor.copy(alpha = planeAlpha * ft), style = Stroke(1.45f * u, join = StrokeJoin.Round))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!pending) {
                AnimatedContent(
                    targetState = activeText,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(100)) },
                    label = "fold_label"
                ) { text ->
                    Text(
                        text = text,
                        color = when {
                            done -> successColor
                            failed -> errorColor
                            else -> contentColor
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 9.dp)
                    )
                }
            }
        }
    }
}
