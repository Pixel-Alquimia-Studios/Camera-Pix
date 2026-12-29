package com.mooncamera.app.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs

data class LiveTelemetry(
    val histogram: FloatArray = FloatArray(24),
    val zebraPoints: List<Offset> = emptyList(),
    val peakingPoints: List<Offset> = emptyList(),
    val radarThumbnail: Bitmap? = null
)

/**
 * Snapshot-state holder for the live telemetry. Overlay composables (zebras, histogram, radar)
 * read individual fields, so a telemetry tick only recomposes the affected overlay instead of
 * the whole camera screen.
 */
class LiveTelemetryState {

    var histogram: FloatArray by mutableStateOf(FloatArray(24))
        private set
    var zebraPoints: List<Offset> by mutableStateOf(emptyList())
        private set
    var peakingPoints: List<Offset> by mutableStateOf(emptyList())
        private set
    var radarThumbnail: Bitmap? by mutableStateOf<Bitmap?>(null)
        private set

    // Two-generation recycling: the previous-previous radar frame is guaranteed to be off-screen.
    private var staleRadar: Bitmap? = null

    fun publish(telemetry: LiveTelemetry) {
        histogram = telemetry.histogram
        zebraPoints = telemetry.zebraPoints
        peakingPoints = telemetry.peakingPoints
        publishRadar(telemetry.radarThumbnail)
    }

    private fun publishRadar(new: Bitmap?) {
        staleRadar?.let { if (!it.isRecycled) it.recycle() }
        staleRadar = radarThumbnail?.takeIf { previous -> previous !== new }
        radarThumbnail = new
    }

    fun release() {
        staleRadar?.let { if (!it.isRecycled) it.recycle() }
        staleRadar = null
        radarThumbnail?.let { if (!it.isRecycled) it.recycle() }
        radarThumbnail = null
    }
}

class LiveTelemetryAnalyzer(
    private val computeHistogram: () -> Boolean,
    private val computeZebras: () -> Boolean,
    private val computePeaking: () -> Boolean,
    private val computeRadar: () -> Boolean,
    private val onTelemetry: (LiveTelemetry) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastAnalyzedMs = 0L
    private var lastRadarMs = 0L

    override fun analyze(image: ImageProxy) {
        val now = System.currentTimeMillis()
        val wantHist = computeHistogram()
        val wantZebra = computeZebras()
        val wantPeak = computePeaking()
        val wantRadar = computeRadar()

        if ((!wantHist && !wantZebra && !wantPeak && !wantRadar) || now - lastAnalyzedMs < 110L) {
            image.close()
            return
        }
        lastAnalyzedMs = now

        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val w = image.width
            val h = image.height
            val step = 12
            val limit = buffer.limit()

            val bins = IntArray(24)
            var maxBin = 1
            // Solo se asignan las listas que realmente se van a llenar (cero basura por tick)
            val zebras = if (wantZebra) ArrayList<Offset>(256) else null
            val peaking = if (wantPeak) ArrayList<Offset>(256) else null

            if (wantHist || wantZebra || wantPeak) {
                var y = step
                while (y < h - step) {
                    val rowOff = y * rowStride
                    var x = step
                    while (x < w - step) {
                        val idx = rowOff + x
                        if (idx < limit) {
                            val lum = buffer.get(idx).toInt() and 0xFF
                            if (wantHist) {
                                val b = (lum * 23) / 255
                                val count = ++bins[b]
                                if (count > maxBin) maxBin = count
                            }
                            if (zebras != null && lum >= 242 && zebras.size < 450) {
                                zebras.add(Offset(x.toFloat() / w, y.toFloat() / h))
                            }
                            if (peaking != null && peaking.size < 500) {
                                val rightIdx = idx + 2
                                val downIdx = idx + rowStride * 2
                                if (rightIdx < limit && downIdx < limit) {
                                    val rx = buffer.get(rightIdx).toInt() and 0xFF
                                    val dy = buffer.get(downIdx).toInt() and 0xFF
                                    val grad = abs(lum - rx) + abs(lum - dy)
                                    if (grad > 38) {
                                        peaking.add(Offset(x.toFloat() / w, y.toFloat() / h))
                                    }
                                }
                            }
                        }
                        x += step
                    }
                    y += step
                }
            }

            // Radar throttled a ~3 fps: evita decodificar YUV->Bitmap y rotar en cada tick
            val radarBmp = if (wantRadar && now - lastRadarMs >= 300L) {
                lastRadarMs = now
                val raw = image.toBitmap()
                val scaled = Bitmap.createScaledBitmap(raw, 128, 96, false)
                if (scaled !== raw) raw.recycle()
                val rot = image.imageInfo.rotationDegrees.toFloat()
                if (rot != 0f) {
                    val m = Matrix().apply { postRotate(rot) }
                    Bitmap.createBitmap(scaled, 0, 0, scaled.width, scaled.height, m, false).also {
                        if (it !== scaled) scaled.recycle()
                    }
                } else {
                    scaled
                }
            } else {
                null
            }

            val normHist = FloatArray(24) { i -> bins[i].toFloat() / maxBin }
            onTelemetry(
                LiveTelemetry(
                    histogram = normHist,
                    zebraPoints = zebras ?: emptyList(),
                    peakingPoints = peaking ?: emptyList(),
                    radarThumbnail = radarBmp
                )
            )
        } catch (_: Exception) {
        } finally {
            image.close()
        }
    }
}
