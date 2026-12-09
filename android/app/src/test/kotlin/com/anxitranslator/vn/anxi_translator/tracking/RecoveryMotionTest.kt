package com.anxitranslator.vn.anxi_translator.tracking

import com.anxitranslator.vn.anxi_translator.capture.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RecoveryMotionTest {
    private val screen = Bounds(0.0, 0.0, 420.0, 320.0)
    private val body = Bounds(0.0, 60.0, 420.0, 320.0)
    private val geometry = TrackingGeometry(screen, screen, body)
    private val blocks = listOf(
        TrackAnchor("left", "left", Bounds(50.0, 95.0, 185.0, 285.0), false),
        TrackAnchor("right", "right", Bounds(220.0, 95.0, 365.0, 285.0), false),
    )
    private val key = MotionKey("test", 1, 4, 7)
    private val random = Random(325)
    private val reference = ByteArray(210 * 160) { if (random.nextBoolean()) 228.toByte() else 35 }

    private fun frame(x: Int, y: Int): GrayFrame {
        val array = ByteArray(reference.size) { 244.toByte() }
        for (yy in 5..154) for (xx in 10..199) {
            array[yy * 210 + xx] = reference[(yy - y) * 210 + xx - x]
        }
        return GrayFrame(210, 160, array)
    }

    @Test fun matchesDiagonalMotionThenStopsAndReverses() {
        val estimator = SparseInterFrameMotion(key, geometry, blocks)
        estimator.update(frame(0, 0), 1, 50_000_000, 50_000_000)
        val motion = estimator.update(frame(4, -3), 2, 83_000_000, 83_000_000)
        assertEquals(FastMotionStatus.MATCHED, motion.status)
        assertEquals(Translation(8.0, -6.0), motion.vector?.measured)
        val stationary = estimator.update(frame(4, -3), 3, 121_000_000, 121_000_000)
        assertEquals(Translation.ZERO, stationary.vector?.velocity)
        val reversal = estimator.update(frame(1, -2), 4, 165_000_000, 165_000_000)
        assertEquals(Translation(-6.0, 2.0), reversal.vector?.measured)
        assertEquals(reversal, estimator.update(frame(0, 0), 2, 200_000_000, 200_000_000))
        val gap = estimator.update(frame(1, -2), 5, 280_000_000, 280_000_000)
        assertEquals(FastMotionStatus.GAP, gap.status)
        assertTrue(gap.epoch > reversal.epoch)
    }

    @Test fun preciseFallbackRespectsValidityAndVectorLimit() {
        val held = VectorFusion(hidden = setOf("right"), reason = "FAST_STALE")
        val prediction = PreciseVectorPrediction(100_000_000, true, Translation(500.0, 500.0),
            setOf("left", "right"))
        val result = prediction.applyTo(held, 160_000_000, 16_666_667)
        assertEquals(setOf("left"), result.supported)
        assertEquals(36.0, result.extrapolated.length, 1e-6)
        assertFalse(result.animate)
        assertEquals(held, prediction.applyTo(held, 210_000_000, 16_666_667))
    }

    @Test fun efficientPreciseSearchVerifiesAnIrregularFrameInterval() {
        val tracker = PlanarTracker(geometry, blocks, fast = false, efficient = true)
        for ((index, displacement) in listOf(0, 3, 11).withIndex()) {
            val times = listOf(50_000_000L, 81_000_000L, 158_000_000L)
            val moved = if (displacement <= 4) frame(displacement, 0) else shiftedFrame(displacement)
            val matches = tracker.match(210, 160, times[index], read = moved::get)
            assertEquals(displacement.toDouble(), matches.positions.getValue("left").cv.x, .5)
        }
    }

    private fun shiftedFrame(dx: Int): GrayFrame = GrayFrame(210, 160, ByteArray(reference.size) { index ->
        if (index % 210 >= dx) reference[index - dx] else 244.toByte()
    })
}
