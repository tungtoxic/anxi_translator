package com.anxitranslator.vn.anxi_translator.tracking

import com.anxitranslator.vn.anxi_translator.capture.Bounds
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Translation between positions in the same coordinate system. */
internal data class Translation(val x: Double = 0.0, val y: Double = 0.0) {
    operator fun plus(other: Translation) = Translation(x + other.x, y + other.y)
    operator fun minus(other: Translation) = Translation(x - other.x, y - other.y)
    operator fun times(factor: Double) = Translation(x * factor, y * factor)
    val length get() = hypot(x, y)
    fun bounded(max: Double) = if (length > max) this * (max / length) else this
    fun apply(bounds: Bounds) = Bounds(bounds.left + x, bounds.top + y, bounds.right + x, bounds.bottom + y)

    companion object { val ZERO = Translation() }
}

internal data class PatchPosition(val cv: Translation, val score: Double)
internal data class PlanarMatches(
    val positions: Map<String, PatchPosition>,
    val disproved: Set<String>,
)

internal class PatchWork {
    val candidates = LongArray(3)
    val samples = LongArray(3)
    var initializedSamples = 0L
    var scoreBufferBytes = 0L
    var level = 0
}

/**
 * Absolute sparse matching against immutable references. Candidate work is independent of the
 * viewport area. The fast pass omits fixed content and reads only points from the live plane.
 */
