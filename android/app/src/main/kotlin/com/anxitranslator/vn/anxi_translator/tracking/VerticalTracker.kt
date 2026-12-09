package com.anxitranslator.vn.anxi_translator.tracking

import com.anxitranslator.vn.anxi_translator.capture.Bounds
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

internal enum class TrackState { UNINITIALIZED, TRACKING, REACQUIRING, LOST }

internal data class TrackAnchor(
    val id: String,
    val translation: String,
    val screen: Bounds,
    val fixed: Boolean,
)

internal data class GrayFrame(val width: Int, val height: Int, val data: ByteArray) {
    operator fun get(x: Int, y: Int) = data[y * width + x].toInt() and 255

    companion object { const val STEP = 2 }
}

internal data class TrackedBlock(
    val anchor: TrackAnchor,
    val state: TrackState,
    val screen: Bounds?,
    val confidence: Double,
)

internal fun Bounds.overlap(other: Bounds): Bounds? = Bounds(
    maxOf(left, other.left), maxOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom),
).takeIf { it.width > 0 && it.height > 0 }

/** Fixed reference patches avoid accumulating error on each update. */
internal class VerticalTracker(private val map: TrackingGeometry, anchors: List<TrackAnchor>) {
    private val tracks = anchors.map { Track(it, map.toCv(it.screen)) }

    fun update(frame: GrayFrame, timestamp: Long): List<TrackedBlock> = tracks.map { track ->
        val viewport = if (track.anchor.fixed) map.fixedCv else map.bodyCv
        if (track.patch == null) {
            track.patch = Patch.create(frame, track.bounds, viewport)
            if (track.patch == null) return@map TrackedBlock(track.anchor, TrackState.UNINITIALIZED, null, 0.0)
        }
        val patch = checkNotNull(track.patch)
        val previous = track.y
        val predicted = previous + track.dy
        val minY = ceil(viewport.top - track.bounds.bottom + 1).toInt()
        val maxY = floor(viewport.bottom - track.bounds.top - 1).toInt()
        val local = track.state == TrackState.TRACKING || track.state == TrackState.UNINITIALIZED
        val from = when {
            track.anchor.fixed -> -2
            local -> maxOf(minY, predicted - 44)
            else -> minY
        }
        val to = when {
            track.anchor.fixed -> 2
            local -> minOf(maxY, predicted + 44)
            else -> maxY
        }
        val match = patch.find(frame, viewport, from, to, predicted)
        if (match == null) {
            if (track.missedAt == 0L) track.missedAt = timestamp
            track.state = if (timestamp - track.missedAt < 1_000_000_000L)
                TrackState.REACQUIRING else TrackState.LOST
            return@map TrackedBlock(track.anchor, track.state, null, 0.0)
        }

        track.state = TrackState.TRACKING
        track.missedAt = 0
        track.y = match.y
        track.dy = if (local) (track.y - previous).coerceIn(-32, 32) else 0
        val b = track.bounds
        val moved = Bounds(b.left, b.top + track.y, b.right, b.bottom + track.y)
        TrackedBlock(track.anchor, track.state, map.toScreen(moved), 1.0 - match.score)
    }

    private class Track(val anchor: TrackAnchor, val bounds: Bounds) {
        var patch: Patch? = null
        var state = TrackState.UNINITIALIZED
        var y = 0
        var dy = 0
        var missedAt = 0L
    }

    private data class Sample(val x: Int, val y: Int, val value: Int)
    private data class Match(val y: Int, val score: Double)

    private class Patch(private val samples: List<Sample>) {
        fun find(frame: GrayFrame, viewport: Bounds, from: Int, to: Int, predicted: Int): Match? {
            if (from > to) return null
            val top = maxOf(0, ceil(viewport.top).toInt())
            val bottom = minOf(frame.height, floor(viewport.bottom).toInt())
            val scores = DoubleArray(to - from + 1) { Double.POSITIVE_INFINITY }
            var best = Match(predicted, Double.POSITIVE_INFINITY)
            for (dy in from..to) {
                var error = 0
                var visible = 0
                for (sample in samples) {
                    val y = sample.y + dy
                    if (y < top || y >= bottom) continue
                    error += abs(frame[sample.x, y] - sample.value)
                    visible++
                }
                if (visible < samples.size * 2 / 5) continue
                val score = error / (visible * 255.0)
                scores[dy - from] = score
                if (score < best.score || score == best.score && abs(dy - predicted) < abs(best.y - predicted)) {
                    best = Match(dy, score)
                }
            }
            if (best.score > .23) return null
            // Near-equal peaks at different lines cannot establish a stable identity.
            for (i in scores.indices) {
                if (abs(i + from - best.y) > 4 && scores[i] < best.score + .032) return null
            }
            return best
        }

        companion object {
            fun create(frame: GrayFrame, bounds: Bounds, viewport: Bounds): Patch? {
                val rect = bounds.overlap(viewport) ?: return null
                val left = maxOf(0, ceil(rect.left).toInt())
                val right = minOf(frame.width, floor(rect.right).toInt())
                val top = maxOf(0, ceil(rect.top).toInt())
                val bottom = minOf(frame.height, floor(rect.bottom).toInt())
                val ink = ArrayList<Sample>()
                val paper = ArrayList<Sample>()
                for (y in top until bottom) for (x in left until right step 2) {
                    val value = frame[x, y]
                    if (value < 95) ink.add(Sample(x, y, value))
                    if (value > 190) paper.add(Sample(x, y, value))
                }
                if (ink.size < 32 || paper.size < 32) return null
                val count = minOf(96, ink.size, paper.size)
                return Patch(List(count) { ink[it * ink.size / count] } +
                    List(count) { paper[it * paper.size / count] })
            }
        }
    }
}

internal class TrackingGeometry(
    private val capture: Bounds,
    val screen: Bounds,
    val body: Bounds,
) {
    private val cvScaleX = capture.width / screen.width / GrayFrame.STEP
    private val cvScaleY = capture.height / screen.height / GrayFrame.STEP

    val bodyCv = toCv(body)
    val fixedCv = toCv(Bounds(screen.left, screen.top, screen.right, body.top))

    fun screenTranslation(cv: Translation) = Translation(cv.x / cvScaleX, cv.y / cvScaleY)

    fun toCv(bounds: Bounds) = Bounds(
        capture.left / GrayFrame.STEP + (bounds.left - screen.left) * cvScaleX,
        capture.top / GrayFrame.STEP + (bounds.top - screen.top) * cvScaleY,
        capture.left / GrayFrame.STEP + (bounds.right - screen.left) * cvScaleX,
        capture.top / GrayFrame.STEP + (bounds.bottom - screen.top) * cvScaleY,
    )

    fun toScreen(bounds: Bounds) = Bounds(
        screen.left + (bounds.left - capture.left / GrayFrame.STEP) / cvScaleX,
        screen.top + (bounds.top - capture.top / GrayFrame.STEP) / cvScaleY,
        screen.left + (bounds.right - capture.left / GrayFrame.STEP) / cvScaleX,
        screen.top + (bounds.bottom - capture.top / GrayFrame.STEP) / cvScaleY,
    )
}
