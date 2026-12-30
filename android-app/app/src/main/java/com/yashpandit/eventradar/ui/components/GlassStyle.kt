package com.yashpandit.eventradar.ui.components

import android.animation.ValueAnimator
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yashpandit.eventradar.ui.theme.LocalIsDarkTheme
import com.yashpandit.eventradar.ui.theme.LocalRadarGlass
import com.yashpandit.eventradar.ui.theme.RadarRadii

/**
 * Observes system "Remove animations" (ValueAnimator.areAnimatorsEnabled()) and
 * refreshes whenever the Activity resumes so live setting toggles are respected.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var reduced by remember {
        mutableStateOf(!runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reduced = !runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return reduced
}

@Stable
class GlassBackdropState(val layer: GraphicsLayer) {
    var originInRoot by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberGlassBackdrop(): GlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdropState(layer) }
}

/**
 * Records scrolling content + static neutral glows into [backdrop] so both the
 * frosted Header and BottomBar sample one shared layer with zero duplicate layouts.
 * Apply BEFORE background modifiers so opaque tones are captured inside the layer.
 */
fun Modifier.glassBackdropSource(backdrop: GlassBackdropState): Modifier =
    this
        .onGloballyPositioned { coords -> backdrop.originInRoot = coords.positionInRoot() }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        }

/** Soft, static neutral monochrome radial glows behind the list (no orange, no rainbow). */
@Composable
fun Modifier.neutralAmbientBackground(): Modifier {
    val bg = MaterialTheme.colorScheme.background
    val glass = LocalRadarGlass.current
    return this.drawBehind {
        drawRect(color = bg)
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to glass.bgGlowPrimary,
                1.0f to Color.Transparent,
                center = Offset(size.width * 0.14f, size.height * 0.12f),
                radius = size.width * 0.92f
            ),
            radius = size.width * 0.92f,
            center = Offset(size.width * 0.14f, size.height * 0.12f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to glass.bgGlowSecondary,
                1.0f to Color.Transparent,
                center = Offset(size.width * 0.88f, size.height * 0.84f),
                radius = size.width * 0.95f
            ),
            radius = size.width * 0.95f,
            center = Offset(size.width * 0.88f, size.height * 0.84f)
        )
    }
}

/**
 * Single reusable frosted-glass container for Header and BottomBar:
 * - Android 12+ (API 31+): real 24dp backdrop blur sampled from [backdrop] + bar tint.
 * - Below Android 12: same tint at 95% opacity with crisp top-to-bottom highlight edge.
 */
