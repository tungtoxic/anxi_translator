package com.anxitranslator.vn.anxi_translator.tracking

import com.anxitranslator.vn.anxi_translator.capture.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeometricTrackerTest {
    private val source = listOf(Translation(50.0, 30.0), Translation(190.0, 60.0),
        Translation(65.0, 140.0), Translation(175.0, 160.0))

    @Test fun estimatesZoomAndTranslationAboutAMovingFocalPoint() {
        for ((index, scale) in listOf(1.0, 1.25, 1.5, 2.0, 1.3, 1.0).withIndex()) {
            val center = Translation(80.0 + index * 17, 97.0 - index * 4)
            val pan = Translation(9.0 * index, -6.0 * index)
            val transform = GeometricTransform(scale, center * (1 - scale) + pan)
            val good = source.mapIndexed { id, point -> LandmarkMatch(point, transform.at(point), "block-$id") }
            val wrong = LandmarkMatch(Translation(60.0, 59.0), Translation(200.0, 210.0), "wrong")
            val fit = checkNotNull(fitGeometry(good + wrong))
            assertEquals(scale, fit.transform.scale, 1e-9)
            assertEquals(transform.offset.x, fit.transform.offset.x, 1e-9)
            assertEquals(transform.offset.y, fit.transform.offset.y, 1e-9)
            assertEquals(good, fit.inliers)
        }
    }

    @Test fun rejectsInsufficientSupportAndNonUniformReflow() {
        assertNull(fitGeometry(source.take(2).map { LandmarkMatch(it, it, "body") }))
        assertNull(fitGeometry(source.map {
            LandmarkMatch(it, Translation(it.x * 1.7, it.y * 1.06), "body")
        }))
    }

    @Test fun scaledBoundsMapBackToScreenAndClipAfterTransform() {
        val capture = Bounds(20.0, 44.0, 580.0, 404.0)
        val screen = Bounds(60.0, 75.0, 340.0, 315.0)
        val mapping = TrackingGeometry(capture, screen, screen)
        val anchor = Bounds(95.0, 115.0, 160.0, 190.0)
        val moved = mapping.toScreen(GeometricTransform(1.5, Translation(-26.0, -35.0))
            .apply(mapping.toCv(anchor)))
        assertEquals(97.5, moved.width, 1e-9)
        assertEquals(112.5, moved.height, 1e-9)
        assertEquals(Bounds(110.0, 125.0, 164.0, 180.0), moved.overlap(Bounds(110.0, 125.0, 164.0, 180.0)))
        assertNull(moved.overlap(Bounds(300.0, 200.0, 320.0, 220.0)))
    }
}
