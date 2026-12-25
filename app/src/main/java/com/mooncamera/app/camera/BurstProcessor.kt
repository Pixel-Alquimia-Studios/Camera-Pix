package com.mooncamera.app.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import com.mooncamera.app.model.BokehStyle
import com.mooncamera.app.model.LongExpStyle
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object BurstProcessor {

    fun decodeOrientedAndCropped(file: File, digitalScale: Float): Bitmap {
        val exif = ExifInterface(file.absolutePath)
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val rotationDegrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }

        val rawBitmap = BitmapFactory.decodeFile(file.absolutePath)
            ?: throw IllegalStateException("No se pudo decodificar la captura")

        val oriented = if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true).also {
                if (it != rawBitmap) rawBitmap.recycle()
            }
        } else {
            rawBitmap
        }

        return if (digitalScale > 1.01f) {
            val cropW = (oriented.width / digitalScale).roundToInt().coerceAtLeast(1)
            val cropH = (oriented.height / digitalScale).roundToInt().coerceAtLeast(1)
            val left = ((oriented.width - cropW) / 2).coerceAtLeast(0)
            val top = ((oriented.height - cropH) / 2).coerceAtLeast(0)
            Bitmap.createBitmap(oriented, left, top, cropW, cropH).also {
                if (it != oriented) oriented.recycle()
            }
        } else {
            oriented
        }
    }

    /**
     * Improved centroid-aligned burst stacking:
     * Uses adaptive threshold + rejects frames where centroid wasn't reliably found
     * to prevent double/ghost moons.
     */
    fun stackFrames(frames: List<Bitmap>): Bitmap {
        if (frames.isEmpty()) throw IllegalArgumentException("No frames to stack")
        if (frames.size == 1) return frames.first()

        val ref = frames.first()
        val w = ref.width
        val h = ref.height

        val refCentroid = findBrightCentroid(ref)
        if (refCentroid == null) {
            for (i in 1 until frames.size) {
                if (!frames[i].isRecycled) frames[i].recycle()
            }
            return ref
        }

        // Precompute valid frame alignments once
        val alignedFrames = ArrayList<Triple<Bitmap, Int, Int>>(frames.size)
        frames.forEachIndexed { idx, bmp ->
            val centroid = if (idx == 0) refCentroid else findBrightCentroid(bmp)
            if (centroid != null) {
                val dx = (refCentroid.first - centroid.first).roundToInt()
                val dy = (refCentroid.second - centroid.second).roundToInt()
                // Reject extreme shifts (>40% of frame) to avoid misaligned ghosting
                if (abs(dx) <= w * 0.4f && abs(dy) <= h * 0.4f) {
                    alignedFrames.add(Triple(bmp, dx, dy))
                }
            }
        }

        val stripRows = 64
        val stripCap = w * stripRows
        val sumR = IntArray(stripCap)
        val sumG = IntArray(stripCap)
        val sumB = IntArray(stripCap)
        val hitCount = IntArray(stripCap)
        val rowPixels = IntArray(w)
        val outStrip = IntArray(stripCap)

        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        var y0 = 0
        while (y0 < h) {
            val stripH = min(stripRows, h - y0)
            val stripSize = stripH * w
            java.util.Arrays.fill(sumR, 0, stripSize, 0)
            java.util.Arrays.fill(sumG, 0, stripSize, 0)
            java.util.Arrays.fill(sumB, 0, stripSize, 0)
            java.util.Arrays.fill(hitCount, 0, stripSize, 0)

            for ((bmp, dx, dy) in alignedFrames) {
                val bw = min(w, bmp.width)
                val bh = min(h, bmp.height)
                for (localY in 0 until stripH) {
                    val ty = y0 + localY
                    val sy = ty - dy
                    if (sy !in 0 until bh) continue
                    bmp.getPixels(rowPixels, 0, bw, 0, sy, bw, 1)
                    val dstOffset = localY * w
                    for (sx in 0 until bw) {
                        val tx = sx + dx
                        if (tx !in 0 until w) continue
                        val p = rowPixels[sx]
                        val dstIdx = dstOffset + tx
                        sumR[dstIdx] += (p ushr 16) and 0xFF
                        sumG[dstIdx] += (p ushr 8) and 0xFF
                        sumB[dstIdx] += p and 0xFF
                        hitCount[dstIdx]++
                    }
                }
            }

            for (i in 0 until stripSize) {
                val hits = hitCount[i].coerceAtLeast(1)
                val r = (sumR[i] / hits).coerceIn(0, 255)
                val g = (sumG[i] / hits).coerceIn(0, 255)
                val b = (sumB[i] / hits).coerceIn(0, 255)
                outStrip[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            result.setPixels(outStrip, 0, w, 0, y0, w, stripH)
            y0 += stripH
        }

        frames.forEach { if (!it.isRecycled) it.recycle() }
        return result
    }

    private fun findBrightCentroid(bmp: Bitmap): Pair<Float, Float>? {
        val w = bmp.width
        val h = bmp.height
        val step = max(1, min(w, h) / 140)

        var maxLum = 0
        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                val p = bmp.getPixel(x, y)
                val lum = (((p ushr 16) and 0xFF) + ((p ushr 8) and 0xFF) + (p and 0xFF)) / 3
                if (lum > maxLum) maxLum = lum
            }
        }
        if (maxLum < 35) return null
        val threshold = max(25, (maxLum * 0.45f).roundToInt())

        var sumX = 0.0
        var sumY = 0.0
        var totalWeight = 0.0

        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                val p = bmp.getPixel(x, y)
                val lum = (((p ushr 16) and 0xFF) + ((p ushr 8) and 0xFF) + (p and 0xFF)) / 3
                if (lum > threshold) {
                    val weight = (lum - threshold).toDouble()
                    sumX += x * weight
                    sumY += y * weight
                    totalWeight += weight
                }
            }
        }

        return if (totalWeight > 0.0) {
            (sumX / totalWeight).toFloat() to (sumY / totalWeight).toFloat()
        } else null
    }

    /**
     * Computational Long Exposure:
     * - SILKY_WATER: smooth mean average
     * - LIGHT_TRAILS: max-luminance lighten blend
     * - ERASE_CROWD: trimmed mean (drops min & max outliers) to vanish moving subjects
     */
    fun accumulateLongExposure(frames: List<Bitmap>, style: LongExpStyle): Bitmap {
        if (frames.isEmpty()) throw IllegalArgumentException("No frames")
        if (frames.size == 1) return frames.first()

        val w = frames.first().width
        val h = frames.first().height
        val effectiveStyle = if (style == LongExpStyle.ERASE_CROWD && frames.size < 3) {
            // Trimmed mean requires at least 3 frames; with 2 frames fall back to mean average
            LongExpStyle.SILKY_WATER
        } else {
            style
        }

        val stripRows = 64
        val stripCap = w * stripRows
        val buf = IntArray(stripCap)
        val outStrip = IntArray(stripCap)
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        when (effectiveStyle) {
            LongExpStyle.SILKY_WATER -> {
                val sumR = IntArray(stripCap)
                val sumG = IntArray(stripCap)
                val sumB = IntArray(stripCap)
                val hitCount = IntArray(stripCap)
                var y0 = 0
                while (y0 < h) {
                    val stripH = min(stripRows, h - y0)
                    val stripSize = stripH * w
                    java.util.Arrays.fill(sumR, 0, stripSize, 0)
                    java.util.Arrays.fill(sumG, 0, stripSize, 0)
                    java.util.Arrays.fill(sumB, 0, stripSize, 0)
                    java.util.Arrays.fill(hitCount, 0, stripSize, 0)
                    frames.forEach { bmp ->
                        val bh = min(stripH, (bmp.height - y0).coerceAtLeast(0))
                        val bw = min(w, bmp.width)
                        if (bh > 0 && bw > 0) {
                            bmp.getPixels(buf, 0, bw, 0, y0, bw, bh)
                            for (ry in 0 until bh) {
                                val srcOff = ry * bw
                                val dstOff = ry * w
                                for (rx in 0 until bw) {
                                    val p = buf[srcOff + rx]
                                    val d = dstOff + rx
                                    sumR[d] += (p ushr 16) and 0xFF
                                    sumG[d] += (p ushr 8) and 0xFF
                                    sumB[d] += p and 0xFF
                                    hitCount[d]++
                                }
                            }
                        }
                    }
                    for (i in 0 until stripSize) {
                        val n = hitCount[i].coerceAtLeast(1)
                        outStrip[i] = (0xFF shl 24) or ((sumR[i] / n) shl 16) or ((sumG[i] / n) shl 8) or (sumB[i] / n)
                    }
                    result.setPixels(outStrip, 0, w, 0, y0, w, stripH)
                    y0 += stripH
                }
            }

            LongExpStyle.LIGHT_TRAILS -> {
                var y0 = 0
                while (y0 < h) {
                    val stripH = min(stripRows, h - y0)
                    val stripSize = stripH * w
                    frames.first().getPixels(outStrip, 0, w, 0, y0, w, stripH)
                    for (f in 1 until frames.size) {
                        val bmp = frames[f]
                        val bh = min(stripH, (bmp.height - y0).coerceAtLeast(0))
                        val bw = min(w, bmp.width)
                        if (bh > 0 && bw > 0) {
                            bmp.getPixels(buf, 0, bw, 0, y0, bw, bh)
                            for (ry in 0 until bh) {
                                val srcOff = ry * bw
                                val dstOff = ry * w
                                for (rx in 0 until bw) {
                                    val d = dstOff + rx
                                    val a = outStrip[d]
                                    val b = buf[srcOff + rx]
                                    val r = max((a ushr 16) and 0xFF, (b ushr 16) and 0xFF)
                                    val g = max((a ushr 8) and 0xFF, (b ushr 8) and 0xFF)
                                    val bl = max(a and 0xFF, b and 0xFF)
                                    outStrip[d] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
                                }
                            }
                        }
                    }
                    result.setPixels(outStrip, 0, w, 0, y0, w, stripH)
                    y0 += stripH
                }
            }

            LongExpStyle.ERASE_CROWD -> {
                val sumR = IntArray(stripCap)
                val sumG = IntArray(stripCap)
                val sumB = IntArray(stripCap)
                val minR = IntArray(stripCap)
                val maxR = IntArray(stripCap)
                val minG = IntArray(stripCap)
                val maxG = IntArray(stripCap)
                val minB = IntArray(stripCap)
                val maxB = IntArray(stripCap)
                val hitCount = IntArray(stripCap)
                var y0 = 0
                while (y0 < h) {
                    val stripH = min(stripRows, h - y0)
                    val stripSize = stripH * w
                    java.util.Arrays.fill(sumR, 0, stripSize, 0)
                    java.util.Arrays.fill(sumG, 0, stripSize, 0)
                    java.util.Arrays.fill(sumB, 0, stripSize, 0)
                    java.util.Arrays.fill(minR, 0, stripSize, 255)
                    java.util.Arrays.fill(maxR, 0, stripSize, 0)
                    java.util.Arrays.fill(minG, 0, stripSize, 255)
                    java.util.Arrays.fill(maxG, 0, stripSize, 0)
                    java.util.Arrays.fill(minB, 0, stripSize, 255)
                    java.util.Arrays.fill(maxB, 0, stripSize, 0)
                    java.util.Arrays.fill(hitCount, 0, stripSize, 0)

                    frames.forEach { bmp ->
                        val bh = min(stripH, (bmp.height - y0).coerceAtLeast(0))
                        val bw = min(w, bmp.width)
                        if (bh > 0 && bw > 0) {
                            bmp.getPixels(buf, 0, bw, 0, y0, bw, bh)
                            for (ry in 0 until bh) {
                                val srcOff = ry * bw
                                val dstOff = ry * w
                                for (rx in 0 until bw) {
                                    val p = buf[srcOff + rx]
                                    val r = (p ushr 16) and 0xFF
                                    val g = (p ushr 8) and 0xFF
                                    val b = p and 0xFF
                                    val d = dstOff + rx
                                    sumR[d] += r; sumG[d] += g; sumB[d] += b
                                    if (r < minR[d]) minR[d] = r; if (r > maxR[d]) maxR[d] = r
                                    if (g < minG[d]) minG[d] = g; if (g > maxG[d]) maxG[d] = g
                                    if (b < minB[d]) minB[d] = b; if (b > maxB[d]) maxB[d] = b
                                    hitCount[d]++
                                }
                            }
                        }
                    }

                    for (i in 0 until stripSize) {
                        val count = hitCount[i]
                        if (count >= 3) {
                            val div = count - 2
                            val r = ((sumR[i] - minR[i] - maxR[i]) / div).coerceIn(0, 255)
                            val g = ((sumG[i] - minG[i] - maxG[i]) / div).coerceIn(0, 255)
                            val b = ((sumB[i] - minB[i] - maxB[i]) / div).coerceIn(0, 255)
                            outStrip[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        } else {
                            val div = count.coerceAtLeast(1)
                            val r = (sumR[i] / div).coerceIn(0, 255)
                            val g = (sumG[i] / div).coerceIn(0, 255)
                            val b = (sumB[i] / div).coerceIn(0, 255)
                            outStrip[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        }
                    }
                    result.setPixels(outStrip, 0, w, 0, y0, w, stripH)
                    y0 += stripH
                }
            }
        }

        frames.forEach { if (!it.isRecycled) it.recycle() }
        return result
    }

    /**
     * Portrait Bokeh: fast downsampled blur blended with an elliptical focus zone.
     */
    fun applyPortraitBokeh(src: Bitmap, strength: Float, style: BokehStyle): Bitmap {
        val w = src.width
        val h = src.height
        val scaleFactor = (0.12f / strength.coerceIn(0.2f, 1.0f)).coerceIn(0.06f, 0.25f)
        val sw = (w * scaleFactor).roundToInt().coerceAtLeast(8)
        val sh = (h * scaleFactor).roundToInt().coerceAtLeast(8)
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val blurred = Bitmap.createScaledBitmap(small, w, h, true)
        small.recycle()

        val srcPx = IntArray(w * h)
        val blurPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)
        blurred.getPixels(blurPx, 0, w, 0, 0, w, h)
        blurred.recycle()

        val cx = w * 0.5f
        val cy = h * 0.45f
        val rx = w * (if (style == BokehStyle.ANAMORPHIC) 0.24f else 0.30f)
        val ry = h * 0.34f

        for (y in 0 until h) {
            val dy = (y - cy) / ry
            val row = y * w
            for (x in 0 until w) {
                val dx = (x - cx) / rx
                val dist = sqrt(dx * dx + dy * dy)
                val t = ((dist - 0.72f) / 0.55f).coerceIn(0f, 1f) * strength
                if (t > 0.02f) {
                    val idx = row + x
                    val s = srcPx[idx]
                    val b = blurPx[idx]
                    val r = (((s ushr 16 and 0xFF) * (1f - t)) + ((b ushr 16 and 0xFF) * t)).roundToInt().coerceIn(0, 255)
                    val g = (((s ushr 8 and 0xFF) * (1f - t)) + ((b ushr 8 and 0xFF) * t)).roundToInt().coerceIn(0, 255)
                    val bl = (((s and 0xFF) * (1f - t)) + ((b and 0xFF) * t)).roundToInt().coerceIn(0, 255)
                    srcPx[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
                }
            }
        }
        return Bitmap.createBitmap(srcPx, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Document / Whiteboard scanner enhancement: boosts contrast & normalizes paper background.
     */
    fun enhanceDocument(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            // S-curve contrast for crisp ink on clean paper
            val boosted = ((lum - 0.45f) * 2.1f + 0.55f).coerceIn(0f, 1f)
            val nr = ((r / 255f) * 0.35f + boosted * 0.65f).coerceIn(0f, 1f) * 255f
            val ng = ((g / 255f) * 0.35f + boosted * 0.65f).coerceIn(0f, 1f) * 255f
            val nb = ((b / 255f) * 0.35f + boosted * 0.65f).coerceIn(0f, 1f) * 255f
            pixels[i] = (0xFF shl 24) or (nr.roundToInt() shl 16) or (ng.roundToInt() shl 8) or nb.roundToInt()
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Stitches sequential panorama frames with feathered overlap.
     */
    fun stitchPanorama(frames: List<Bitmap>, horizontal: Boolean): Bitmap {
        if (frames.isEmpty()) throw IllegalArgumentException("No frames")
        if (frames.size == 1) return frames.first()

        val first = frames.first()
        val fw = first.width
        val fh = first.height
        val overlap = if (horizontal) (fw * 0.22f).roundToInt() else (fh * 0.22f).roundToInt()

        val totalW = if (horizontal) fw + (frames.size - 1) * (fw - overlap) else fw
        val totalH = if (horizontal) fh else fh + (frames.size - 1) * (fh - overlap)

        val result = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        frames.forEachIndexed { idx, bmp ->
            val x = if (horizontal) idx * (fw - overlap).toFloat() else 0f
            val y = if (horizontal) 0f else idx * (fh - overlap).toFloat()
            paint.alpha = if (idx == 0) 255 else 235
            canvas.drawBitmap(bmp, x, y, paint)
            bmp.recycle()
        }
        return result
    }

    fun removeChromaticHalo(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = c ushr 24 and 0xFF
            val r = c ushr 16 and 0xFF
            val g = c ushr 8 and 0xFF
            val b = c and 0xFF

            val purpleExcess = min(r, b) - g
            val blueExcess = b - max(r, g)

            if (purpleExcess > 18 || blueExcess > 24) {
                val lum = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
                val blend = 0.85f
                val nr = (r + (lum - r) * blend).roundToInt().coerceIn(0, 255)
                val ng = (g + (lum - g) * blend).roundToInt().coerceIn(0, 255)
                val nb = (b + (lum - b) * blend).roundToInt().coerceIn(0, 255)
                pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    fun enhanceMoonDetail(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w < 3 || h < 3) return src

        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val sharpenAmount = 0.65f
        val contrast = 1.14f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val c = pixels[idx]
                val a = c ushr 24 and 0xFF
                var r = (c ushr 16 and 0xFF).toFloat()
                var g = (c ushr 8 and 0xFF).toFloat()
                var b = (c and 0xFF).toFloat()

                if (x in 1 until (w - 1) && y in 1 until (h - 1)) {
                    val top = pixels[(y - 1) * w + x]
                    val bot = pixels[(y + 1) * w + x]
                    val lft = pixels[y * w + (x - 1)]
                    val rgt = pixels[y * w + (x + 1)]

                    val avgR = ((top ushr 16 and 0xFF) + (bot ushr 16 and 0xFF) + (lft ushr 16 and 0xFF) + (rgt ushr 16 and 0xFF)) * 0.25f
                    val avgG = ((top ushr 8 and 0xFF) + (bot ushr 8 and 0xFF) + (lft ushr 8 and 0xFF) + (rgt ushr 8 and 0xFF)) * 0.25f
                    val avgB = ((top and 0xFF) + (bot and 0xFF) + (lft and 0xFF) + (rgt and 0xFF)) * 0.25f

                    r += (r - avgR) * sharpenAmount
                    g += (g - avgG) * sharpenAmount
                    b += (b - avgB) * sharpenAmount
                }

                r = (((r / 255f) - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f) * 255f
                g = (((g / 255f) - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f) * 255f
                b = (((b / 255f) - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f) * 255f

                val ri = r.roundToInt().coerceIn(0, 255)
                val gi = g.roundToInt().coerceIn(0, 255)
                val bi = b.roundToInt().coerceIn(0, 255)
                out[idx] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }
}
