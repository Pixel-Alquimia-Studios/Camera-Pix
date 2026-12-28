package com.mooncamera.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mooncamera.app.ui.theme.LocalFluentColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Represents a labeled focal/zoom preset stop dynamically generated from device hardware range.
 */
data class ZoomStop(
    val ratio: Float,
    val label: String,
    val normalized: Float
)

/**
 * Formats a zoom multiplier cleanly (e.g., 0.6x, 1x, 12.5x, 30x, 100x).
 */
fun formatZoomLabel(zoom: Float): String {
    val roundedInt = zoom.roundToInt()
    return if (abs(zoom - roundedInt) < 0.04f) {
        "${roundedInt}x"
    } else {
        String.format(Locale.US, "%.1fx", zoom)
    }
}

private fun zoomToNorm(zoom: Float, minZoom: Float, maxZoom: Float): Float {
    val safeMin = minZoom.coerceAtLeast(0.1f)
    val safeMax = maxZoom.coerceAtLeast(safeMin + 0.01f)
    val clamped = zoom.coerceIn(safeMin, safeMax)
    val logSpan = ln((safeMax / safeMin).toDouble())
    if (logSpan <= 1e-6) return 0f
    return (ln((clamped / safeMin).toDouble()) / logSpan).toFloat().coerceIn(0f, 1f)
}

private fun normToZoom(norm: Float, minZoom: Float, maxZoom: Float): Float {
    val safeMin = minZoom.coerceAtLeast(0.1f)
    val safeMax = maxZoom.coerceAtLeast(safeMin + 0.01f)
    val clamped = norm.coerceIn(0f, 1f)
    return (safeMin * exp(clamped * ln((safeMax / safeMin).toDouble()))).toFloat()
        .coerceIn(safeMin, safeMax)
}

/**
 * Dynamically builds evenly-spaced zoom preset labels from the actual lens/device zoom range.
 * Automatically adds 0.6x when ultra-wide is supported (minZoom <= 0.6f).
 */
fun buildZoomStops(minZoom: Float, maxZoom: Float): List<ZoomStop> {
    val safeMin = minZoom.coerceAtLeast(0.1f)
    val safeMax = maxZoom.coerceAtLeast(safeMin + 0.05f)
    val candidates = mutableListOf<Float>()

    // Guarantee 0.6x step whenever the camera supports ultra-wide (<= 0.6f)
    if (safeMin <= 0.62f) {
        candidates.add(0.6f.coerceIn(safeMin, safeMax))
    } else if (safeMin < 0.92f) {
        candidates.add(safeMin)
    }

    if (1f in safeMin..safeMax) {
        candidates.add(1f)
    }

    val standardStops = listOf(2f, 3f, 5f, 10f, 15f, 20f, 30f, 50f, 60f, 80f, 100f, 120f, 150f, 200f)
    for (stop in standardStops) {
        if (stop > safeMin * 1.15f && stop < safeMax * 0.88f) {
            candidates.add(stop)
        }
    }

    candidates.add(safeMax)

    // Choose a visually balanced subset (max 6 labels) that never overlaps in log space
    val sorted = candidates.distinctBy { (it * 10f).roundToInt() }.sorted()
    val mapped = sorted.map { ZoomStop(it, formatZoomLabel(it), zoomToNorm(it, safeMin, safeMax)) }

    if (mapped.size <= 6) return mapped

    val picked = mutableListOf<ZoomStop>()
    val first = mapped.first()
    val last = mapped.last()
    val minGap = 0.14f

    picked.add(first)
    for (i in 1 until mapped.lastIndex) {
        val candidate = mapped[i]
        val mustKeep = abs(candidate.ratio - 1f) < 0.05f || abs(candidate.ratio - 0.6f) < 0.03f
        val farFromPrev = candidate.normalized - picked.last().normalized >= minGap
        val farFromLast = last.normalized - candidate.normalized >= minGap * 0.85f
        if ((mustKeep || farFromPrev) && farFromLast && picked.size < 5) {
            // Avoid crowding if a mustKeep stop sits too close to the previous non-anchor stop
            if (mustKeep && !farFromPrev && picked.size > 1) {
                picked[picked.lastIndex] = candidate
            } else {
                picked.add(candidate)
            }
        }
    }
    picked.add(last)
    return picked.distinctBy { it.label }.sortedBy { it.ratio }
}

/**
 * High-performance Fluent Design ZoomDial (graduated wheel tape + dynamic tappable labels).
 * - Logarithmic scale so ultra-wide, 1x, telephoto, and max digital zoom all feel balanced.
 * - Drag inertia via spline decay and crisp haptic tick feedback at each tick/stop.
 * - Zero heavy allocations during draw/drag for smooth 120fps on devices like Xiaomi 15T.
 */
