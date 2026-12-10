package com.anxitranslator.vn.anxi_translator.tracking

import com.anxitranslator.vn.anxi_translator.capture.Bounds
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** A uniform scale and an offset in one coordinate space, equivalent to zoom about any focal point. */
internal data class GeometricTransform(
    val scale: Double = 1.0,
    val offset: Translation = Translation.ZERO,
) {
    fun at(point: Translation) = point * scale + offset
    fun apply(bounds: Bounds) = offset.apply(Bounds(bounds.left * scale, bounds.top * scale,
        bounds.right * scale, bounds.bottom * scale))
}

internal data class LandmarkMatch(val source: Translation, val target: Translation, val id: String)
internal data class GeometricFit(val transform: GeometricTransform, val inliers: List<LandmarkMatch>)

/** Deterministic pair hypotheses followed by a centered least-squares fit on mutually consistent pixels. */
internal fun fitGeometry(matches: List<LandmarkMatch>): GeometricFit? {
    var best = emptyList<LandmarkMatch>()
    var bestError = Double.POSITIVE_INFINITY
    for (i in matches.indices) for (j in i + 1 until matches.size) {
        val a = matches[i]
        val b = matches[j]
        val sourceDelta = b.source - a.source
        val separation = dot(sourceDelta, sourceDelta)
        if (separation < 32.0 * 32) continue
        val scale = dot(sourceDelta, b.target - a.target) / separation
        if (scale !in .85..2.15) continue
        val transform = GeometricTransform(scale, ((a.target - a.source * scale) + (b.target - b.source * scale)) * .5)
        val inliers = matches.filter { (transform.at(it.source) - it.target).length <= 3.0 }
        if (inliers.size < best.size) continue
        val error = inliers.sumOf { (transform.at(it.source) - it.target).length }
        if (inliers.size > best.size || error < bestError) {
            best = inliers
            bestError = error
        }
    }
    if (best.size < 3 || best.size * 2 <= matches.size) return null
    val sourceCenter = best.fold(Translation.ZERO) { sum, point -> sum + point.source } * (1.0 / best.size)
    val targetCenter = best.fold(Translation.ZERO) { sum, point -> sum + point.target } * (1.0 / best.size)
    val spread = best.sumOf { dot(it.source - sourceCenter, it.source - sourceCenter) }
    val scale = best.sumOf { dot(it.source - sourceCenter, it.target - targetCenter) } / spread
    if (scale !in .85..2.15) return null
    return GeometricFit(GeometricTransform(scale, targetCenter - sourceCenter * scale), best)
}

private fun dot(a: Translation, b: Translation) = a.x * b.x + a.y * b.y

internal data class GeometricTracking(val blocks: List<TrackedBlock>, val scale: Double?)

internal class GeometricTracker(private val geometry: TrackingGeometry, private val anchors: List<TrackAnchor>) {
    private var reference: List<Landmark>? = null
    private var last = GeometricTransform()
    private var preceding = last
    private var timestamp = 0L
    private var priorTimestamp = 0L
    private val fixed = VerticalTracker(geometry, anchors.filter { it.fixed })

    fun update(frame: GrayFrame, now: Long): GeometricTracking {
        val viewport = geometry.bodyCv.overlap(Bounds(0.0, 0.0, frame.width.toDouble(), frame.height.toDouble()))
        val fixedBlocks = fixed.update(frame, now)
        if (viewport == null) return GeometricTracking(fixedBlocks, null)
        val landmarks = reference ?: anchors.filterNot { it.fixed }.flatMap { anchor ->
            Landmark.seed(frame, geometry.toCv(anchor.screen).overlap(viewport), anchor.id)
        }.takeIf { it.size >= 3 }?.also { reference = it }.orEmpty()
        val gap = now - timestamp
        val interval = timestamp - priorTimestamp
        val fraction = if (timestamp > 0 && interval > 0 && gap in 1..110_000_000L)
            (gap.toDouble() / interval).coerceAtMost(1.0) else 0.0
        val expected = GeometricTransform(
            (last.scale + (last.scale - preceding.scale) * fraction).coerceIn(.85, 2.15),
            last.offset + (last.offset - preceding.offset) * fraction,
        )
        val region = SearchRegion(ceil(viewport.left).toInt(), ceil(viewport.top).toInt(),
            floor(viewport.right).toInt(), floor(viewport.bottom).toInt())
        fun estimate(around: GeometricTransform, radius: Int) =
            fitGeometry(landmarks.mapNotNull { it.find(frame, region, around, radius) })
        val fit = estimate(expected, 10) ?: if (last != GeometricTransform()) {
            estimate(last, 12) ?: estimate(GeometricTransform(), 4)
        } else null
        if (fit != null) {
            preceding = last
            last = fit.transform
            priorTimestamp = timestamp
            timestamp = now
        }
        val support = fit?.inliers.orEmpty().groupingBy { it.id }.eachCount()
        val moving = anchors.filterNot { it.fixed }.map { anchor ->
            val original = geometry.toCv(anchor.screen)
            val located = fit?.transform?.apply(original)
            if ((support[anchor.id] ?: 0) >= 1 && located?.overlap(viewport) != null) {
                TrackedBlock(anchor, TrackState.TRACKING, geometry.toScreen(located), .9)
            } else TrackedBlock(anchor, TrackState.REACQUIRING, null, 0.0)
        }
        return GeometricTracking(fixedBlocks + moving, fit?.transform?.scale)
    }

