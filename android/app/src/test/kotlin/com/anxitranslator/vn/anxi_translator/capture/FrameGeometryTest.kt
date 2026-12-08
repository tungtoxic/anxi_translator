package com.anxitranslator.vn.anxi_translator.capture

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class FrameGeometryTest {
    @Test
    fun readsPixelsWithPixelStrideAndNoPaddingAfterFinalRow() {
        val buffer = ByteBuffer.allocate(25)
        buffer.position(2)
        listOf(2, 8, 15, 21).forEachIndexed { index, offset ->
            buffer.put(offset, (10 + index).toByte())
            buffer.put(offset + 1, 20.toByte())
            buffer.put(offset + 2, 30.toByte())
        }
        val image = RgbaPlane(buffer, 2, 2, 6, 13)
        assertEquals(listOf(0xFF0A141E, 0xFF0B141E, 0xFF0C141E, 0xFF0D141E).map { it.toInt() },
            image.copyPixels().toList())
        assertThrows(IllegalArgumentException::class.java) { RgbaPlane(buffer, 2, 2, 6, 14) }
    }

    @Test
    fun readsDownsampledLumaWithoutMutatingStridedSource() {
        val buffer = ByteBuffer.allocateDirect(98)
        buffer.position(2)
        for (y in 0..3) for (x in 0..3) {
            val offset = 2 + y * 26 + x * 4
            val gray = (40 + y * 10 + x * 3).toByte()
            buffer.put(offset, gray)
            buffer.put(offset + 1, gray)
            buffer.put(offset + 2, gray)
        }
        val image = RgbaPlane(buffer, 4, 4, 4, 26)
        assertEquals(listOf<Byte>(40, 46, 60, 66), image.copyLuma(2).toList())
        assertEquals(2, buffer.position())
    }

    @Test
    fun mapsAnInsetViewportWithoutAssumingEqualDisplayAndCaptureBounds() {
        val fixture = FixtureGeometry(Bounds(20.0, 60.0, 820.0, 1540.0), 0, 320)
        val anchors = listOf(58.0 to 155.8, 362.0 to 155.8, 58.0 to 659.0, 362.0 to 659.0)
        val mapper = checkNotNull(CoordinateMapper.calibrate(7, fixture, anchors, 420, 800))
        val center = checkNotNull(mapper.mapRoi(Bounds(.25, .25, .75, .75), 7))
        assertEquals(110.0, center.left, .01)
        assertEquals(215.0, center.top, .01)
        assertEquals(310.0, center.right, .01)
        assertEquals(585.0, center.bottom, .01)
        assertNull(mapper.mapRoi(Bounds(.25, .25, .75, .75), 6))
        assertNull(mapper.mapRoi(Bounds(-.01, 0.0, 1.0, 1.0), 7))
    }

    @Test
    fun rejectsAmbiguousOrStretchedCaptureGeometry() {
        val fixture = FixtureGeometry(Bounds(0.0, 0.0, 800.0, 1480.0), 0, 320)
        val bad = listOf(58.0 to 155.8, 362.0 to 155.8, 58.0 to 590.0, 362.0 to 590.0)
        assertNull(CoordinateMapper.calibrate(1, fixture, bad, 420, 800))
        assertNull(CoordinateMapper.calibrate(1, fixture, bad.take(3), 420, 800))
    }

    @Test
    fun findsFixtureSignatureAndDetectsOverlayColorOnAnActualRgbaBuffer() {
        val width = 400
        val height = 600
        val stride = width * 4 + 16
        val bytes = ByteBuffer.allocate(stride * height)
        fun square(cx: Int, cy: Int, color: Int) {
            for (y in cy - 11..cy + 11) for (x in cx - 11..cx + 11) {
                val index = y * stride + x * 4
                bytes.put(index, (color shr 16).toByte())
                bytes.put(index + 1, (color shr 8).toByte())
                bytes.put(index + 2, color.toByte())
            }
        }
        val geometry = FixtureGeometry(Bounds(0.0, 60.0, 400.0, 660.0), 0, 160)
        val rgba = RgbaPlane(bytes, width, height, 4, stride)
        assertNull(FixtureProbe.sample(rgba, geometry, 1))
        square(48, 102, 0xE83429)
        square(352, 102, 0x09AE47)
        square(48, 510, 0x185BF2)
        square(352, 510, 0xFFC427)
        square(200, 150, 0x686868)
        val clean = checkNotNull(FixtureProbe.sample(rgba, geometry, 1))
        assertEquals(3, clean.tick)
        assertEquals(false, clean.overlayPresent)
        square(160, 300, 0xE15CE1)
        assertEquals(true, FixtureProbe.sample(rgba, geometry, 1)?.overlayPresent)
    }
}
