package com.yashpandit.eventradar.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TWO_PI = (PI * 2.0).toFloat()
private const val HALF_PI = (PI / 2.0).toFloat()
private const val INV_SQRT2 = 0.70710677f

private const val SPECULAR_AGSL = """
uniform float2 uCenter;
uniform float2 uHalf;
uniform float uRadius;
uniform float uPx;
uniform float uSpot;
uniform float2 uEntry;
uniform float3 uLineColor;
uniform float3 uBaseColor;
uniform float uIntensity;
uniform float2 uWindow;
uniform float uThickness;
uniform float uGlow;

float roundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float wrap01(float v) {
    return v - floor(v);
}

float loopPosition(float2 p, float2 b, float r) {
    float2 inner = b - r;
    float arc = 1.5707963 * r;
    float quarter = inner.x + inner.y + arc;
    float2 a = abs(p);
    float2 q = a - inner;
    float s = (q.x > 0.0 && q.y > 0.0)
        ? inner.y + atan(q.y, q.x) * r
        : ((q.x > q.y) ? min(a.y, inner.y) : inner.y + arc + inner.x - min(a.x, inner.x));
    if (p.x < 0.0) {
        s = (p.y >= 0.0) ? (2.0 * quarter - s) : (2.0 * quarter + s);
    } else if (p.y < 0.0) {
        s = 4.0 * quarter - s;
    }
    return s / max(4.0 * quarter, 0.0001);
}

float lobe(float pos, float center) {
    float gap = abs(wrap01(pos - center + 0.5) - 0.5);
    return 1.0 - smoothstep(uWindow.x, uWindow.x + uWindow.y, gap);
}

half4 main(float2 fragCoord) {
    // Flip Y so rest spot & counter-clockwise loop match React Bits' GLSL shader.
    float2 p = float2(fragCoord.x - uCenter.x, uCenter.y - fragCoord.y);
    float d = roundedBox(p, uHalf, uRadius);
    float pos = loopPosition(p, uHalf, uRadius);
    float key = lobe(pos, uSpot);
    float back = lobe(pos, uSpot + 0.5);
    float streak = key + back * 0.45;
    float width = max(uThickness * uPx * mix(1.0, max(key, back), 0.6), 0.35);
    float band = smoothstep(-width - 0.6, -width + 0.6, d) * (1.0 - smoothstep(-0.6, 0.6, d));
    float hair = smoothstep(-uPx - 0.6, -uPx + 0.6, d) * (1.0 - smoothstep(-0.6, 0.6, d));
    float inside = 1.0 - smoothstep(-0.6, 0.6, d);
    float2 pool = (p - uEntry) / max(uHalf.y * float2(1.6, 1.1), float2(1.0));
    float glowVal = streak * 0.22 * exp(-abs(d + width * 0.5) / (5.0 * uPx))
        + inside * 0.11 * exp(-dot(pool, pool));
    float light = clamp((band * streak + glowVal * uGlow) * uIntensity, 0.0, 1.0);
    float baseA = hair * 0.6;
    float outA = light + baseA * (1.0 - light);
    float3 outRgb = uLineColor * light + uBaseColor * baseA * (1.0 - light);
    return half4(half3(outRgb), half(outA));
}
"""

private fun wrap01(value: Float): Float = value - floor(value)

private fun loopPosition(x: Float, y: Float, halfX: Float, halfY: Float, r: Float): Float {
    val innerX = max(0f, halfX - r)
    val innerY = max(0f, halfY - r)
    val arc = HALF_PI * r
    val quarter = innerX + innerY + arc
    val ax = abs(x)
    val ay = abs(y)
    val qx = ax - innerX
    val qy = ay - innerY
    var s = when {
        qx > 0f && qy > 0f -> innerY + atan2(qy, qx) * r
        qx > qy -> min(ay, innerY)
        else -> innerY + arc + innerX - min(ax, innerX)
    }
    if (x < 0f) {
        s = if (y >= 0f) 2f * quarter - s else 2f * quarter + s
    } else if (y < 0f) {
        s = 4f * quarter - s
    }
    return wrap01(s / max(4f * quarter, 0.0001f))
}

private fun rimPoint(pos: Float, halfX: Float, halfY: Float, r: Float): Pair<Float, Float> {
    val innerX = max(0f, halfX - r)
    val innerY = max(0f, halfY - r)
    val arc = HALF_PI * r
    val quarter = innerX + innerY + arc
    var s = wrap01(pos) * 4f * quarter
    var signX = 1f
    var signY = 1f
    when {
        s > 3f * quarter -> {
            s = 4f * quarter - s
            signY = -1f
        }
        s > 2f * quarter -> {
            s -= 2f * quarter
            signX = -1f
            signY = -1f
        }
        s > quarter -> {
            s = 2f * quarter - s
            signX = -1f
        }
    }
    val x: Float
    val y: Float
    when {
        s <= innerY -> {
            x = halfX
            y = s
        }
        s <= innerY + arc -> {
            val angle = (s - innerY) / max(r, 0.0001f)
            x = innerX + cos(angle) * r
            y = innerY + sin(angle) * r
        }
        else -> {
            x = innerX - (s - innerY - arc)
            y = halfY
        }
    }
    return (x * signX) to (y * signY)
}

