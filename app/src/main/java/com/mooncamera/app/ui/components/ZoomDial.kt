package com.mooncamera.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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

/** Rango (en norma logarítmica) dentro del cual la escala se "imanta" a un stop al arrastrar. */
private const val SNAP_RANGE_NORM = 0.022f

/** Rango de asentamiento tras la inercia: si el dial queda cerca de un stop, aterriza exacto. */
private const val SETTLE_RANGE_NORM = 0.02f

/**
 * Fluent Design rotating zoom dial (semicircular acrylic gauge).
 *
 * - The accent marker (triangle) is FIXED at the top center of the arc: what rotates when the
 *   user drags is the graduated scale (radial ticks + labels), wheel-style.
 * - Ticks and labels share the exact same logarithmic mapping (zoomToNorm → arc angle), and each
 *   stop gets a dedicated long tick drawn with that same formula, so when a stop tick is centered
 *   under the fixed marker the value is exactly that stop (1.0x, 2.0x, 10.0x…).
 * - Tapping a label snaps to it with a spring animation; while dragging, a light magnetic snap
 *   pulls the scale onto nearby stops and inertia settles on the closest one.
 * - The live zoom readout sits above the fixed marker: no needle or line ever covers the labels.
 * - Acrylic dark translucent glass with blur sheen on Android 12+, thin ~16% white border,
 *   crisp haptic ticks and full Night Vision theming (accent comes from MaterialTheme).
 * - Zero heavy allocations during draw/drag (TextMeasurer caches label layouts).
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
    val textMeasurer = rememberTextMeasurer(cacheSize = 20)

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

    val selectedLabelStyle = TextStyle(
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Bold,
        color = accentColor
    )
    val labelStyle = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        color = tickColorBase.copy(alpha = 0.8f)
    )

    fun nearestStopWithin(norm: Float, tolerance: Float): ZoomStop? =
        stops.filter { abs(it.normalized - norm) <= tolerance }.minByOrNull { abs(it.normalized - norm) }

    fun animateToNorm(target: Float, finalValue: Float? = null) {
        animJob?.cancel()
        performLightHaptic(view)
        animJob = scope.launch {
            animNorm.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
            ) {
                maybeEmitTickHaptic(value)
                latestOnZoomChange(normToZoom(value, safeMin, safeMax))
            }
            lastHapticTick = (target * totalTicks).roundToInt()
            latestOnZoomChange(finalValue ?: normToZoom(target, safeMin, safeMax))
        }
    }

    FluentGlassPanel(
        modifier = modifier
            .fillMaxWidth(0.86f)
            .widthIn(max = 340.dp),
        shape = RoundedCornerShape(24.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(136.dp)
                .pointerInput(safeMin, safeMax) {
                    // Tap on the rotating scale: snap to a stop label when close, otherwise jump
                    // to the tapped angle with a spring animation.
                    detectTapGestures { position ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val cx = w / 2f
                        val cy = h - 6.dp.toPx()
                        val r = min(w / 2f - 6.dp.toPx(), h - 44.dp.toPx())
                        if (position.y > cy + 4.dp.toPx()) return@detectTapGestures

                        val dx = position.x - cx
                        val dyUp = cy - position.y
                        val dist = hypot(dx, dyUp)
                        if (dist < r * 0.45f || dist > r + 12.dp.toPx()) return@detectTapGestures

                        var phi = Math.toDegrees(atan2(dyUp, dx).toDouble()).toFloat()
                        if (phi < 0f) phi = if (dx >= 0f) 0f else 180f
                        if (phi > 180f) phi = 180f

                        // Value currently sitting under the tapped angle (scale rotates with the dial)
                        val tappedNorm = (animNorm.value + (90f - phi) / 180f).coerceIn(0f, 1f)
                        val stop = stops
                            .filter { abs(it.normalized - tappedNorm) * 180f <= 7f }
                            .minByOrNull { abs(it.normalized - tappedNorm) }
                        if (stop != null) {
                            animateToNorm(stop.normalized, stop.ratio)
                        } else {
                            animateToNorm(tappedNorm)
                        }
                    }
                }
                .pointerInput(safeMin, safeMax) {
                    // Wheel-style drag: the scale follows the finger 1:1 around the arc center,
                    // with inertia (velocity projected on the arc tangent) and magnetic snapping.
                    val velocityTracker = VelocityTracker()
                    var anchorPhi = Float.NaN
                    var anchorNorm = 0f
                    var lastPointerX = 0f
                    var lastPointerY = 0f
                    var lastDist = 0f

                    fun pointerPhi(x: Float, y: Float): Float? {
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val cx = w / 2f
                        val cy = h - 6.dp.toPx()
                        val r = min(w / 2f - 6.dp.toPx(), h - 44.dp.toPx())
                        val dx = x - cx
                        val dyUp = cy - y
                        val dist = hypot(dx, dyUp)
                        if (dist < r * 0.45f || dist > r + 16.dp.toPx()) return null
                        var phi = Math.toDegrees(atan2(dyUp, dx).toDouble()).toFloat()
                        if (phi < 0f) phi = if (dx >= 0f) 0f else 180f
                        if (phi > 180f) phi = 180f
                        return phi
                    }

                    fun anchorAt(x: Float, y: Float) {
                        val phi = pointerPhi(x, y)
                        if (phi != null) {
                            anchorPhi = phi
                            anchorNorm = animNorm.value
                        }
                    }

                    detectDragGestures(
                        onDragStart = { startPosition ->
                            animJob?.cancel()
                            isInteracting = true
                            velocityTracker.resetTracking()
                            anchorPhi = Float.NaN
                            anchorAt(startPosition.x, startPosition.y)
                        },
                        onDragEnd = {
                            val velocity = velocityTracker.calculateVelocity()
                            isInteracting = false
                            if (lastDist > 1f) {
                                val w = size.width.toFloat()
                                val dx = lastPointerX - w / 2f
                                val dyUp = (size.height - 6.dp.toPx()) - lastPointerY
                                val phiRad = atan2(dyUp, dx)
                                val tangentX = -sin(phiRad)
                                val tangentY = -cos(phiRad)
                                val angularVel = (velocity.x * tangentX + velocity.y * tangentY) / lastDist
                                val normVelocity = angularVel / PI.toFloat()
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
                                    // Settle on the closest stop so values land exact (1.0x, 2.0x…)
                                    if (!isInteracting) {
                                        val settle = nearestStopWithin(animNorm.value, SETTLE_RANGE_NORM)
                                        if (settle != null) {
                                            animNorm.animateTo(
                                                targetValue = settle.normalized,
                                                animationSpec = spring(
                                                    dampingRatio = 0.9f,
                                                    stiffness = Spring.StiffnessMedium
                                                )
                                            ) {
                                                maybeEmitTickHaptic(value)
                                                latestOnZoomChange(normToZoom(value, safeMin, safeMax))
                                            }
                                            lastHapticTick = (settle.normalized * totalTicks).roundToInt()
                                            latestOnZoomChange(settle.ratio)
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

                            if (anchorPhi.isNaN()) anchorAt(change.position.x, change.position.y)
                            val phi = pointerPhi(change.position.x, change.position.y)
                            if (phi != null && !anchorPhi.isNaN()) {
                                val delta = phi - anchorPhi
                                // Skip frames where the pointer crosses the below-horizon seam
                                if (abs(delta) <= 120f) {
                                    var target = (anchorNorm + delta / 180f).coerceIn(0f, 1f)
                                    // Light magnetic snap onto nearby stops while dragging
                                    nearestStopWithin(target, SNAP_RANGE_NORM)?.let { target = it.normalized }
                                    scope.launch {
                                        animNorm.snapTo(target)
                                        maybeEmitTickHaptic(target)
                                        latestOnZoomChange(normToZoom(target, safeMin, safeMax))
                                    }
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
                val r = min(w / 2f - 6.dp.toPx(), h - 44.dp.toPx())
                val currentNorm = animNorm.value
                val radPerDeg = PI.toFloat() / 180f

                // Angle (degrees, math convention y-up) of a scale value under the current rotation.
                // Shared by texture ticks, stop ticks and labels so they stay perfectly aligned.
                // 90° = top center = fixed marker. Min zoom sits left, max zoom right.
                fun scalePhi(norm: Float): Float = 90f + (norm - currentNorm) * 180f
                fun edgeFade(phi: Float): Float = (min(phi, 180f - phi) / 14f).coerceIn(0f, 1f)

                // Track: fine translucent white semicircle
                drawArc(
                    color = tickColorBase.copy(alpha = 0.16f),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
                )

                // Graduated texture ticks (uniform in norm space) rotating with the scale
                for (i in 0..totalTicks) {
                    val tickNorm = i.toFloat() / totalTicks
                    val phi = scalePhi(tickNorm)
                    if (phi < -1f || phi > 181f) continue
                    val fade = edgeFade(phi)
                    val phiRad = phi * radPerDeg
                    val dirX = cos(phiRad)
                    val dirY = -sin(phiRad)

                    val isMajor = i % 6 == 0
                    val isMedium = i % 3 == 0
                    val len = when {
                        isMajor -> 14.dp.toPx()
                        isMedium -> 9.5.dp.toPx()
                        else -> 6.dp.toPx()
                    }
                    val nearCurrent = abs(tickNorm - currentNorm) < 1f / (totalTicks * 2f)
                    val color = if (nearCurrent) {
                        accentColor
                    } else {
                        val baseAlpha = if (isMajor) 0.85f else if (isMedium) 0.55f else 0.35f
                        tickColorBase.copy(alpha = baseAlpha * fade)
                    }
                    drawLine(
                        color = color,
                        start = Offset(cx + dirX * (r - len), cy + dirY * (r - len)),
                        end = Offset(cx + dirX * r, cy + dirY * r),
                        strokeWidth = if (isMajor) 2.dp.toPx() else if (isMedium) 1.4.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Long stop ticks + labels: EXACTLY the same scalePhi formula as the tick grid,
                // so each label is glued to its own long tick and lands exactly on the marker.
                val labelR = r - 25.dp.toPx()
                for (stop in stops) {
                    val phi = scalePhi(stop.normalized)
                    if (phi < 2f || phi > 178f) continue
                    val fade = edgeFade(phi)
                    val phiRad = phi * radPerDeg
                    val dirX = cos(phiRad)
                    val dirY = -sin(phiRad)
                    val isSelected = abs(stop.normalized - currentNorm) < 0.004f

                    drawLine(
                        color = if (isSelected) accentColor else tickColorBase.copy(alpha = 0.92f * fade),
                        start = Offset(cx + dirX * (r - 19.dp.toPx()), cy + dirY * (r - 19.dp.toPx())),
                        end = Offset(cx + dirX * r, cy + dirY * r),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    val layout = textMeasurer.measure(
                        text = stop.label,
                        style = if (isSelected) selectedLabelStyle else labelStyle
                    )
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            cx + dirX * labelR - layout.size.width / 2f,
                            cy + dirY * labelR - layout.size.height / 2f
                        ),
                        alpha = fade
                    )
                }

                // FIXED marker: accent triangle pinned at the top center of the arc
                val apexY = cy - r
                val triHalf = 6.5.dp.toPx()
                val triTop = apexY - 15.dp.toPx()
                val marker = Path().apply {
                    moveTo(cx - triHalf, triTop)
                    lineTo(cx + triHalf, triTop)
                    lineTo(cx, apexY - 2.dp.toPx())
                    close()
                }
                drawPath(marker, accentColor)
                drawLine(
                    color = accentColor,
                    start = Offset(cx, apexY),
                    end = Offset(cx, apexY + 4.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Live zoom readout above the fixed marker — clearly visible, never covered
            Text(
                text = formatZoomLabel(displayZoom),
                color = accentColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 1.dp)
            )
        }
    }
}
