package com.anxitranslator.vn.anxi_translator.tracking

import com.anxitranslator.vn.anxi_translator.capture.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerticalMotionTest {
    private val estimator = VerticalMotionEstimator()
    private val interval = 62_500_000L
    private val initially = 1_000_000_000L
    private val refresh = 16_666_667L

    @Test fun usesConsistentParagraphsAndExcludesFixedAndOutliers() {
        update(0, 0.0)
        val estimate = update(1, -20.0, outlier = 100.0)
        assertEquals(-320.0, estimate.pixelsPerSecond, .001)
        assertEquals(setOf("first", "second", "third"), estimate.supportedIds)
        val reference = estimate.referenceNanos
        assertEquals(-23.4667, estimate.offsetAt(reference + 40_000_000, refresh), .001)
        assertTrue(estimate.canAdvance(reference + 40_000_000, refresh))
        assertEquals(-33.6, estimate.offsetAt(reference + 500_000_000, refresh), .001)
        assertFalse(estimate.canAdvance(reference + 500_000_000, refresh))
    }

    @Test fun stopsImmediatelyAndDropsOldDirectionAtReversal() {
        update(0, 0.0)
        update(1, -20.0)
        assertEquals(0.0, update(2, -20.0).pixelsPerSecond, 0.0)
        assertEquals(-320.0, update(3, -40.0).pixelsPerSecond, 0.0)
        assertEquals(0.0, update(4, -20.0).pixelsPerSecond, 0.0)
        assertEquals(320.0, update(5, 0.0).pixelsPerSecond, 0.0)
    }

    @Test fun requiresMatchedHistoryAfterLossAndRejectsLongIntervals() {
        update(0, 0.0)
        val lost = estimator.estimate(listOf(block("first", -20.0)), initially + interval, initially + interval)
        assertTrue(lost.supportedIds.isEmpty())
        assertEquals(0.0, update(2, -40.0).pixelsPerSecond, 0.0)
        assertEquals(0.0, update(6, -60.0).pixelsPerSecond, 0.0)
    }

    @Test fun usesAcquireClockWithoutProducerAllowanceWhenImageClockDisagrees() {
        val acquire = initially + interval
        estimator.estimate(blocks(0.0), 10L, initially)
        val result = estimator.estimate(blocks(-20.0), 20L, acquire)
        assertFalse(result.useProducerAllowance)
        assertEquals(acquire, result.referenceNanos)
        assertEquals(-12.8, result.offsetAt(acquire + 40_000_000L, refresh), .001)
    }

    private fun update(index: Int, offset: Double, outlier: Double = offset): VerticalMotion {
        val time = initially + index * interval
        return estimator.estimate(blocks(offset, outlier), time, time + 5_000_000L)
    }

    private fun blocks(offset: Double, outlier: Double = offset) = listOf(
        block("first", offset), block("second", offset), block("third", offset),
        block("outlier", outlier), block("title", 0.0, fixed = true),
    )

    private fun block(id: String, offset: Double, fixed: Boolean = false): TrackedBlock {
        val bounds = Bounds(10.0, 50.0, 310.0, 110.0)
        return TrackedBlock(TrackAnchor(id, id, bounds, fixed), TrackState.TRACKING,
            bounds.copy(top = bounds.top + offset, bottom = bounds.bottom + offset), 1.0)
    }
}
