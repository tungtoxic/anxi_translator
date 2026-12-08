package com.anxitranslator.vn.anxi_translator.tracking

import com.anxitranslator.vn.anxi_translator.capture.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class VerticalTrackerTest {
    private val screen = Bounds(12.0, 30.0, 252.0, 430.0)
    private val body = Bounds(12.0, 104.0, 252.0, 410.0)
    private val geometry = TrackingGeometry(Bounds(4.0, 8.0, 244.0, 408.0), screen, body)
    private val title = TrackAnchor("title", "Tiêu đề", Bounds(30.0, 40.0, 130.0, 80.0), true)
    private val paragraph = TrackAnchor("first", "Đoạn văn", Bounds(30.0, 220.0, 160.0, 280.0), false)

    @Test fun estimatesPixelMotionAndSeparatesFixedTitle() {
        val tracker = VerticalTracker(geometry, listOf(title, paragraph))
        for ((index, offset) in listOf(0, -18, -48, -68, -30, 12, 12).withIndex()) {
            val result = tracker.update(frame(offset), (index + 1) * 70_000_000L)
            assertEquals(TrackState.TRACKING, result[0].state)
            assertEquals(title.screen.top, result[0].screen!!.top, 0.5)
            assertEquals(TrackState.TRACKING, result[1].state)
            assertEquals(paragraph.screen.top + offset, result[1].screen!!.top, 0.5)
        }
    }

    @Test fun hidesMissingPatchAndReacquiresKnownReference() {
        val tracker = VerticalTracker(geometry, listOf(title, paragraph))
        tracker.update(frame(0), 1_000_000_000)
        val missing = tracker.update(frame(null), 1_070_000_000)
        assertEquals(TrackState.TRACKING, missing[0].state)
        assertEquals(TrackState.REACQUIRING, missing[1].state)
        assertNull(missing[1].screen)
        val lost = tracker.update(frame(null), 2_200_000_000)
        assertEquals(TrackState.LOST, lost[1].state)
        val returned = tracker.update(frame(80), 2_270_000_000)
        assertEquals(TrackState.TRACKING, returned[1].state)
        assertEquals(paragraph.screen.top + 80, returned[1].screen!!.top, 0.5)
    }

    @Test fun rejectsEqualRepeatedPeaks() {
        val tracker = VerticalTracker(geometry, listOf(paragraph))
        assertEquals(TrackState.TRACKING, tracker.update(frame(0), 1_000_000_000)[0].state)
        val ambiguous = tracker.update(frame(-20, repeated = 60), 1_070_000_000)[0]
        assertEquals(TrackState.REACQUIRING, ambiguous.state)
        assertNull(ambiguous.screen)
    }

    @Test fun transformRoundTripsWithCaptureOffset() {
        assertEquals(paragraph.screen, geometry.toScreen(geometry.toCv(paragraph.screen)))
        assertTrue(body.overlap(screen) == body)
    }

    private fun frame(shift: Int?, repeated: Int? = null): GrayFrame {
        val width = 128
        val height = 210
        val pixels = ByteArray(width * height) { 245.toByte() }

        fun draw(anchor: TrackAnchor, dy: Int, seed: Int) {
            val box = geometry.toCv(anchor.screen)
            val rng = Random(seed)
            for (row in 1 until box.height.toInt() - 1) for (col in 1 until box.width.toInt() - 1) {
                val ink = rng.nextBoolean() && row % 5 != 0
                if (!ink) continue
                val y = box.top.toInt() + row + dy / GrayFrame.STEP
                val x = box.left.toInt() + col
                pixels[y * width + x] = 30
            }
        }
        draw(title, 0, 100)
        shift?.let { draw(paragraph, it, 200) }
        repeated?.let { draw(paragraph, it, 200) }
        return GrayFrame(width, height, pixels)
    }
}
