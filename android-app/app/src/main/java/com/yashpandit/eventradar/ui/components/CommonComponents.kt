package com.yashpandit.eventradar.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yashpandit.eventradar.model.EventUi
import com.yashpandit.eventradar.model.InternshipUi
import com.yashpandit.eventradar.ui.theme.RadarRadii
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun RadarFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = RadarRadii.Chip,
        modifier = modifier.heightIn(min = 48.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surface.copy(alpha = 0f),
            labelColor = colors.onSurface,
            selectedContainerColor = colors.primary,
            selectedLabelColor = colors.onPrimary
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = colors.outline,
            selectedBorderColor = colors.primary,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp
        ),
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
        }
    )
}

@Composable
fun FilterBar(
    options: List<String>,
    selected: String,
    sortLabel: String? = null,
    onToggleSort: (() -> Unit)? = null,
    selectedExtras: List<String> = emptyList(),
    onSelect: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (sortLabel != null && onToggleSort != null) {
            OutlinedButton(
                onClick = onToggleSort,
                shape = RadarRadii.Chip,
                border = BorderStroke(1.dp, colors.outline),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 40.dp).defaultMinSize(minHeight = 40.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface)
            ) {
                Text(
                    text = sortLabel,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
            VerticalDivider(modifier = Modifier.height(24.dp), color = colors.outlineVariant)
        }
        options.forEach { label ->
            RadarFilterChip(
                label = label,
                selected = selected == label || label in selectedExtras,
                onClick = { onSelect(label) }
            )
        }
    }
}