@Composable
fun ZoomDial(
    currentZoom: Float,
    minZoom: Float,
    maxZoom: Float,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    val view = LocalView.current
    val fluent = LocalFluentColors.current
    val scope = rememberCoroutineScope()
    val decay = rememberSplineBasedDecay<Float>()

    val safeMin = minZoom.coerceAtLeast(0.1f)
    val safeMax = maxZoom.coerceAtLeast(safeMin + 0.05f)
    val stops = remember(safeMin, safeMax) { buildZoomStops(safeMin, safeMax) }

    val animNorm = remember { Animatable(zoomToNorm(currentZoom, safeMin, safeMax)) }
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)

    var isInteracting by remember { mutableStateOf(false) }
    var animJob by remember { mutableStateOf<Job?>(null) }
    var tapeWidthPx by remember { mutableIntStateOf(1) }

    // Track discrete haptic ticks (42 ticks across full range) so feedback is crisp and non-spammy
    val totalTicks = 42
    var lastHapticTick by remember { mutableIntStateOf((animNorm.value * totalTicks).roundToInt()) }

    fun maybeEmitTickHaptic(normValue: Float) {
        val tick = (normValue.coerceIn(0f, 1f) * totalTicks).roundToInt()
        if (tick != lastHapticTick) {
            lastHapticTick = tick
            performTickHaptic(view)
        }
    }

    // Keep dial in sync with external zoom updates (pinch-to-zoom, lens switches)
    val targetExternalNorm = zoomToNorm(currentZoom, safeMin, safeMax)
    LaunchedEffect(targetExternalNorm, isInteracting) {
        if (!isInteracting && animJob?.isActive != true && abs(animNorm.value - targetExternalNorm) > 0.004f) {
            animNorm.snapTo(targetExternalNorm)
            lastHapticTick = (targetExternalNorm * totalTicks).roundToInt()
        }
    }

    // Keep anim bounds clean when device/lens zoom range changes
    LaunchedEffect(safeMin, safeMax) {
        animNorm.updateBounds(lowerBound = 0f, upperBound = 1f)
    }

    val displayNorm = animNorm.value
    val displayZoom = normToZoom(displayNorm, safeMin, safeMax)
    val tickColorBase = fluent.contentPrimary
    val edgeFadeLeft = remember(fluent.panelBottom) {
        listOf(fluent.panelBottom.copy(alpha = 0.85f), Color.Transparent)
    }
    val edgeFadeRight = remember(fluent.panelBottom) {
        listOf(Color.Transparent, fluent.panelBottom.copy(alpha = 0.85f))
    }

    FluentGlassPanel(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Dynamic tappable zoom stops row + live readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                stops.forEach { stop ->
                    val isSelected = abs(displayZoom - stop.ratio) / stop.ratio.coerceAtLeast(1f) < 0.08f
                    val chipBg by animateColorAsState(
                        targetValue = if (isSelected) accentColor else Color.Transparent,
                        animationSpec = tween(150),
                        label = "stopBg"
                    )
                    val chipText by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else fluent.contentSecondary,
                        animationSpec = tween(150),
                        label = "stopText"
                    )
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(chipBg)
                            .border(
                                width = 0.8.dp,
                                color = if (isSelected) accentColor.copy(alpha = 0.9f) else Color.Transparent,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable(
                                interactionSource = interaction,
                                indication = null
                            ) {
                                animJob?.cancel()
                                performLightHaptic(view)
                                animJob = scope.launch {
                                    animNorm.animateTo(
                                        targetValue = stop.normalized,
                                        animationSpec = spring(
                                            dampingRatio = 0.86f,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    ) {
                                        maybeEmitTickHaptic(value)
                                        latestOnZoomChange(normToZoom(value, safeMin, safeMax))
                                    }
                                    lastHapticTick = (stop.normalized * totalTicks).roundToInt()
                                    latestOnZoomChange(stop.ratio)
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stop.label,
                            color = chipText,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(5.dp))

            // Graduated dial tape (curved drum illusion with inertia drag + center needle)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .onSizeChanged { tapeWidthPx = it.width.coerceAtLeast(1) }
                    .pointerInput(safeMin, safeMax) {
                        val velocityTracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = {
                                animJob?.cancel()
                                isInteracting = true
                                velocityTracker.resetTracking()
                            },
                            onDragEnd = {
                                val velocityPxPerSec = velocityTracker.calculateVelocity().x
                                val pixelsPerFullRange = (tapeWidthPx * 1.45f).coerceAtLeast(180f)
                                val normVelocity = -velocityPxPerSec / pixelsPerFullRange
                                isInteracting = false
                                animJob = scope.launch {
                                    if (abs(normVelocity) > 0.08f) {
                                        animNorm.animateDecay(
                                            initialVelocity = normVelocity,
                                            animationSpec = decay
                                        ) {
                                            maybeEmitTickHaptic(value)
                                            latestOnZoomChange(normToZoom(value, safeMin, safeMax))
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                isInteracting = false
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val pixelsPerFullRange = (tapeWidthPx * 1.45f).coerceAtLeast(180f)
                                val nextNorm = (animNorm.value - dragAmount / pixelsPerFullRange).coerceIn(0f, 1f)
                                scope.launch {
                                    animNorm.snapTo(nextNorm)
                                    maybeEmitTickHaptic(nextNorm)
                                    latestOnZoomChange(normToZoom(nextNorm, safeMin, safeMax))
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    val w = size.width
                    val h = size.height
                    val centerX = w * 0.5f
                    val pixelsPerFullRange = (w * 1.45f).coerceAtLeast(180f)
                    val currentNorm = animNorm.value
                    val bottomY = h - 3.dp.toPx()

                    // Subtle recessed track line
                    drawLine(
                        color = tickColorBase.copy(alpha = 0.14f),
                        start = Offset(0f, bottomY),
                        end = Offset(w, bottomY),
                        strokeWidth = 1.dp.toPx()
                    )

                    // Graduated ticks with gentle drum curvature & edge falloff
                    for (i in 0..totalTicks) {
                        val tickNorm = i.toFloat() / totalTicks
                        val x = centerX + (tickNorm - currentNorm) * pixelsPerFullRange
                        if (x < -8f || x > w + 8f) continue

                        val distFromCenter = (abs(x - centerX) / centerX).coerceIn(0f, 1f)
                        val curveFactor = 1f - (distFromCenter * distFromCenter * 0.55f)
                        val alpha = ((1f - distFromCenter) * 0.85f + 0.10f).coerceIn(0f, 1f)

                        val isMajor = i % 6 == 0
                        val isMedium = i % 3 == 0
                        val baseHeight = when {
                            isMajor -> 17.dp.toPx()
                            isMedium -> 12.dp.toPx()
                            else -> 7.5.dp.toPx()
                        }
                        val tickHeight = baseHeight * curveFactor
                        val strokeW = if (isMajor) 2.dp.toPx() else if (isMedium) 1.4.dp.toPx() else 1.dp.toPx()
                        val color = if (isMajor && distFromCenter < 0.08f) {
                            accentColor
                        } else {
                            tickColorBase.copy(alpha = alpha * (if (isMajor) 0.9f else 0.5f))
                        }

                        drawLine(
                            color = color,
                            start = Offset(x, bottomY - tickHeight),
                            end = Offset(x, bottomY),
                            strokeWidth = strokeW,
                            cap = StrokeCap.Round
                        )
                    }

                    // Highlight tick markers aligned directly with hardware stops
                    for (stop in stops) {
                        val x = centerX + (stop.normalized - currentNorm) * pixelsPerFullRange
                        if (x < -8f || x > w + 8f) continue
                        val distFromCenter = (abs(x - centerX) / centerX).coerceIn(0f, 1f)
                        val alpha = (1f - distFromCenter * 0.8f).coerceIn(0.15f, 1f)
                        drawCircle(
                            color = accentColor.copy(alpha = alpha),
                            radius = 2.2.dp.toPx(),
                            center = Offset(x, 12.dp.toPx())
                        )
                    }

                    // Soft acrylic edge fade
                    val fadeW = w * 0.18f
                    drawRect(
                        brush = Brush.horizontalGradient(edgeFadeLeft, startX = 0f, endX = fadeW),
                        topLeft = Offset.Zero,
                        size = Size(fadeW, h)
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(edgeFadeRight, startX = w - fadeW, endX = w),
                        topLeft = Offset(w - fadeW, 0f),
                        size = Size(fadeW, h)
                    )

                    // Fixed center needle indicator
                    val needleW = 2.6.dp.toPx()
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset(centerX - needleW / 2f, 14.dp.toPx()),
                        size = Size(needleW, h - 16.dp.toPx()),
                        cornerRadius = CornerRadius(needleW / 2f, needleW / 2f)
                    )
                }

                // Floating live zoom badge centered above the needle
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .clip(RoundedCornerShape(8.dp))
                        .background(fluent.panelBottomStrong)
                        .border(0.8.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = formatZoomLabel(displayZoom),
                        color = accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
