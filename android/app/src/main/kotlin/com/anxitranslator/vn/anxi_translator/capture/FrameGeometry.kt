package com.anxitranslator.vn.anxi_translator.capture

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal data class Bounds(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top

    fun project(roi: Bounds) = Bounds(
        left + width * roi.left, top + height * roi.top,
        left + width * roi.right, top + height * roi.bottom,
    )

    fun toPixels() = listOf(floor(left).toInt(), floor(top).toInt(), ceil(right).toInt(), ceil(bottom).toInt())
    fun normalized() = width > 0 && height > 0 && left >= 0 && top >= 0 && right <= 1 && bottom <= 1
    fun array() = listOf(left, top, right, bottom)
}

internal data class FixtureGeometry(val safeScreen: Bounds, val rotation: Int, val density: Int)

internal data class CoordinateMapper(
    val revision: Long,
    val fixture: FixtureGeometry,
    val safeCapture: Bounds,
) {
    fun mapRoi(roi: Bounds, roiRevision: Long): Bounds? =
        if (revision == roiRevision && roi.normalized()) safeCapture.project(roi) else null

    companion object {
        fun calibrate(
            revision: Long,
            fixture: FixtureGeometry,
            anchors: List<Pair<Double, Double>>,
            width: Int,
            height: Int,
        ): CoordinateMapper? {
            if (anchors.size != 4 || fixture.safeScreen.width <= 0 || fixture.safeScreen.height <= 0) return null
            val (tl, tr, bl, br) = anchors
            if (abs(tl.first - bl.first) > 4 || abs(tr.first - br.first) > 4 ||
                abs(tl.second - tr.second) > 4 || abs(bl.second - br.second) > 4) return null

            val xSpan = tr.first - tl.first
            val ySpan = bl.second - tl.second
            if (xSpan <= 0 || ySpan <= 0) return null
            // The fixture places the four anchors at x=.12/.88 and y=.17/.85.
            val safeWidth = xSpan / .76
            val safeHeight = ySpan / .68
            val x = tl.first - safeWidth * .12
            val y = tl.second - safeHeight * .17
            val scaleX = safeWidth / fixture.safeScreen.width
            val scaleY = safeHeight / fixture.safeScreen.height
            if (abs(scaleX / scaleY - 1) > .03 || x < -6 || y < -6 ||
                x + safeWidth > width + 6 || y + safeHeight > height + 6) return null
            val safe = Bounds(x.coerceAtLeast(0.0), y.coerceAtLeast(0.0),
                (x + safeWidth).coerceAtMost(width.toDouble()), (y + safeHeight).coerceAtMost(height.toDouble()))
            return CoordinateMapper(revision, fixture, safe)
        }
    }
}

