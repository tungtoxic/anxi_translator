package com.anxitranslator.vn.anxi_translator.tracking

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Estimates one moving layer from sparse local correspondences. The bounded search operates
 * on owned contiguous CV pixels and does not retain a reference to the capture lease.
 */
internal class SparseInterFrameMotion(
    val key: MotionKey,
    private val geometry: TrackingGeometry,
    anchors: List<TrackAnchor>,
) {
    private val moving = anchors.filterNot { it.fixed }.associate { it.id to geometry.toCv(it.screen) }
    private var previous = ByteArray(0)
    private var lastTime = 0L
    private var lastFrame = 0L
    private var lastClock = false
    private var lastObservation: FastMotionFrame? = null
    private var speed = Translation.ZERO
    private var location = Translation.ZERO
    private var trajectory = Translation.ZERO
    private var epoch = 0L
    private val invalidated = mutableMapOf<String, Long>()
    private val scores = IntArray(25 * 25)
    val bufferBytes get() = previous.size + scores.size * Int.SIZE_BYTES

    private data class Vote(val id: String, val offset: Translation, val cost: Int)

    fun correct(blocks: List<TrackedBlock>) {
        val corrections = blocks.mapNotNull { block ->
            val base = moving[block.anchor.id] ?: return@mapNotNull null
            val cv = geometry.toCv(block.screen ?: return@mapNotNull null)
            if (block.confidence < .80) return@mapNotNull null
            Translation(cv.left - base.left, cv.top - base.top)
        }
        medianTranslation(corrections)?.let { location = it }
    }

    fun update(frame: GrayFrame, id: Long, image: Long, acquire: Long, profile: Boolean = false): FastMotionFrame {
        lastObservation?.let { if (id <= it.frameId) return it }
        val imageClock = image > 0 && acquire - image in -2_000_000L..150_000_000L
        val reference = if (imageClock) minOf(image, acquire) else acquire
        val dt = reference - lastTime
        val historyOk = previous.size == frame.data.size && lastClock == imageClock && dt in 8_000_000..100_000_000
        val votes = ArrayList<Vote>()
        val goodTexture = mutableSetOf<String>()
        val disproved = mutableMapOf<String, Int>()
        var evaluations = 0L
        if (historyOk) {
            val expected = (speed * (dt / 1e9)).bounded(10.0)
            val radius = if (dt >= 48_000_000L) 12 else 8
            val safe = geometry.bodyCv
            val left = maxOf(3, safe.left.toInt() + 4)
            val top = maxOf(3, safe.top.toInt() + 4)
            val right = minOf(frame.width - 3, safe.right.toInt() - 4)
            val bottom = minOf(frame.height - 3, safe.bottom.toInt() - 4)
            for ((name, bounds) in moving) {
                val box = location.apply(bounds)
                val x0 = maxOf(box.left.toInt(), left)
                val y0 = maxOf(box.top.toInt(), top)
                val x1 = minOf(box.right.toInt(), right)
                val y1 = minOf(box.bottom.toInt(), bottom)
                if (x1 - x0 < 19 || y1 - y0 < 19) continue
                for (tile in 0..3) {
                    val xa = x0 + (x1 - x0) * (tile % 2) / 2
                    val xb = x0 + (x1 - x0) * (tile % 2 + 1) / 2
                    val ya = y0 + (y1 - y0) * (tile / 2) / 2
                    val yb = y0 + (y1 - y0) * (tile / 2 + 1) / 2
                    var xBest = xa
                    var yBest = ya
                    var strength = 72
                    for (y in ya until yb step 3) for (x in xa until xb step 4) {
                        val i = y * frame.width + x
                        val horizontal = abs(byte(previous, i - 2) - byte(previous, i + 2))
                        val vertical = abs(byte(previous, i - 2 * frame.width) - byte(previous, i + 2 * frame.width))
                        val texture = minOf(vertical, horizontal) + (vertical + horizontal) / 4
                        if (texture > strength) {
                            strength = texture
                            xBest = x
                            yBest = y
                        }
                    }
                    if (strength <= 72) continue
                    goodTexture.add(name)
                    if (patchCost(frame, xBest, yBest, xBest, yBest) > 810) {
                        disproved[name] = 1 + (disproved[name] ?: 0)
                    }
                    val centerX = expected.x.roundToInt()
                    val centerY = expected.y.roundToInt()
                    val diameter = 2 * radius + 1
                    var bestScore = Int.MAX_VALUE
                    var dxBest = 0
                    var dyBest = 0
                    for (j in 0 until diameter * diameter) {
                        val dx = centerX + j % diameter - radius
                        val dy = centerY + j / diameter - radius
                        val x = xBest + dx
                        val y = yBest + dy
                        val score = if (x in left until right && y in top until bottom) {
                            evaluations++
                            patchCost(frame, xBest, yBest, x, y)
                        } else Int.MAX_VALUE
                        scores[j] = score
                        if (score < bestScore) {
                            bestScore = score
                            dxBest = dx
                            dyBest = dy
                        }
                    }
                    if (bestScore > 380) continue
                    val ambiguous = (0 until diameter * diameter).any { j ->
                        scores[j] < bestScore + 62 &&
                            maxOf(abs(centerX + j % diameter - radius - dxBest),
                                abs(centerY + j / diameter - radius - dyBest)) > 2
                    }
                    if (!ambiguous) votes.add(Vote(name, Translation(dxBest.toDouble(), dyBest.toDouble()), bestScore))
                }
            }
        }
        val pivot = medianTranslation(votes.map { it.offset })
        val inliers = if (pivot == null) emptyList() else votes.filter { (it.offset - pivot).length <= 2.0 }
        val supported = inliers.mapTo(mutableSetOf()) { it.id }
        for ((name, count) in disproved) {
            if (count >= 2 && name !in supported) invalidated[name] = id
        }
        val valid = inliers.size >= 2 && inliers.size * 2 > votes.size
        val displacement = if (valid) checkNotNull(medianTranslation(inliers.map { it.offset })) else Translation.ZERO
        val status = when {
            lastTime == 0L -> FastMotionStatus.WARMUP
            !historyOk -> FastMotionStatus.GAP
            valid -> FastMotionStatus.MATCHED
            goodTexture.isEmpty() -> FastMotionStatus.LOW_TEXTURE
            else -> FastMotionStatus.AMBIGUOUS
        }
        if (valid) {
            trajectory += displacement
            location += displacement
            speed = displacement * (1e9 / dt)
        } else {
            speed = Translation.ZERO
            if (status != FastMotionStatus.WARMUP) epoch++
        }
        val screenStep = geometry.screenTranslation(displacement)
        val cumulative = geometry.screenTranslation(trajectory)
        val velocity = geometry.screenTranslation(speed)
        val cost = if (valid) inliers.map { it.cost }.average() else 9.0 * 255
        val positions = if (valid) supported.associateWith { PatchPosition(trajectory, cost / (9.0 * 255)) }
            else emptyMap()
        val hints = if (valid) moving.keys.associateWith { PatchPosition(location, 0.0) } else emptyMap()
        val observation = VectorObservation(positions, screenStep, cumulative, velocity,
            supported, invalidated.toMap(), hints, interFrame = true)
        if (previous.size != frame.data.size) previous = ByteArray(frame.data.size)
        frame.data.copyInto(previous)
        val drops = if (lastFrame == 0L) 0L else (id - lastFrame - 1).coerceAtLeast(0)
        lastFrame = id
        lastTime = reference
        lastClock = imageClock
        if (profile) {
            android.os.Trace.setCounter("Anxi F fast candidates", evaluations)
            android.os.Trace.setCounter("Anxi F fast samples", evaluations * 9)
        }
        return FastMotionFrame(key, epoch, id, reference, acquire, imageClock, screenStep.y, cumulative.y,
            velocity.y, 1.0 - cost / (9 * 255), status, dt, drops, observation).also { lastObservation = it }
    }

    private fun patchCost(frame: GrayFrame, oldX: Int, oldY: Int, x: Int, y: Int): Int {
        val old = oldY * frame.width + oldX
        val current = y * frame.width + x
        var cost = 0
        for (dy in -2..2 step 2) for (dx in -2..2 step 2) {
            val offset = dy * frame.width + dx
            cost += abs(byte(previous, old + offset) - byte(frame.data, current + offset))
        }
        return cost
    }

    private fun byte(data: ByteArray, index: Int) = data[index].toInt() and 255
}