@Composable
fun FrostedGlassBar(
    backdrop: GlassBackdropState,
    shape: Shape,
    modifier: Modifier = Modifier,
    bottomDividerOnly: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalIsDarkTheme.current
    val glass = LocalRadarGlass.current
    val density = LocalDensity.current
    val supportsBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val blurPx = with(density) { glass.blurRadius.toPx() }.coerceAtLeast(1f)
    val renderEffect: RenderEffect? = remember(supportsBlur, blurPx) {
        if (supportsBlur) {
            AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                .asComposeRenderEffect()
        } else null
    }
    var barOrigin by remember { mutableStateOf(Offset.Zero) }
    val tintAlpha = if (supportsBlur) glass.barTintAlpha else glass.fallbackBarTintAlpha
    val edgeBrush = remember(glass.edgeTop, glass.edgeBottom) {
        Brush.verticalGradient(0f to glass.edgeTop, 1f to glass.edgeBottom)
    }
    val sheenBrush = remember(glass.edgeTop, glass.edgeBottom, dark) {
        Brush.linearGradient(
            0.0f to glass.edgeTop.copy(alpha = if (dark) 0.08f else 0.24f),
            0.42f to Color.Transparent,
            1.0f to glass.edgeBottom.copy(alpha = if (dark) 0.03f else 0.10f)
        )
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords -> barOrigin = coords.positionInRoot() }
            .then(
                if (!bottomDividerOnly) {
                    Modifier.shadow(
                        elevation = if (dark) 14.dp else 10.dp,
                        shape = shape,
                        ambientColor = colors.scrim.copy(alpha = if (dark) 0.45f else 0.12f),
                        spotColor = colors.scrim.copy(alpha = if (dark) 0.45f else 0.14f)
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
    ) {
        if (supportsBlur && renderEffect != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { this.renderEffect = renderEffect }
                    .drawBehind {
                        if (backdrop.layer.size.width > 0 && backdrop.layer.size.height > 0) {
                            val dx = barOrigin.x - backdrop.originInRoot.x
                            val dy = barOrigin.y - backdrop.originInRoot.y
                            translate(left = -dx, top = -dy) {
                                drawLayer(backdrop.layer)
                            }
                        }
                    }
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(colors.surfaceContainer.copy(alpha = tintAlpha))
                .background(sheenBrush)
                .then(
                    if (bottomDividerOnly) {
                        Modifier.drawBehind {
                            val stroke = 1.dp.toPx()
                            drawLine(
                                color = colors.outlineVariant,
                                start = Offset(0f, size.height - stroke * 0.5f),
                                end = Offset(size.width, size.height - stroke * 0.5f),
                                strokeWidth = stroke
                            )
                        }
                    } else {
                        Modifier.border(width = 1.dp, brush = edgeBrush, shape = shape)
                    }
                )
        )
        content()
    }
}

/**
 * Simulated glass for scrolling cards (NO live blur for smooth 60–120fps scrolling):
 * - Translucent fill (#FFFDF8 @ 70% light / #F3EEE3 @ 6% dark)
 * - 1dp top-to-bottom white highlight edge (80% -> 20% light / 18% -> 4% dark)
 * - Light mode adds 1dp outlineVariant underneath so card edges stay distinct on Cream.
 */
@Composable
fun Modifier.simulatedGlassCard(shape: Shape = RadarRadii.Card): Modifier {
    val glass = LocalRadarGlass.current
    val outline = MaterialTheme.colorScheme.outlineVariant
    val edgeBrush = remember(glass.edgeTop, glass.edgeBottom) {
        Brush.verticalGradient(0f to glass.edgeTop, 1f to glass.edgeBottom)
    }
    val innerEdgeInset = 1.dp
    return this
        .clip(shape)
        .background(glass.cardFill, shape)
        .then(
            if (glass.cardNeedsOutlineVariant) {
                Modifier
                    .border(1.dp, outline, shape)
                    .drawWithContent {
                        drawContent()
                        val strokePx = 1.dp.toPx()
                        val insetPx = innerEdgeInset.toPx()
                        val cr = 19.dp.toPx()
                        drawRoundRect(
                            brush = edgeBrush,
                            topLeft = Offset(insetPx, insetPx),
                            size = androidx.compose.ui.geometry.Size(
                                (size.width - insetPx * 2f).coerceAtLeast(0f),
                                (size.height - insetPx * 2f).coerceAtLeast(0f)
                            ),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(cr, cr),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx)
                        )
                    }
            } else {
                Modifier.border(1.dp, edgeBrush, shape)
            }
        )
}

/**
 * Returns frosted translucency for sheets/dialogs only when system cross-window blur
 * is active (API 31+); otherwise returns a solid surface so unblurred text never bleeds through.
 */
@Composable
fun rememberFrostedSheetColor(base: Color): Color {
    val context = LocalContext.current
    val glass = LocalRadarGlass.current
    val crossWindowBlur = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
            }.getOrDefault(false)
        } else {
            false
        }
    }
    return base.copy(alpha = if (crossWindowBlur) glass.sheetAlpha else glass.fallbackSheetAlpha)
}

/**
 * Enables native cross-window blur behind ModalBottomSheet / AlertDialog windows
 * on Android 12+ when the device reports isCrossWindowBlurEnabled == true.
 */
@Composable
fun EnableWindowBlurBehind(blurRadiusDp: Int = 24) {
    val view = LocalView.current
    val density = LocalDensity.current
    val blurPx = with(density) { blurRadiusDp.dp.toPx() }.toInt().coerceAtLeast(1)

    DisposableEffect(view, blurPx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val window = (view.parent as? DialogWindowProvider)?.window
            val enabled = runCatching { window?.windowManager?.isCrossWindowBlurEnabled == true }.getOrDefault(false)
            if (window != null && enabled) {
                runCatching {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    val lp = window.attributes
                    lp.blurBehindRadius = blurPx
                    window.attributes = lp
                }
            }
            onDispose {
                if (window != null && enabled) {
                    runCatching {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                        val lp = window.attributes
                        lp.blurBehindRadius = 0
                        window.attributes = lp
                    }
                }
            }
        } else {
            onDispose { }
        }
    }
}
