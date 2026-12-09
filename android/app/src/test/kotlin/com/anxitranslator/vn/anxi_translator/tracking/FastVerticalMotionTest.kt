package com.anxitranslator.vn.anxi_translator.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FastVerticalMotionTest {
    private val key = MotionKey("session", 1, 2)
    private val fallback = VerticalMotion(1_000_000_000, -150.0, false, setOf("paragraph"))

    @Test fun matchesSignedTranslationAndZeroWithBothBands() {
        val previous = IntArray(160 * 2) { Random(it + 123).nextInt(600) }
        val matcher = RowProjectionMatcher(160, 2)
        for (delta in listOf(-8, 0, 7)) {
            val next = IntArray(previous.size) { previous.getOrElse(it - delta * 2) { 0 } }
            val match = matcher.match(previous, next, 14)
            assertEquals(FastMotionStatus.MATCHED, match.status)
            assertEquals(delta.toDouble(), match.rows, .1)
        }
    }

    @Test fun rejectsPeriodicityAndBlankProfiles() {
        val matcher = RowProjectionMatcher(160, 2)
        val periodic = IntArray(320) { if ((it / 2) % 8 == 0) 550 else 0 }
        assertEquals(FastMotionStatus.AMBIGUOUS, matcher.match(periodic, periodic, 24).status)
        assertEquals(FastMotionStatus.LOW_TEXTURE, matcher.match(IntArray(320), IntArray(320), 12).status)
    }

    @Test fun usesActualThirtyAndSixtyHertzIntervalsAndStopsImmediately() {
        val estimator = FastMotionAccumulator(key, 2.0)
        estimator.observe(1, 1_000_000_000, 1_003_000_000) { error("First sample has no reference") }
        val motion = estimator.observe(3, 1_033_000_000, 1_036_000_000) {
            ProfileMatch(FastMotionStatus.MATCHED, -5.28, .96)
        }
        assertEquals(-320.0, motion.speed, .01)
        assertEquals(1, motion.droppedCaptures)
        val stop = estimator.observe(4, 1_049_000_000, 1_052_000_000) {
            ProfileMatch(FastMotionStatus.MATCHED, .14, .98)
        }
        assertEquals(0.0, stop.speed, 0.0)
        assertEquals(motion.cumulative, stop.cumulative, 0.0)
        val reverse = estimator.observe(5, 1_065_000_000, 1_068_000_000) {
            ProfileMatch(FastMotionStatus.MATCHED, 1.6, .95)
        }
        assertEquals(200.0, reverse.speed, .01)
    }

    @Test fun resetsAfterTimestampDomainChangeAndDroppedFrames() {
        val estimator = FastMotionAccumulator(key, 2.0)
        val first = estimator.observe(1, 1_000_000_000, 1_004_000_000) { error("Warmup") }
        val clock = estimator.observe(2, 0, 1_037_000_000) { error("Clock switch") }
        assertEquals(FastMotionStatus.CLOCK, clock.status)
        assertEquals(first.epoch + 1, clock.epoch)
        val gap = estimator.observe(20, 0, 1_300_000_000) { error("Dropped interval") }
        assertEquals(FastMotionStatus.GAP, gap.status)
        assertEquals(0.0, gap.cumulative, 0.0)
    }

    @Test fun rebasesWithoutDoublePredictionAndRejectsStaleOrForeignReferences() {
        val anchor = frame(10, 1_000_000_000, 12.0)
        val newer = frame(12, 1_033_000_000, 2.0)
        val latest = frame(14, 1_067_000_000, -8.0)
        assertEquals(-20.0, fuse(anchor, latest).observed, 0.0)
        assertEquals(-10.0, fuse(newer, latest).observed, 0.0)
        assertEquals(0.0, fuse(latest, latest).observed, 0.0)
        assertEquals(fallback, fuse(latest, newer).prediction)
        assertEquals(fallback, fuse(anchor, latest.copy(key = key.copy(generation = 3))).prediction)
        assertEquals(fallback, fuse(anchor, latest, now = 1_250_000_000).prediction)
        assertEquals(fallback, fuse(anchor, latest.copy(epoch = 2)).prediction)
    }

    @Test fun hidesMovingContentOnlyUntilAPreciseAnchorAtTheJump() {
        val anchor = frame(10, 1_000_000_000, 0.0)
        val reset = frame(12, 1_033_000_000, 0.0).copy(status = FastMotionStatus.JUMP, epoch = 2)
        assertTrue(fuse(anchor, reset, jump = 12).hideMoving)
        assertFalse(fuse(reset, reset, jump = 12).hideMoving)
    }

    private fun frame(id: Long, time: Long, shift: Double) = FastMotionFrame(
        key, 1, id, time, time, true, -10.0, shift, -320.0, .96,
        FastMotionStatus.MATCHED, 33_000_000L, 1L,
    )

    private fun fuse(anchor: FastMotionFrame, newest: FastMotionFrame, now: Long = 1_088_000_000, jump: Long = 0L) =
        fuseVerticalMotion(anchor, newest, now, fallback, setOf("paragraph"), jump, anchor.frameId)
}
