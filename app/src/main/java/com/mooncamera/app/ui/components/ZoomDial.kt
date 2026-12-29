package com.mooncamera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mooncamera.app.ui.theme.LocalFluentColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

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
 * Automatically adds 0.6x when ultra-wide is supported (minZoom <= 0.6f) and always includes
 * the real maximum of the device as the last stop.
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

    val standardStops = listOf(2f, 3f, 4f, 5f, 7f, 10f, 15f, 20f, 30f, 50f, 60f, 80f, 100f, 120f, 150f, 200f)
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
 * Fluent Design semicircular zoom gauge (arc dial) that replaces the flat ruler.
 * - Acrylic dark translucent glass with blur sheen on Android 12+, subtle ~16% white border.
 * - Radial tick marks along the arc, rotating needle indicator and tappable stop labels
 *   generated dynamically from the real device range (0.6x, 1x, ... realMax).
 * - Direct angular dragging with spline-decay inertia and crisp haptic ticks.
 * - Scales logarithmically so ultra-wide, 1x, telephoto and max digital zoom all feel balanced.
 * - Zero heavy allocations during draw/drag for smooth 120fps on devices like Xiaomi 15T.
 * - Fully theme-aware: accent comes from MaterialTheme (astro red in Night Vision mode).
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
    val textMeasurer = rememberTextMeasurer(cacheSize = 24)

    val safeMin = minZoom.coerceAtLeast(0.1f)
    val safeMax = maxZoom.coerceAtLeast(safeMin + 0.05f)
    val stops = remember(safeMin, safeMax) { buildZoomStops(safeMin, safeMax) }

    val animNorm = remember { Animatable(zoomToNorm(currentZoom, safeMin, safeMax)) }
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)

    var isInteracting by remember { mutableStateOf(false) }
    var animJob by remember { mutableStateOf<Job?>(null) }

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

    FluentGlassPanel(
        modifier = modifier
            .fillMaxWidth(0.86f)
            .widthIn(max = 340.dp),
        shape = RoundedCornerShape(24.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(116.dp)
                .pointerInput(safeMin, safeMax) {
                    // Tap: snap to the nearest labeled stop when close, otherwise jump to angle.
                    detectTapGestures { position ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val cx = w / 2f
                        val cy = h - 6.dp.toPx()
                        val r = min(w / 2f - 6.dp.toPx(), h - 20.dp.toPx())

                        val dx = position.x - cx
                        val dyUp = cy - position.y
                        val dist = hypot(dx, dyUp)
                        if (dist < r * 0.45f || dist > r + 14.dp.toPx()) return@detectTapGestures

                        var deg = Math.toDegrees(atan2(dyUp, dx).toDouble()).toFloat()
                        if (deg < 0f) deg = if (dx >= 0f) 0f else 180f
                        if (deg > 180f) deg = 180f
                        val tapNorm = ((180f - deg) / 180f).coerceIn(0f, 1f)

                        val nearest = stops.minByOrNull { abs(it.normalized - tapNorm) }
                        if (nearest != null && abs(nearest.normalized - tapNorm) * 180f <= 9f) {
                            animJob?.cancel()
                            performLightHaptic(view)
                            val target = nearest
                            animJob = scope.launch {
                                animNorm.animateTo(
                                    targetValue = target.normalized,
                                    animationSpec = spring(
                                        dampingRatio = 0.86f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ) {
                                    maybeEmitTickHaptic(value)
                                    latestOnZoomChange(normToZoom(value, safeMin, safeMax))
                                }
                                lastHapticTick = (target.normalized * totalTicks).roundToInt()
                                latestOnZoomChange(target.ratio)
                            }
                        } else {
                            animJob?.cancel()
                            animJob = scope.launch {
                                animNorm.snapTo(tapNorm)
                                maybeEmitTickHaptic(tapNorm)
                                latestOnZoomChange(normToZoom(tapNorm, safeMin, safeMax))
                            }
                        }
                    }
                }
                .pointerInput(safeMin, safeMax) {
                    // Direct angular drag with inertia (velocity projected on the arc tangent).
                    val velocityTracker = VelocityTracker()
                    var lastPointerX = 0f
                    var lastPointerY = 0f
                    var lastDist = 0f

                    fun pointerToNorm(x: Float, y: Float): Float? {
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val cx = w / 2f
                        val cy = h - 6.dp.toPx()
                        val r = min(w / 2f - 6.dp.toPx(), h - 20.dp.toPx())
                        val dx = x - cx
                        val dyUp = cy - y
                        val dist = hypot(dx, dyUp)
                        if (dist < r * 0.45f || dist > r + 14.dp.toPx()) return null
                        var deg = Math.toDegrees(atan2(dyUp, dx).toDouble()).toFloat()
                        if (deg < 0f) deg = if (dx >= 0f) 0f else 180f
                        if (deg > 180f) deg = 180f
                        return ((180f - deg) / 180f).coerceIn(0f, 1f)
                    }

                    detectDragGestures(
                        onDragStart = { startPosition ->
                            animJob?.cancel()
                            isInteracting = true
                            velocityTracker.resetTracking()
                            val norm = pointerToNorm(startPosition.x, startPosition.y)
                            if (norm != null) {
                                scope.launch {
                                    animNorm.snapTo(norm)
                                    maybeEmitTickHaptic(norm)
                                    latestOnZoomChange(normToZoom(norm, safeMin, safeMax))
                                }
                            }
                        },
                        onDragEnd = {
                            val velocity = velocityTracker.calculateVelocity()
                            isInteracting = false
                            if (lastDist > 1f) {
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val dx = lastPointerX - w / 2f
                                val dyUp = (h - 6.dp.toPx()) - lastPointerY
                                val phi = atan2(dyUp, dx)
                                val tangentX = -sin(phi)
                                val tangentY = -cos(phi)
                                val angularVel = (velocity.x * tangentX + velocity.y * tangentY) / lastDist
                                val normVelocity = -angularVel / PI.toFloat()
                                animJob = scope.launch {
                                    if (abs(normVelocity) > 0.15f) {
                                        animNorm.animateDecay(
                                            initialVelocity = normVelocity,
                                            animationSpec = decay
                                        ) {
                                            maybeEmitTickHaptic(value)
                                            latestOnZoomChange(normToZoom(value, safeMin, safeMax))
                                        }
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            isInteracting = false
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            lastPointerX = change.position.x
                            lastPointerY = change.position.y
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            lastDist = hypot(lastPointerX - w / 2f, (h - 6.dp.toPx()) - lastPointerY)
                            val norm = pointerToNorm(change.position.x, change.position.y)
                            if (norm != null) {
                                scope.launch {
                                    animNorm.snapTo(norm)
                                    maybeEmitTickHaptic(norm)
                                    latestOnZoomChange(normToZoom(norm, safeMin, safeMax))
                                }
                            }
                        }
                    )
                },
            contentAlignment = Alignment.TopCenter
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h - 6.dp.toPx()
                val r = min(w / 2f - 6.dp.toPx(), h - 20.dp.toPx())
                val currentNorm = animNorm.value

                // Outer track: fine translucent arc (dome)
                drawArc(
                    color = tickColorBase.copy(alpha = 0.18f),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
                )

                // Radial graduated ticks from left (min) to right (max)
                for (i in 0..totalTicks) {
                    val tickNorm = i.toFloat() / totalTicks
                    val phiRad = PI.toFloat() * (1f - tickNorm)
                    val dirX = cos(phiRad)
                    val dirY = -sin(phiRad)

                    val isMajor = i % 6 == 0
                    val isMedium = i % 3 == 0
                    val len = when {
                        isMajor -> 15.dp.toPx()
                        isMedium -> 10.dp.toPx()
                        else -> 6.dp.toPx()
                    }
                    val outer = Offset(cx + dirX * r, cy + dirY * r)
                    val inner = Offset(cx + dirX * (r - len), cy + dirY * (r - len))

                    val nearCurrent = abs(tickNorm - currentNorm) < 1f / (totalTicks * 2f)
                    val color = if (nearCurrent) {
                        accentColor
                    } else {
                        tickColorBase.copy(alpha = if (isMajor) 0.85f else if (isMedium) 0.55f else 0.35f)
                    }

                    drawLine(
                        color = color,
                        start = inner,
                        end = outer,
                        strokeWidth = if (isMajor) 2.dp.toPx() else if (isMedium) 1.4.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Needle indicator rotating from the arc center
                val needlePhi = PI.toFloat() * (1f - currentNorm)
                val nDirX = cos(needlePhi)
                val nDirY = -sin(needlePhi)
                drawLine(
                    color = accentColor,
                    start = Offset(cx + nDirX * (r * 0.5f), cy + nDirY * (r * 0.5f)),
                    end = Offset(cx + nDirX * (r - 1.dp.toPx()), cy + nDirY * (r - 1.dp.toPx())),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Stop labels rendered along the arc (selected stop highlighted in accent)
                val labelR = r - 26.dp.toPx()
                for (stop in stops) {
                    val phiRad = PI.toFloat() * (1f - stop.normalized)
                    val dirX = cos(phiRad)
                    val dirY = -sin(phiRad)
                    val pos = Offset(cx + dirX * labelR, cy + dirY * labelR)
                    val isSelected = abs(displayZoom - stop.ratio) / stop.ratio.coerceAtLeast(1f) < 0.08f
                    val layout = textMeasurer.measure(
                        text = stop.label,
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) accentColor else tickColorBase.copy(alpha = 0.72f)
                        )
                    )
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            pos.x - layout.size.width / 2f,
                            pos.y - layout.size.height / 2f
                        )
                    )
                }
            }

            // Floating live zoom badge centered under the arc apex (needle-free zone)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(fluent.panelBottomStrong)
                    .border(0.8.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(9.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            ) {
                Text(
                    text = formatZoomLabel(displayZoom),
                    color = accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
