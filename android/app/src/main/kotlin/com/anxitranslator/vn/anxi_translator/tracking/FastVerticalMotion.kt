package com.anxitranslator.vn.anxi_translator.tracking

import com.anxitranslator.vn.anxi_translator.capture.Bounds
import com.anxitranslator.vn.anxi_translator.capture.RgbaPlane
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A compact spatial signature. Each row has separate left and right text projections. */
internal class TextRowSampler(geometry: TrackingGeometry, text: Bounds, width: Int, height: Int) {
    private val region = geometry.toCv(geometry.body.overlap(text) ?: error("No moving text region"))
    private val top = (ceil(region.top).toInt() * GrayFrame.STEP).coerceIn(0, height - 1)
    private val bottom = (region.bottom * GrayFrame.STEP).toInt().coerceIn(top, height)
    private val xs = IntArray(COLUMNS * BANDS) { column ->
        // Leave the central gutter out of the fixture projection, as well as the side margins.
        val start = if (column < COLUMNS) .02 else .56
        val x = region.left + region.width * (start + .42 * ((column % COLUMNS + .5) / COLUMNS))
        (x * GrayFrame.STEP).roundToInt().coerceIn(0, width - 1)
    }

    val rows = (bottom - top) / GrayFrame.STEP
    val screenPixelsPerRow = geometry.toScreen(Bounds(0.0, 0.0, 1.0, 1.0)).height

    fun sample(plane: RgbaPlane, output: IntArray) {
        for (row in 0 until rows) {
            val y = top + row * GrayFrame.STEP
            var left = 0
            var right = 0
            for (i in 0 until COLUMNS) {
                left += (205 - plane.green(xs[i], y)).coerceAtLeast(0)
                right += (205 - plane.green(xs[i + COLUMNS], y)).coerceAtLeast(0)
            }
            output[row * BANDS] = left
            output[row * BANDS + 1] = right
        }
    }

    companion object {
        const val BANDS = 2
        private const val COLUMNS = 28
    }
}

internal enum class FastMotionStatus { WARMUP, MATCHED, CLOCK, GAP, LOW_TEXTURE, AMBIGUOUS, JUMP }

internal data class ProfileMatch(val status: FastMotionStatus, val rows: Double = 0.0, val confidence: Double = 0.0)

/** Cosine similarity over a fixed overlap. A second distant peak rejects periodic line spacing. */
internal class RowProjectionMatcher(private val rowCount: Int, private val bands: Int) {
    private val scores = DoubleArray(MAX_RADIUS * 2 + 1)

    fun match(previous: IntArray, current: IntArray, requestedRadius: Int): ProfileMatch {
        val radius = requestedRadius.coerceIn(1, MAX_RADIUS)
        if (rowCount <= radius * 2 + 8) return ProfileMatch(FastMotionStatus.LOW_TEXTURE)
        val start = radius * bands
        val end = (rowCount - radius) * bands
        var best = 0
        var peak = -1.0
        var hasInk = false
        for (shift in -radius..radius) {
            var cross = 0L
            var oldPower = 0L
            var newPower = 0L
            val offset = shift * bands
            for (i in start until end) {
                val old = previous[i]
                val new = current[i + offset]
                cross += old.toLong() * new
                oldPower += old.toLong() * old
                newPower += new.toLong() * new
            }
            hasInk = hasInk || (oldPower > 50_000 && newPower > 50_000)
            val score = if (oldPower == 0L || newPower == 0L) 0.0
                else cross / sqrt(oldPower.toDouble() * newPower)
            scores[shift + MAX_RADIUS] = score
            if (score > peak) {
                peak = score
                best = shift
            }
        }
        if (!hasInk) return ProfileMatch(FastMotionStatus.LOW_TEXTURE)
        if (peak < .59 || abs(best) == radius && peak < .90) return ProfileMatch(FastMotionStatus.JUMP, confidence = peak)
        var second = 0.0
        for (shift in -radius..radius) if (abs(shift - best) >= 4) {
            second = maxOf(second, scores[shift + MAX_RADIUS])
        }
        if (peak < .74 || peak - second < .045) return ProfileMatch(FastMotionStatus.AMBIGUOUS, confidence = peak)
        val finer = if (abs(best) < radius) {
            val left = scores[best - 1 + MAX_RADIUS]
            val right = scores[best + 1 + MAX_RADIUS]
            val curvature = 2 * (2 * peak - left - right)
            if (curvature > 1e-6) ((right - left) / curvature).coerceIn(-.5, .5) else 0.0
        } else 0.0
        return ProfileMatch(FastMotionStatus.MATCHED, best + finer, peak)
    }

    private companion object { const val MAX_RADIUS = 24 }
}

internal data class MotionKey(val session: String, val generation: Long, val revision: Long, val stream: Long = 0)