internal class PlanarTracker(geometry: TrackingGeometry, anchors: List<TrackAnchor>, private val fast: Boolean,
                             private val efficient: Boolean = false) {
    private val tracks = anchors.filter { !fast || !it.fixed }.map {
        Track(it, geometry.toCv(it.screen), if (it.fixed) geometry.fixedCv else geometry.bodyCv)
    }
    private var motion = Translation.ZERO
    private var previousTime = 0L
    private var step = Translation.ZERO
    private var observedAt = 0L
    private var observedInterval = 0L

    private class Track(val anchor: TrackAnchor, val bounds: Bounds, val viewport: Bounds) {
        var template: Patch? = null
        var last: PatchPosition? = null
        var misses = 0
    }

    fun match(
        width: Int, height: Int, time: Long, hints: Map<String, PatchPosition> = emptyMap(),
        work: PatchWork? = null,
        read: (Int, Int) -> Int,
    ): PlanarMatches {
        val elapsed = time - previousTime
        val prediction = if (efficient) {
            val gap = time - observedAt
            if (gap in 1..150_000_000 && observedInterval > 0) (step * (gap.toDouble() / observedInterval)).bounded(24.0)
            else Translation.ZERO
        } else if (elapsed in 1..100_000_000) step else Translation.ZERO
        previousTime = time
        val positions = linkedMapOf<String, PatchPosition>()
        val disproved = mutableSetOf<String>()
        val sharedHint = hints.values.firstOrNull()?.cv
        for (track in tracks) {
            val viewport = track.viewport.overlap(Bounds(0.0, 0.0, width.toDouble(), height.toDouble())) ?: continue
            val box = track.bounds.overlap(viewport)
            val patch = track.template ?: box?.let { Patch.create(it, if (fast) 64 else 112, efficient, work, read) }
                ?.also { track.template = it } ?: continue
            val previous = track.last?.cv ?: Translation.ZERO
            val expected = when {
                track.anchor.fixed -> Translation.ZERO
                track.anchor.id in hints -> hints.getValue(track.anchor.id).cv
                sharedHint != null -> sharedHint
                track.misses == 0 && track.last != null -> previous + prediction
                else -> motion + prediction
            }
            val radius = when {
                track.anchor.fixed -> 2
                track.anchor.id in hints -> 3
                fast -> 8
                else -> 12
            }
            if (work != null) work.level = 0
            val match = patch.search(viewport, expected, radius, work, read)
                ?: if (track.anchor.fixed) null else {
                    if (work != null) work.level = 1
                    patch.search(viewport, motion, if (fast) 14 else 22, work, read)
                }
                ?: if (track.anchor.fixed || motion.length < 12) null
                else {
                    if (work != null) work.level = 2
                    patch.search(viewport, Translation.ZERO, if (fast) 4 else 8, work, read)
                }
            if (match != null) {
                track.last = match
                track.misses = 0
                positions[track.anchor.id] = match
            } else {
                track.misses++
                if (patch.scoreAt(viewport, previous.x.roundToInt(), previous.y.roundToInt(), read) > .29) {
                    disproved.add(track.anchor.id)
                }
            }
        }
        val moving = positions.filterKeys { id -> tracks.any { it.anchor.id == id && !it.anchor.fixed } }
        val pivot = medianTranslation(moving.values.map { it.cv })
        if (pivot != null) {
            // A candidate found on a repeated paragraph cannot independently move against the
            // consensus of this single moving layer. Without consensus it remains unsupported.
            if (moving.size >= 2) {
                val outliers = moving.filterValues { (it.cv - pivot).length > 4.0 }.keys
                for (id in outliers) {
                    positions.remove(id)
                    disproved.add(id)
                    tracks.first { it.anchor.id == id }.apply { last = null; misses++ }
                }
            }
            if (moving.keys.any { it in positions }) {
                step = (pivot - motion).bounded(20.0)
                motion = pivot
                observedInterval = if (observedAt == 0L) 0 else time - observedAt
                observedAt = time
            }
        }
        return PlanarMatches(positions, disproved)
    }

    private class Patch(private val xs: IntArray, private val ys: IntArray, private val values: IntArray,
                        efficient: Boolean) {
        private val coarse = if (efficient) DoubleArray(45 * 45) else null
        private val verified = if (efficient) IntArray(32) else null
        private val exact = if (efficient) DoubleArray(32) else null

        fun scoreAt(viewport: Bounds, dx: Int, dy: Int, read: (Int, Int) -> Int, work: PatchWork? = null,
                    stride: Int = 1): Double {
            val left = ceil(viewport.left).toInt()
            val top = ceil(viewport.top).toInt()
            val right = floor(viewport.right).toInt()
            val bottom = floor(viewport.bottom).toInt()
            var error = 0
            var visible = 0
            var i = 0
            while (i < values.size) {
                val x = xs[i] + dx
                val y = ys[i] + dy
                if (x in left until right && y in top until bottom) {
                    error += abs(read(x, y) - values[i])
                    visible++
                }
                i += stride
            }
            if (work != null) {
                work.candidates[work.level]++
                work.samples[work.level] += visible.toLong()
            }
            return if (visible * 5 < ((values.size + stride - 1) / stride) * 2)
                Double.POSITIVE_INFINITY else error / (visible * 255.0)
        }

        fun search(viewport: Bounds, expected: Translation, radius: Int, work: PatchWork?,
                   read: (Int, Int) -> Int): PatchPosition? {
            val centerX = expected.x.roundToInt()
            val centerY = expected.y.roundToInt()
            var bestX = centerX
            var bestY = centerY
            var best = scoreAt(viewport, bestX, bestY, read, work)
            if (best > .014) {
                val diameter = 2 * radius + 1
                val coarseScores = coarse
                if (coarseScores != null && verified != null && exact != null && radius > 4) {
                    val total = diameter * diameter
                    for (index in 0 until total) {
                        coarseScores[index] = scoreAt(viewport, centerX + index % diameter - radius,
                            centerY + index / diameter - radius, read, work, stride = 5)
                    }
                    var count = 0
                    for (round in verified.indices) {
                        var candidate = -1
                        var lowest = Double.POSITIVE_INFINITY
                        for (index in 0 until total) {
                            if (coarseScores[index] < lowest) {
                                lowest = coarseScores[index]
                                candidate = index
                            }
                        }
                        if (candidate < 0 || lowest > .30) break
                        coarseScores[candidate] = Double.POSITIVE_INFINITY
                        val x = centerX + candidate % diameter - radius
                        val y = centerY + candidate / diameter - radius
                        val score = scoreAt(viewport, x, y, read, work)
                        verified[count] = candidate
                        exact[count++] = score
                        if (score < best) {
                            best = score
                            bestX = x
                            bestY = y
                        }
                    }
                    if (best > .21) return null
                    for (index in 0 until count) {
                        val candidate = verified[index]
                        val x = centerX + candidate % diameter - radius
                        val y = centerY + candidate / diameter - radius
                        if (maxOf(abs(x - bestX), abs(y - bestY)) > 3 && exact[index] < best + .032) return null
                    }
                } else {
                    val scores = DoubleArray(diameter * diameter)
                    if (work != null) work.scoreBufferBytes += scores.size.toLong() * Double.SIZE_BYTES
                    for (y in -radius..radius) for (x in -radius..radius) {
                        val score = scoreAt(viewport, centerX + x, centerY + y, read, work)
                        scores[(y + radius) * diameter + x + radius] = score
                        if (score < best) {
                            best = score
                            bestX = centerX + x
                            bestY = centerY + y
                        }
                    }
                    if (best > .21) return null
                    for (y in -radius..radius) for (x in -radius..radius) {
                        if (maxOf(abs(centerX + x - bestX), abs(centerY + y - bestY)) > 3 &&
                            scores[(y + radius) * diameter + x + radius] < best + .026) return null
                    }
                }
            }
            fun refine(left: Double, right: Double): Double {
                val curvature = left + right - 2 * best
                return if (curvature.isFinite() && curvature > 0.0)
                    ((left - right) / (2 * curvature)).coerceIn(-.5, .5) else 0.0
            }
            val x = refine(scoreAt(viewport, bestX - 1, bestY, read, work), scoreAt(viewport, bestX + 1, bestY, read, work))
            val y = refine(scoreAt(viewport, bestX, bestY - 1, read, work), scoreAt(viewport, bestX, bestY + 1, read, work))
            return PatchPosition(Translation(bestX + x, bestY + y), best)
        }

        companion object {
            fun create(box: Bounds, count: Int, efficient: Boolean, work: PatchWork?, read: (Int, Int) -> Int): Patch? {
                val ink = ArrayList<Int>()
                val paper = ArrayList<Int>()
                for (y in ceil(box.top).toInt() until floor(box.bottom).toInt()) {
                    for (x in ceil(box.left).toInt() until floor(box.right).toInt() step 3) {
                        val value = read(x, y)
                        if (work != null) work.initializedSamples++
                        if (value < 95) ink.add((y shl 16) or x)
                        if (value > 190) paper.add((y shl 16) or x)
                    }
                }
                if (ink.size < 24 || paper.size < 24) return null
                val size = minOf(count / 2, ink.size, paper.size)
                val xs = IntArray(2 * size)
                val ys = IntArray(2 * size)
                val values = IntArray(2 * size)
                for (i in values.indices) {
                    val points = if (i < size) ink else paper
                    val point = points[(i % size) * points.size / size]
                    xs[i] = point and 0xffff
                    ys[i] = point ushr 16
                    values[i] = read(xs[i], ys[i])
                }
                val patch = Patch(xs, ys, values, efficient)
                // Reject line-like and periodic templates before accepting even a perfect peak.
                for (offset in 4..9) {
                    if (patch.scoreAt(box, offset, 0, read) < .022 ||
                        patch.scoreAt(box, 0, offset, read) < .022) return null
                }
                return patch
            }
        }
    }
}

internal fun medianTranslation(vectors: List<Translation>): Translation? {
    if (vectors.isEmpty()) return null
    fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
    }
    return Translation(median(vectors.map { it.x }), median(vectors.map { it.y }))
}