internal class RgbaPlane(
    private val bytes: ByteBuffer,
    val width: Int,
    val height: Int,
    val pixelStride: Int,
    val rowStride: Int,
) {
    private val offset = bytes.position()

    init {
        val lineSize = (width - 1L) * pixelStride + 4
        require(width > 0 && height > 0 && pixelStride >= 4 && rowStride >= lineSize &&
            offset + (height - 1L) * rowStride + lineSize <= bytes.limit())
    }

    fun argb(x: Int, y: Int): Int {
        val index = offset + y * rowStride + x * pixelStride
        val r = bytes.get(index).toInt() and 255
        val g = bytes.get(index + 1).toInt() and 255
        val b = bytes.get(index + 2).toInt() and 255
        return (255 shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun green(x: Int, y: Int): Int = bytes.get(offset + y * rowStride + x * pixelStride + 1).toInt() and 255

    fun copyLuma(step: Int): ByteArray {
        val output = ByteArray(width / step * (height / step))
        copyLuma(step, output, ByteArray(lumaScratchBytes))
        return output
    }

    val lumaScratchBytes get() = (width - 1) * pixelStride + 3

    fun copyLuma(step: Int, output: ByteArray, row: ByteArray) {
        val columns = width / step
        val rows = height / step
        require(output.size == columns * rows && row.size == lumaScratchBytes)
        val input = bytes.duplicate()
        for (y in 0 until rows) {
            input.position(offset + y * step * rowStride)
            input.get(row)
            var rgbIndex = 0
            var outputIndex = y * columns
            repeat(columns) {
                val r = row[rgbIndex].toInt() and 255
                val g = row[rgbIndex + 1].toInt() and 255
                val b = row[rgbIndex + 2].toInt() and 255
                output[outputIndex++] = ((r * 77 + g * 150 + b * 29) shr 8).toByte()
                rgbIndex += step * pixelStride
            }
        }
    }

    fun containsBubbleMarker(): Boolean {
        for (y in 2 until height step 4) for (x in 2 until width-12 step 4)
            if (argb(x,y)==0xffde15eb.toInt() && argb(x+12,y)==0xff14eb8b.toInt()) return true
        return false
    }

    fun copyPixels(): IntArray {
        val pixels = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) pixels[y * width + x] = argb(x, y)
        return pixels
    }
}

internal data class FrameProbe(val mapper: CoordinateMapper, val tick: Int, val overlayPresent: Boolean)

internal object FixtureProbe {
    const val GEOMETRY_ACTION = "com.anxitranslator.vn.overlayfixture.CAPTURE_GEOMETRY"
    const val GEOMETRY_PERMISSION = "com.anxitranslator.vn.anxi_translator.CAPTURE_FIXTURE"
    const val OVERLAY_MARKER = "ANXI_OVERLAY_739"
    const val OVERLAY_RGB = 0xFFFF00FF.toInt()

    fun sample(plane: RgbaPlane, fixture: FixtureGeometry, revision: Long): FrameProbe? {
        val hits = List(4) { PointSamples() }
        var markerSamples = 0
        for (y in 3 until plane.height step 6) {
            for (x in 3 until plane.width step 6) {
                val rgb = plane.argb(x, y) and 0xFFFFFF
                val anchor = when (rgb) {
                    0xE83429 -> 0
                    0x09AE47 -> 1
                    0x185BF2 -> 2
                    0xFFC427 -> 3
                    else -> -1
                }
                if (anchor >= 0) hits[anchor].add(x, y)
                val r = rgb shr 16
                val g = (rgb shr 8) and 255
                val b = rgb and 255
                // Magenta is distinct from the four anchors and the fixture's grayscale tick.
                if (r >= 148 && b >= 148 && minOf(r, b) - g >= 55 && abs(r - b) < 35) markerSamples++
            }
        }
        val centers = hits.map { it.center() ?: return null }
        val mapper = CoordinateMapper.calibrate(revision, fixture, centers, plane.width, plane.height) ?: return null
        return FrameProbe(mapper, tick(plane, mapper) ?: return null, markerSamples >= 3)
    }

    fun hasFixtureMarkers(plane: RgbaPlane, mapper: CoordinateMapper): Boolean =
        tick(plane, mapper) != null &&
            sampleAt(plane, mapper, .12, .17) == 0xE83429 &&
            sampleAt(plane, mapper, .88, .85) == 0xFFC427

    private fun tick(plane: RgbaPlane, mapper: CoordinateMapper): Int? {
        val rgb = sampleAt(plane, mapper, .50, .25)
        val level = rgb and 255
        if (rgb != level * 0x010101 || level !in 32..200 || (level - 32) % 24 != 0) return null
        return (level - 32) / 24
    }

    private fun sampleAt(plane: RgbaPlane, mapper: CoordinateMapper, fx: Double, fy: Double): Int {
        val safe = mapper.safeCapture
        val x = (safe.left + safe.width * fx).roundToInt().coerceIn(0, plane.width - 1)
        val y = (safe.top + safe.height * fy).roundToInt().coerceIn(0, plane.height - 1)
        return plane.argb(x, y) and 0xFFFFFF
    }

    private class PointSamples {
        var count = 0
        var xSum = 0L
        var ySum = 0L
        var minX = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE

        fun add(x: Int, y: Int) {
            count++
            xSum += x
            ySum += y
            minX = minOf(minX, x)
            maxX = maxOf(maxX, x)
            minY = minOf(minY, y)
            maxY = maxOf(maxY, y)
        }

        fun center(): Pair<Double, Double>? =
            if (count >= 4 && maxX - minX <= 150 && maxY - minY <= 150)
                Pair(xSum.toDouble() / count, ySum.toDouble() / count) else null
    }
}
