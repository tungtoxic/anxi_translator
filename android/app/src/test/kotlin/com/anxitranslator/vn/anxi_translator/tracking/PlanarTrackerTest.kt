package com.anxitranslator.vn.anxi_translator.tracking

import com.anxitranslator.vn.anxi_translator.capture.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlanarTrackerTest {
    private val screen = Bounds(0.0, 0.0, 280.0, 240.0)
    private val body = Bounds(0.0, 40.0, 280.0, 240.0)
    private val geometry = TrackingGeometry(screen, screen, body)
    private val moving = TrackAnchor("body", "body", Bounds(40.0, 80.0, 142.0, 170.0), false)
    private val fixed = TrackAnchor("title", "title", Bounds(40.0, 4.0, 142.0, 34.0), true)
    private val bodyBox = geometry.toCv(moving.screen)
    private val titleBox = geometry.toCv(fixed.screen)
    private val random = Random(82)
    private val pixels = Array(120) { IntArray(140) { if (random.nextBoolean()) 30 else 245 } }

    private fun image(dx: Int, dy: Int, empty: Boolean = false, repetition: Boolean = false): (Int, Int) -> Int =
        { x, y ->
            val sx = x - dx
            val sy = y - dy
            when {
                empty -> 245
                x.toDouble() in titleBox.left..titleBox.right && y.toDouble() in titleBox.top..titleBox.bottom ->
                    pixels[y][x]
                sy.toDouble() in bodyBox.top..<bodyBox.bottom && sx.toDouble() in bodyBox.left..<bodyBox.right ->
                    if (repetition) if (sx % 6 < 3) 30 else 245 else pixels[sy][sx]
                else -> 245
            }
        }

    @Test fun matchesEachAxisAndDifferentDiagonalSpeeds() {
        val tracker = PlanarTracker(geometry, listOf(moving, fixed), fast = false)
        val translations = listOf(0 to 0, 7 to 0, 7 to -5, 0 to 5, -3 to 2, -3 to 2)
        translations.forEachIndexed { i, (x, y) ->
            val observed = tracker.match(140, 120, (i + 1) * 66_000_000L, read = image(x, y))
            val offset = observed.positions.getValue("body").cv
            assertEquals(x.toDouble(), offset.x, .6)
            assertEquals(y.toDouble(), offset.y, .6)
            assertEquals(0.0, observed.positions.getValue("title").cv.length, .6)
        }
    }

    @Test fun supportsPartialClippingOnEverySideAndCorner() {
        val tightBody = Bounds(26.0, 66.0, 156.0, 184.0)
        for ((x, y) in listOf(-13 to 0, 13 to 0, 0 to -13, 0 to 13, -13 to 13)) {
            val tracker = PlanarTracker(TrackingGeometry(screen, screen, tightBody), listOf(moving), fast = false)
            tracker.match(140, 120, 66_000_000, read = image(0, 0))
            val observed = tracker.match(140, 120, 132_000_000, read = image(x, y))
            assertEquals(x.toDouble(), observed.positions.getValue("body").cv.x, .6)
            assertEquals(y.toDouble(), observed.positions.getValue("body").cv.y, .6)
        }
    }

    @Test fun refusesBlankFramesAndDisprovesAnUnmatchedLargeJump() {
        val tracker = PlanarTracker(geometry, listOf(moving), fast = true)
        assertTrue(tracker.match(140, 120, 30_000_000, read = image(0, 0, empty = true)).positions.isEmpty())
        assertTrue(tracker.match(140, 120, 60_000_000, read = image(0, 0)).positions.containsKey("body"))
        val jump = tracker.match(140, 120, 90_000_000, read = image(61, 25))
        assertTrue(jump.positions.isEmpty())
        assertTrue("body" in jump.disproved)
    }

    @Test fun refusesPeriodicCandidatesThatWouldChangeIdentity() {
        val tracker = PlanarTracker(geometry, listOf(moving), fast = true)
        tracker.match(140, 120, 30_000_000, read = image(0, 0, repetition = true))
        assertTrue(tracker.match(140, 120, 60_000_000, read = image(3, 0, repetition = true)).positions.isEmpty())
    }

    @Test fun vectorRebasesAndCapsExtrapolationInScreenCoordinates() {
        val map = TrackingGeometry(Bounds(20.0, 44.0, 580.0, 404.0), screen, body)
        val key = MotionKey("test", 2, 3, 4)
        val accumulator = VectorAccumulator(key, map)
        fun sample(x: Double, y: Double) = PlanarMatches(mapOf("body" to PatchPosition(Translation(x, y), 0.0)), emptySet())
        val anchor = accumulator.observe(sample(0.0, 0.0), 1, 40_000_000, 40_000_000)
        val latest = accumulator.observe(sample(12.0, 12.0), 3, 80_000_000, 80_000_000)
        assertEquals(1L, latest.droppedCaptures)
        val fused = fusePlanarMotion(anchor, latest, map, 1, 160_000_000, 16_666_667, setOf("body"))
        assertEquals(12.0, fused.observed.x, 1e-6)
        assertEquals(16.0, fused.observed.y, 1e-6)
        assertEquals(36.0, fused.extrapolated.length, 1e-6)
        assertEquals(Translation.ZERO, fusePlanarMotion(latest, latest, map, 3, 80_000_000, 0, setOf("body")).shift)
        assertEquals(latest, accumulator.observe(sample(99.0, 99.0), 2, 90_000_000, 90_000_000))
        val gap = accumulator.observe(PlanarMatches(emptyMap(), setOf("body")), 4, 200_000_000, 200_000_000)
        val lost = fusePlanarMotion(latest, gap, map, 3, 202_000_000, 0, setOf("body"))
        assertEquals(FastMotionStatus.GAP, gap.status)
        assertTrue("body" in lost.hidden)
        assertTrue(lost.supported.isEmpty())
        assertFalse("body" in fusePlanarMotion(latest, gap.copy(key = key.copy(revision = 4)), map,
            3, 202_000_000, 0, setOf("body")).hidden)
    }

    @Test fun transformsBoundsBeforeClippingWithNonZeroOrigins() {
        val map = TrackingGeometry(Bounds(40.0, 70.0, 600.0, 430.0), Bounds(50.0, 70.0, 330.0, 310.0),
            Bounds(75.0, 100.0, 330.0, 310.0))
        val bounds = Bounds(70.0, 80.0, 110.0, 120.0)
        val restored = map.toScreen(map.toCv(bounds))
        assertEquals(bounds, restored)
        val moved = map.screenTranslation(Translation(12.0, 9.0)).apply(restored)
        val roi = Bounds(90.0, 111.0, 120.0, 160.0)
        assertEquals(Bounds(90.0, 111.0, 120.0, 132.0), moved.overlap(roi))
    }
}
