package com.mooncamera.app.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs

data class LiveTelemetry(
    val histogram: FloatArray = FloatArray(24),
    val zebraPoints: List<Offset> = emptyList(),
    val peakingPoints: List<Offset> = emptyList()
)

class LiveTelemetryAnalyzer(
    private val computeHistogram: () -> Boolean,
    private val computeZebras: () -> Boolean,
    private val computePeaking: () -> Boolean,
    private val onTelemetry: (LiveTelemetry) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastAnalyzedMs = 0L

    override fun analyze(image: ImageProxy) {
        val now = System.currentTimeMillis()
        val needAny = computeHistogram() || computeZebras() || computePeaking()
        if (!needAny || now - lastAnalyzedMs < 110L) {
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

            val bins = IntArray(24)
            var maxBin = 1
            val zebras = ArrayList<Offset>(256)
            val peaking = ArrayList<Offset>(256)

            val wantHist = computeHistogram()
            val wantZebra = computeZebras()
            val wantPeak = computePeaking()

            var y = step
            while (y < h - step) {
                val rowOff = y * rowStride
                var x = step
                while (x < w - step) {
                    val idx = rowOff + x
                    if (idx < buffer.limit()) {
                        val lum = buffer.get(idx).toInt() and 0xFF
                        if (wantHist) {
                            val b = (lum * 23) / 255
                            val count = ++bins[b]
                            if (count > maxBin) maxBin = count
                        }
                        if (wantZebra && lum >= 242 && zebras.size < 450) {
                            zebras.add(Offset(x.toFloat() / w, y.toFloat() / h))
                        }
                        if (wantPeak && peaking.size < 500) {
                            val rightIdx = idx + 2
                            val downIdx = idx + rowStride * 2
                            if (rightIdx < buffer.limit() && downIdx < buffer.limit()) {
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

            val normHist = FloatArray(24) { i -> bins[i].toFloat() / maxBin }
            onTelemetry(
                LiveTelemetry(
                    histogram = normHist,
                    zebraPoints = zebras,
                    peakingPoints = peaking
                )
            )
        } catch (_: Exception) {
        } finally {
            image.close()
        }
    }
}
