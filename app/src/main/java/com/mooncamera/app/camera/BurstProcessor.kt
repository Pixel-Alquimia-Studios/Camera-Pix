package com.mooncamera.app.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object BurstProcessor {

    /**
     * Decodes a JPEG file, applies EXIF rotation, and crops to the digital zoom region.
     */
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
     * Aligns multiple burst frames by bright-object centroid (Moon) and averages them
     * to reduce sensor noise without inventing synthetic textures.
     */
    fun stackFrames(frames: List<Bitmap>): Bitmap {
        if (frames.isEmpty()) throw IllegalArgumentException("No frames to stack")
        if (frames.size == 1) return frames.first()

        val ref = frames.first()
        val w = ref.width
        val h = ref.height
        val count = frames.size

        val refCentroid = findBrightCentroid(ref)
        val sumR = IntArray(w * h)
        val sumG = IntArray(w * h)
        val sumB = IntArray(w * h)
        val hitCount = IntArray(w * h)
        val rowPixels = IntArray(w)

        frames.forEachIndexed { idx, bmp ->
            val centroid = if (idx == 0) refCentroid else findBrightCentroid(bmp)
            val dx = (refCentroid.first - centroid.first).roundToInt().coerceIn(-w / 4, w / 4)
            val dy = (refCentroid.second - centroid.second).roundToInt().coerceIn(-h / 4, h / 4)

            val bw = min(w, bmp.width)
            val bh = min(h, bmp.height)
            for (y in 0 until bh) {
                val ty = y + dy
                if (ty !in 0 until h) continue
                bmp.getPixels(rowPixels, 0, bw, 0, y, bw, 1)
                val dstOffset = ty * w
                for (x in 0 until bw) {
                    val tx = x + dx
                    if (tx !in 0 until w) continue
                    val p = rowPixels[x]
                    val dstIdx = dstOffset + tx
                    sumR[dstIdx] += (p ushr 16) and 0xFF
                    sumG[dstIdx] += (p ushr 8) and 0xFF
                    sumB[dstIdx] += p and 0xFF
                    hitCount[dstIdx]++
                }
            }
        }

        val outPixels = IntArray(w * h)
        for (i in outPixels.indices) {
            val hits = hitCount[i].coerceAtLeast(1)
            val r = (sumR[i] / hits).coerceIn(0, 255)
            val g = (sumG[i] / hits).coerceIn(0, 255)
            val b = (sumB[i] / hits).coerceIn(0, 255)
            outPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        // Recycle input frames after stacking
        frames.forEach { if (!it.isRecycled) it.recycle() }
        return Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun findBrightCentroid(bmp: Bitmap): Pair<Float, Float> {
        val w = bmp.width
        val h = bmp.height
        val step = max(1, min(w, h) / 160)
        var sumX = 0.0
        var sumY = 0.0
        var totalWeight = 0.0

        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                val p = bmp.getPixel(x, y)
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                val lum = (r + g + b) / 3
                if (lum > 75) {
                    val weight = (lum - 75).toDouble()
                    sumX += x * weight
                    sumY += y * weight
                    totalWeight += weight
                }
            }
        }

        return if (totalWeight > 0.0) {
            (sumX / totalWeight).toFloat() to (sumY / totalWeight).toFloat()
        } else {
            (w / 2f) to (h / 2f)
        }
    }

    /**
     * Desaturates purple/blue chromatic aberration fringes around high-contrast edges (Anti-Halo).
     */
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

            // Purple/magenta fringe: R & B significantly higher than G
            val purpleExcess = min(r, b) - g
            // Blue fringe: B significantly higher than R & G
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

    /**
     * Pure algorithmic 3x3 Unsharp Mask + subtle contrast boost for lunar craters.
     */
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