private fun restSpot(width: Float, height: Float, r: Float): Float {
    val inset = r * (1f - INV_SQRT2)
    return loopPosition(inset - width / 2f, height / 2f - inset, width / 2f, height / 2f, r)
}

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / max(edge1 - edge0, 0.0001f)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun lobeAlpha(pos: Float, center: Float, core: Float, fade: Float): Float {
    val gap = abs(wrap01(pos - center + 0.5f) - 0.5f)
    return 1f - smoothstep(core, core + fade, gap)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class SpecularShaderHolder {
    val shader = RuntimeShader(SPECULAR_AGSL)
    val brush = ShaderBrush(shader)
}

/**
 * Restored native Jetpack Compose port of React Bits' <SpecularButton />,
 * themed with Ink / Cream fill (primary) and a soft Burnt Orange highlight (tertiary).
 * - API 33+: exact AGSL RuntimeShader (dual-lobe perimeter specular band + inner light pool).
 * - API 26–32: PathMeasure arc-length perimeter strokes + radial pool fallback.
 * - Driven by shared LocalHoloDrift & LocalDeviceTilt; respects "Remove animations".
 */
@Composable
fun SpecularButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    radius: Dp = 16.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
    tintOpacity: Float = 1.0f,
    textColor: Color = MaterialTheme.colorScheme.onPrimary,
    lineColor: Color = MaterialTheme.colorScheme.tertiary,
    baseColor: Color = MaterialTheme.colorScheme.outline,
    intensity: Float = 0.90f,
    idleIntensity: Float = 0.50f,
    shineSizeDeg: Float = 12f,
    shineFadeDeg: Float = 36f,
    thicknessDp: Float = 1.35f,
    glow: Float = 0.78f,
    autoAnimate: Boolean = true,
    speed: Float = 0.35f,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val tiltState = LocalDeviceTilt.current
    val driftState = LocalHoloDrift.current
    val reducedMotion = rememberReducedMotion()

    val pressScale = remember { Animatable(1f) }
    val pressBurst = remember { Animatable(0f) }
    var pointerSpot by remember { mutableFloatStateOf(-1f) }
    var pointerActive by remember { mutableStateOf(false) }

    val shaderHolder = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) SpecularShaderHolder() else null
    }
    val fallbackPath = remember { if (shaderHolder == null) Path() else null }
    val fallbackMeasure = remember { if (shaderHolder == null) PathMeasure() else null }
    val fallbackSegment = remember { if (shaderHolder == null) Path() else null }

    val padPx = with(density) { 12.dp.toPx() }
    val radiusPxTarget = with(density) { radius.toPx() }
    val thicknessPx = with(density) { thicknessDp.dp.toPx() }
    val pxScale = density.density.coerceAtLeast(1f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                val s = pressScale.value
                scaleX = s
                scaleY = s
                alpha = if (enabled) 1f else 0.5f
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (!enabled) disabled()
                this.onClick {
                    if (enabled) {
                        onClick()
                        true
                    } else false
                }
            }
            .pointerInput(enabled, radiusPxTarget, reducedMotion) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val halfX = size.width / 2f
                    val halfY = size.height / 2f
                    val r = min(radiusPxTarget, min(halfX, halfY))
                    pointerSpot = loopPosition(down.position.x - halfX, halfY - down.position.y, halfX, halfY, r)
                    pointerActive = true
                    if (!reducedMotion) {
                        scope.launch { pressScale.animateTo(0.97f, tween(90)) }
                        scope.launch { pressBurst.animateTo(1f, tween(110)) }
                    }

                    val up = waitForUpOrCancellation()
                    pointerActive = false
                    if (!reducedMotion) {
                        scope.launch { pressScale.animateTo(1f, tween(180)) }
                        scope.launch { pressBurst.animateTo(0f, tween(340)) }
                    }
                    if (up != null) onClick()
                }
            }
            .drawBehind {
                val w = size.width
                val h = size.height
                if (w <= 1f || h <= 1f) return@drawBehind
                val r = min(radiusPxTarget, min(w / 2f, h / 2f))
                val halfX = w / 2f
                val halfY = h / 2f

                // Ink (light) or Cream (dark) primary fill
                if (tintOpacity > 0f) {
                    drawRoundRect(
                        color = tint.copy(alpha = tintOpacity.coerceIn(0f, 1f)),
                        topLeft = Offset.Zero,
                        size = size,
                        cornerRadius = CornerRadius(r, r)
                    )
                }

                // Read animated states strictly inside drawBehind => 0 recompositions/frame.
                val tilt = if (enabled && !reducedMotion) tiltState.value else TiltState()
                val burst = pressBurst.value
                val baseSpot = restSpot(w, h, r)
                val spot = when {
                    pointerActive && pointerSpot >= 0f -> pointerSpot
                    !enabled || reducedMotion -> baseSpot
                    autoAnimate -> {
                        val cycles = (speed / 0.35f).roundToInt().coerceAtLeast(1)
                        val orbit = (driftState.value / TWO_PI) * cycles
                        wrap01(orbit + tilt.x * 0.14f - tilt.y * 0.08f)
                    }
                    else -> wrap01(baseSpot + tilt.x * 0.18f - tilt.y * 0.08f)
                }
                val level = when {
                    !enabled -> idleIntensity * 0.45f
                    autoAnimate && !reducedMotion -> 1f
                    else -> idleIntensity
                }
                val effIntensity = (intensity * (level + burst * 0.7f)).coerceAtLeast(0f)
                val winCore = (shineSizeDeg / 360f) + burst * 0.06f
                val winFade = (shineFadeDeg / 360f) + 0.0001f

                val (rimX, rimY) = rimPoint(spot, halfX, halfY, r)
                val rimLen = max(hypot(rimX, rimY), 0.0001f)
                val pull = 1f - min(0.35f * halfY, rimLen) / rimLen
                val entryX = rimX * pull
                val entryY = rimY * pull

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderHolder != null) {
                    val sh = shaderHolder.shader
                    sh.setFloatUniform("uCenter", halfX, halfY)
                    sh.setFloatUniform("uHalf", halfX, halfY)
                    sh.setFloatUniform("uRadius", r)
                    sh.setFloatUniform("uPx", pxScale)
                    sh.setFloatUniform("uSpot", spot)
                    sh.setFloatUniform("uEntry", entryX, entryY)
                    sh.setFloatUniform("uLineColor", lineColor.red, lineColor.green, lineColor.blue)
                    sh.setFloatUniform("uBaseColor", baseColor.red, baseColor.green, baseColor.blue)
                    sh.setFloatUniform("uIntensity", effIntensity)
                    sh.setFloatUniform("uWindow", winCore, winFade)
                    sh.setFloatUniform("uThickness", thicknessPx / pxScale)
                    sh.setFloatUniform("uGlow", glow)

                    drawRect(
                        brush = shaderHolder.brush,
                        topLeft = Offset(-padPx, -padPx),
                        size = Size(w + padPx * 2f, h + padPx * 2f)
                    )
                } else if (fallbackPath != null && fallbackMeasure != null && fallbackSegment != null) {
                    val strokeHair = Stroke(width = pxScale)
                    drawRoundRect(
                        color = baseColor.copy(alpha = 0.6f),
                        topLeft = Offset.Zero,
                        size = size,
                        cornerRadius = CornerRadius(r, r),
                        style = strokeHair
                    )
                    if (glow > 0f && effIntensity > 0f) {
                        val poolCenter = Offset(halfX + entryX, halfY - entryY)
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    lineColor.copy(alpha = (0.14f * glow * effIntensity).coerceIn(0f, 1f)),
                                    Color.Transparent
                                ),
                                center = poolCenter,
                                radius = max(halfY * 1.8f, 1f)
                            ),
                            topLeft = Offset.Zero,
                            size = size,
                            cornerRadius = CornerRadius(r, r)
                        )
                    }
                    fallbackPath.reset()
                    fallbackPath.addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, CornerRadius(r, r))
                    )
                    fallbackMeasure.setPath(fallbackPath, forceClosed = true)
                    val len = fallbackMeasure.length
                    val segments = 32
                    val segLen = len / segments
                    for (i in 0 until segments) {
                        val t = (i + 0.5f) / segments
                        val pos = wrap01(1f - t)
                        val key = lobeAlpha(pos, spot, winCore, winFade)
                        val back = lobeAlpha(pos, wrap01(spot + 0.5f), winCore, winFade)
                        val streak = (key + back * 0.45f) * effIntensity
                        if (streak < 0.02f) continue
                        fallbackSegment.reset()
                        fallbackMeasure.getSegment(i * segLen, (i + 1) * segLen, fallbackSegment, true)
                        if (glow > 0f) {
                            drawPath(
                                path = fallbackSegment,
                                color = lineColor.copy(alpha = (streak * 0.22f * glow).coerceIn(0f, 1f)),
                                style = Stroke(width = thicknessPx * 4f, cap = StrokeCap.Round)
                            )
                        }
                        drawPath(
                            path = fallbackSegment,
                            color = lineColor.copy(alpha = streak.coerceIn(0f, 1f)),
                            style = Stroke(width = thicknessPx * (1f + max(key, back) * 0.55f), cap = StrokeCap.Round)
                        )
                    }
                }
            }
    ) {
        CompositionLocalProvider(
            LocalContentColor provides textColor,
            LocalTextStyle provides MaterialTheme.typography.labelLarge.copy(color = textColor)
        ) {
            Row(
                modifier = Modifier.padding(contentPadding),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}