    private data class SearchRegion(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private class Landmark(val id: String, val point: Translation, val samples: IntArray) {
        fun find(frame: GrayFrame, region: SearchRegion, transform: GeometricTransform, radius: Int): LandmarkMatch? {
            val predicted = transform.at(point)
            val cx = predicted.x.roundToInt()
            val cy = predicted.y.roundToInt()
            val offsets = IntArray(7) { ((it - 3) * 2 * transform.scale).roundToInt() }
            val margin = offsets.last()
            val minX = maxOf(region.left + margin, cx - radius)
            val minY = maxOf(region.top + margin, cy - radius)
            val maxX = minOf(region.right - margin - 1, cx + radius)
            val maxY = minOf(region.bottom - margin - 1, cy + radius)
            if (minX > maxX || minY > maxY) return null
            fun error(x: Int, y: Int): Int {
                var sum = 0
                var i = 0
                for (dy in offsets) for (dx in offsets) {
                    sum += abs(frame[x + dx, y + dy] - samples[i++])
                }
                return sum
            }
            var x = cx.coerceIn(minX, maxX)
            var y = cy.coerceIn(minY, maxY)
            var best = error(x, y)
            if (best > 230) {
                for (py in minY..maxY) for (px in minX..maxX) {
                    val score = error(px, py)
                    if (score < best) {
                        best = score
                        x = px
                        y = py
                    }
                }
                if (best > 1_550) return null
                for (py in minY..maxY step 2) for (px in minX..maxX step 2) {
                    if (maxOf(abs(px - x), abs(py - y)) >= 4 && error(px, py) < best + 130) return null
                }
            }
            fun subpixel(a: Int, b: Int): Double =
                if (a + b > 2 * best) ((a - b).toDouble() / (2 * (a + b - 2 * best))).coerceIn(-.5, .5) else 0.0
            val dx = if (x > minX && x < maxX) subpixel(error(x - 1, y), error(x + 1, y)) else 0.0
            val dy = if (y > minY && y < maxY) subpixel(error(x, y - 1), error(x, y + 1)) else 0.0
            return LandmarkMatch(point, Translation(x + dx, y + dy), id)
        }

        companion object {
            fun seed(frame: GrayFrame, bounds: Bounds?, id: String): List<Landmark> {
                if (bounds == null) return emptyList()
                val landmarks = mutableListOf<Landmark>()
                for (row in 0..1) for (column in 0..2) {
                    val left = ceil(bounds.left + bounds.width * column / 3).toInt()
                    val right = floor(bounds.left + bounds.width * (column + 1) / 3).toInt()
                    val top = ceil(bounds.top + bounds.height * row / 2).toInt()
                    val bottom = floor(bounds.top + bounds.height * (row + 1) / 2).toInt()
                    var best = 0
                    var chosen: Landmark? = null
                    for (y in top + 7 until bottom - 6 step 3) for (x in left + 7 until right - 6 step 3) {
                        var ink = 0
                        var edgeX = 0
                        var edgeY = 0
                        for (dy in -6..6 step 2) for (dx in -6..6 step 2) {
                            val value = frame[x + dx, y + dy]
                            if (value < 100) ink++
                            if (dx < 6) edgeX += abs(value - frame[x + dx + 2, y + dy])
                            if (dy < 6) edgeY += abs(value - frame[x + dx, y + dy + 2])
                        }
                        val strength = minOf(edgeX, edgeY)
                        if (ink in 7..32 && strength > maxOf(600, best)) {
                            best = strength
                            chosen = Landmark(id, Translation(x.toDouble(), y.toDouble()),
                                IntArray(49) { frame[x + (it % 7 - 3) * 2, y + (it / 7 - 3) * 2] })
                        }
                    }
                    chosen?.let(landmarks::add)
                }
                return landmarks
            }
        }
    }
}