@Composable
fun StatusBadge(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    icon: ImageVector? = null
) {
    Surface(
        color = containerColor,
        shape = RadarRadii.Badge
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = text,
                color = contentColor,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun UrgencyBadge(text: String, isClosedOrPast: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    if (isClosedOrPast) {
        StatusBadge(
            text = text,
            containerColor = colors.surfaceContainerHighest,
            contentColor = colors.onSurfaceVariant
        )
    } else {
        StatusBadge(
            text = text,
            containerColor = colors.tertiaryContainer,
            contentColor = colors.onTertiaryContainer,
            icon = RadarIcons.Clock
        )
    }
}

@Composable
fun ScorePill(text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.primary, shape = RadarRadii.Badge) {
        Text(
            text = text,
            color = colors.onPrimary,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun BulletLine(
    text: String,
    maxLines: Int = 2,
    bulletColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier = Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp, end = 8.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(bulletColor)
        )
        Text(
            text = formatDatesInText(text),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Strict, scroll-safe swipe card:
 * - Commits ONLY on release when |offsetX| >= 45% of card width (no fling commits).
 * - Locks onto horizontal swipe ONLY when |dx| > touchSlop && |dx| > 2 * |dy|.
 * - Fires one light haptic tick when crossing 45%, springs back cleanly below it.
 * - Background strictly matches the card's shape & size, painted only inside the revealed strip,
 *   with icon + label fading in smoothly as drag progresses.
 */
@Composable
fun SwipeableRadarCard(
    rightLabel: String,
    onSwipeRight: () -> Unit,
    onSwipeLeft: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        Box(modifier = modifier.fillMaxWidth()) { content() }
        return
    }
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotion()
    val currentRight by rememberUpdatedState(onSwipeRight)
    val currentLeft by rememberUpdatedState(onSwipeLeft)

    val offsetPx = remember { mutableFloatStateOf(0f) }
    val settleAnim = remember { Animatable(0f) }
    val cardWidthPx = remember { mutableFloatStateOf(1f) }
    val fgClipPath = remember { Path() }
    val rightColor = colors.primary
    val leftColor = colors.surfaceContainerHighest

    fun animateBackToRest() {
        val start = offsetPx.floatValue
        if (abs(start) < 0.5f) {
            offsetPx.floatValue = 0f
            return
        }
        if (reducedMotion) {
            offsetPx.floatValue = 0f
            return
        }
        scope.launch {
            settleAnim.snapTo(start)
            settleAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) {
                offsetPx.floatValue = value
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { sz -> cardWidthPx.floatValue = sz.width.toFloat().coerceAtLeast(1f) }
            .clip(RadarRadii.Card)
            .pointerInput(reducedMotion) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var dragging = false
                    var crossedThreshold = false

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break

                            val delta = change.positionChange()
                            if (!dragging) {
                                if (change.isConsumed) break
                                totalDx += delta.x
                                totalDy += delta.y
                                val absX = abs(totalDx)
                                val absY = abs(totalDy)
                                if (absX > touchSlop && absX > absY * 2f) {
                                    dragging = true
                                    change.consume()
                                    val maxDrag = cardWidthPx.floatValue * 0.65f
                                    offsetPx.floatValue = totalDx.coerceIn(-maxDrag, maxDrag)
                                } else if (absY > touchSlop && absX <= absY * 2f) {
                                    // Vertical gesture wins; let LazyColumn / PullToRefresh scroll.
                                    break
                                }
                            } else {
                                change.consume()
                                val width = cardWidthPx.floatValue
                                val maxDrag = width * 0.65f
                                val next = (offsetPx.floatValue + delta.x).coerceIn(-maxDrag, maxDrag)
                                offsetPx.floatValue = next
                                val overThreshold = abs(next) >= width * 0.45f
                                if (overThreshold && !crossedThreshold) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                crossedThreshold = overThreshold
                            }
                        }

                        if (dragging) {
                            val finalOffset = offsetPx.floatValue
                            val threshold = cardWidthPx.floatValue * 0.45f
                            if (finalOffset >= threshold) {
                                currentRight()
                            } else if (finalOffset <= -threshold) {
                                currentLeft()
                            }
                        }
                    } finally {
                        if (dragging) {
                            animateBackToRest()
                        }
                    }
                }
            }
    ) {
        // Revealed-area-only background matching exact card shape & size (0 bleed under translucent card)
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithContent {
                    val x = offsetPx.floatValue
                    if (abs(x) < 1f) return@drawWithContent
                    val cr = CornerRadius(20.dp.toPx(), 20.dp.toPx())
                    fgClipPath.reset()
                    fgClipPath.addRoundRect(RoundRect(x, 0f, x + size.width, size.height, cr))
                    clipPath(fgClipPath, ClipOp.Difference) {
                        drawRect(color = if (x > 0f) rightColor else leftColor)
                        this@drawWithContent.drawContent()
                    }
                }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = 24.dp)
                    .graphicsLayer {
                        val x = offsetPx.floatValue
                        val thresh = (cardWidthPx.floatValue * 0.45f).coerceAtLeast(1f)
                        val p = ((x / thresh) - 0.12f) / 0.88f
                        alpha = if (x > 2f) p.coerceIn(0f, 1f) else 0f
                        val s = 0.88f + 0.12f * p.coerceIn(0f, 1f)
                        scaleX = s
                        scaleY = s
                    }
            ) {
                Icon(Icons.Default.Star, contentDescription = null, tint = colors.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text(rightLabel, color = colors.onPrimary, style = MaterialTheme.typography.labelLarge)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(horizontal = 24.dp)
                    .graphicsLayer {
                        val x = offsetPx.floatValue
                        val thresh = (cardWidthPx.floatValue * 0.45f).coerceAtLeast(1f)
                        val p = ((-x / thresh) - 0.12f) / 0.88f
                        alpha = if (x < -2f) p.coerceIn(0f, 1f) else 0f
                        val s = 0.88f + 0.12f * p.coerceIn(0f, 1f)
                        scaleX = s
                        scaleY = s
                    }
            ) {
                Text("Skipped", color = colors.onSurface, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Default.Close, contentDescription = null, tint = colors.onSurface)
            }
        }

        // Sliding foreground card (zero recompositions during drag)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetPx.floatValue }
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventSummaryCard(evUi: EventUi, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ev = evUi.item
    val preset = when {
        ev.rating >= 8.8 -> HoloPreset.Gold
        ev.rating >= 8.0 -> HoloPreset.Cosmos
        else -> HoloPreset.Silver
    }
    val feePart = ev.fees.ifBlank { "Unconfirmed" }
        .replace(Regex("\\s*\\([^)]*\\)"), "")
        .trim()
        .let { if (it.isBlank()) "Unconfirmed" else if (it.length > 22) it.take(20).trimEnd() + "…" else it }
    val displayMeta = buildList {
        add(evUi.startDate?.let(::formatDisplayDate) ?: formatDisplayDate(ev.startDate, fallback = "Date TBD"))
        if (ev.city.isNotBlank() && !ev.city.equals("Unconfirmed", true)) add(ev.city)
        add(feePart)
    }.joinToString(" · ")

    HoloCardFrame(preset = preset, radius = 20.dp) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .simulatedGlassCard(RadarRadii.Card)
                .clickable(onClick = onClick)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    ev.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                )
                ScorePill(evUi.ratingText)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (ev.myStatus.equals("New", true)) {
                    if (!evUi.isPast && !evUi.registrationClosed)
                        StatusBadge(if (evUi.fresh) "NEW" else "OPEN", colors.secondaryContainer, colors.onSecondaryContainer)
                } else {
                    StatusBadge(
                        ev.myStatus,
                        containerColor = if (ev.myStatus.equals("Skipped", true)) colors.surfaceContainerHighest else colors.secondaryContainer,
                        contentColor = if (ev.myStatus.equals("Skipped", true)) colors.onSurfaceVariant else colors.onSecondaryContainer
                    )
                }
                evUi.urgencyLabel?.let { UrgencyBadge(it, isClosedOrPast = evUi.isPast || evUi.registrationClosed) }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = displayMeta,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            evUi.cardBullets.take(3).forEach { bullet ->
                BulletLine(bullet, maxLines = 1)
            }
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InternshipSummaryCard(intUi: InternshipUi, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val item = intUi.item
    val displayMeta = buildList {
        if (item.workMode.isNotBlank() && !item.workMode.equals("Unconfirmed", true)) add(item.workMode)
        if (item.location.isNotBlank() && !item.location.equals("Unconfirmed", true)) add(item.location)
        add(item.stipend.ifBlank { "Stipend Unconfirmed" })
    }.joinToString(" · ")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .simulatedGlassCard(RadarRadii.Card)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        item.role,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        item.company,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ScorePill(intUi.ratingText)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (item.myStatus.equals("New", true)) {
                    if (!intUi.isClosed) StatusBadge(if (intUi.fresh) "NEW" else "OPEN", colors.secondaryContainer, colors.onSecondaryContainer)
                } else {
                    StatusBadge(
                        item.myStatus,
                        containerColor = if (item.myStatus.equals("Skipped", true) || item.myStatus.equals("Rejected", true)) colors.surfaceContainerHighest else colors.secondaryContainer,
                        contentColor = if (item.myStatus.equals("Skipped", true) || item.myStatus.equals("Rejected", true)) colors.onSurfaceVariant else colors.onSecondaryContainer
                    )
                }
                intUi.urgencyLabel?.let { UrgencyBadge(it, isClosedOrPast = intUi.isClosed) }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = displayMeta,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            intUi.cardBullets.take(3).forEach { bullet ->
                BulletLine(bullet, maxLines = 1)
            }
        }
    }
}