internal data class FastMotionFrame(
    val key: MotionKey,
    val epoch: Long,
    val frameId: Long,
    val referenceNanos: Long,
    val acquireNanos: Long,
    val imageClock: Boolean,
    val displacement: Double,
    val cumulative: Double,
    val speed: Double,
    val confidence: Double,
    val status: FastMotionStatus,
    val intervalNanos: Long,
    val droppedCaptures: Long,
    val vector: VectorObservation? = null,
)

/** All history stays on the projection thread. Only an immutable observation crosses threads. */
internal class FastMotionAccumulator(private val key: MotionKey, private val rowPixels: Double) {
    private var last: FastMotionFrame? = null

    fun observe(id: Long, image: Long, acquire: Long, match: (Int) -> ProfileMatch): FastMotionFrame {
        val imageClock = image > 0 && acquire - image in -2_000_000L..150_000_000L
        val reference = if (imageClock) minOf(image, acquire) else acquire
        val previous = last
        val interval = reference - (previous?.referenceNanos ?: reference)
        val observation = when {
            previous == null -> ProfileMatch(FastMotionStatus.WARMUP)
            imageClock != previous.imageClock || interval < 8_000_000L -> ProfileMatch(FastMotionStatus.CLOCK)
            interval > 100_000_000L -> ProfileMatch(FastMotionStatus.GAP)
            else -> match(ceil(interval * 720.0 / 1_000_000_000 / rowPixels).toInt() + 3)
        }
        val matched = observation.status == FastMotionStatus.MATCHED
        val measured = observation.rows * rowPixels
        val delta = if (matched && abs(measured) >= .8) measured else 0.0
        val epoch = (previous?.epoch ?: 0L) + if (matched) 0 else 1
        val cumulative = if (matched) (previous?.cumulative ?: 0.0) + delta else 0.0
        return FastMotionFrame(key, epoch, id, reference, acquire, imageClock, delta, cumulative,
            if (matched) delta * 1_000_000_000.0 / interval else 0.0,
            observation.confidence, observation.status, interval,
            if (previous == null) 0 else (id - previous.frameId - 1).coerceAtLeast(0)).also { last = it }
    }
}

internal data class FusedVerticalMotion(
    val observed: Double,
    val prediction: VerticalMotion,
    val fast: FastMotionFrame?,
    val reason: String,
    val hideMoving: Boolean = false,
)

internal data class FastMotionUpdate(
    val frame: FastMotionFrame,
    val jumpFrameId: Long,
    val costNanos: Long,
    val profileBytes: Int,
    val publishNanos: Long,
)

internal class FastCaptureMotion(
    val key: MotionKey,
    private val sampler: TextRowSampler,
) {
    private val matcher = RowProjectionMatcher(sampler.rows, TextRowSampler.BANDS)
    private val accumulator = FastMotionAccumulator(key, sampler.screenPixelsPerRow)
    private var before = IntArray(sampler.rows * TextRowSampler.BANDS)
    private var current = IntArray(before.size)
    var jumpFrameId = 0L
        private set
    val profileBytes = before.size * Int.SIZE_BYTES * 2

    fun read(pixels: RgbaPlane, frameId: Long, image: Long, acquire: Long): FastMotionFrame {
        sampler.sample(pixels, current)
        val observation = accumulator.observe(frameId, image, acquire) { radius ->
            matcher.match(before, current, radius)
        }
        if (observation.status == FastMotionStatus.JUMP) jumpFrameId = frameId
        val swap = before
        before = current
        current = swap
        return observation
    }
}

internal fun fuseVerticalMotion(
    anchor: FastMotionFrame?,
    latest: FastMotionFrame?,
    now: Long,
    fallback: VerticalMotion,
    supportedIds: Set<String>,
    jumpFrameId: Long,
    preciseFrameId: Long,
): FusedVerticalMotion {
    fun fallback(reason: String) = FusedVerticalMotion(0.0, fallback, latest, reason)
    if (jumpFrameId > preciseFrameId) {
        return FusedVerticalMotion(0.0, VerticalMotion(now, 0.0, false), latest, "PAGE_JUMP", true)
    }
    if (anchor == null || latest == null) return fallback("NO_FAST_ANCHOR")
    if (latest.key != anchor.key || latest.epoch != anchor.epoch || latest.frameId < anchor.frameId)
        return fallback("REBASE_REQUIRED")
    if (now - latest.acquireNanos !in 0L..125_000_000L ||
        latest.referenceNanos - anchor.referenceNanos !in 0L..170_000_000L) return fallback("FAST_STALE")
    if (latest.status != FastMotionStatus.MATCHED) return fallback(latest.status.name)
    val displacement = latest.cumulative - anchor.cumulative
    return FusedVerticalMotion(displacement,
        VerticalMotion(latest.referenceNanos, latest.speed, latest.imageClock, supportedIds), latest, "FAST")
}