@Composable
fun BannerMessage(
    text: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    onClick: (() -> Unit)? = null
) {
    Surface(
        color = containerColor,
        shape = RadarRadii.Button,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
            Text(
                text = text,
                color = contentColor,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                Text(
                    text = trailing,
                    color = contentColor,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
fun SkeletonListPlaceholder(count: Int = 5, topPadding: androidx.compose.ui.unit.Dp = 0.dp) {
    val colors = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val alpha = if (reducedMotion) {
        0.7f
    } else {
        val transition = rememberInfiniteTransition(label = "skeleton")
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.9f,
            animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
            label = "pulse"
        ).value
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = topPadding + 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(count) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(alpha)
            .simulatedGlassCard(RadarRadii.Card)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(modifier = Modifier.fillMaxWidth(0.72f).height(16.dp).clip(RadarRadii.Badge).background(colors.surfaceContainerHighest))
                    Box(modifier = Modifier.fillMaxWidth(0.42f).height(12.dp).clip(RadarRadii.Badge).background(colors.surfaceContainerHighest))
                    Box(modifier = Modifier.fillMaxWidth(0.9f).height(12.dp).clip(RadarRadii.Badge).background(colors.surfaceContainerHighest))
                }
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    // Lists measure rows with unbounded height. Only a standalone screen should own a scroll state.
    Box(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.simulatedGlassCard(RadarRadii.Card)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                if (actionLabel != null && onAction != null) {
                    Spacer(Modifier.height(16.dp))
                    SpecularButton(
                        onClick = onAction,
                        radius = 16.dp,
                        tint = colors.primary,
                        tintOpacity = 1.0f,
                        textColor = colors.onPrimary,
                        lineColor = colors.tertiary,
                        baseColor = colors.outline,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = colors.onPrimary)
                    }
                }
            }
        }
    }
}
