package com.anxitranslator.vn.anxi_translator.tracking

import com.anxitranslator.vn.anxi_translator.capture.RgbaPlane

internal data class VectorObservation(
    val positions: Map<String, PatchPosition>,
    val measured: Translation,
    val cumulative: Translation,
    val velocity: Translation,
    val support: Set<String>,
    val invalidatedAt: Map<String, Long>,
)

internal class FastPlanarMotion(
    val key: MotionKey,
    private val geometry: TrackingGeometry,
    anchors: List<TrackAnchor>,
) {
    private val tracker = PlanarTracker(geometry, anchors, fast = true)
    private val accumulator = VectorAccumulator(key, geometry)
    val profileBytes = anchors.count { !it.fixed } * 64 * 3 * Int.SIZE_BYTES

    fun read(plane: RgbaPlane, id: Long, image: Long, acquire: Long): FastMotionFrame {
        val sample = tracker.match(plane.width / GrayFrame.STEP, plane.height / GrayFrame.STEP, acquire) { x, y ->
            plane.green(x * GrayFrame.STEP, y * GrayFrame.STEP)
        }
        return accumulator.observe(sample, id, image, acquire)
    }
}

internal class VectorAccumulator(private val key: MotionKey, private val geometry: TrackingGeometry) {
    private var last: FastMotionFrame? = null
    private val invalidatedAt = mutableMapOf<String, Long>()

    fun observe(sample: PlanarMatches, id: Long, image: Long, acquire: Long): FastMotionFrame {
        val previous = last
        if (previous != null && id <= previous.frameId) return previous
        val imageClock = image > 0 && acquire - image in -2_000_000L..150_000_000L
        val reference = if (imageClock) minOf(image, acquire) else acquire
        val interval = reference - (previous?.referenceNanos ?: reference)
        val shifts = sample.positions.mapNotNull { (id, position) ->
            previous?.vector?.positions?.get(id)?.let { id to geometry.screenTranslation(position.cv - it.cv) }
        }
        val pivot = medianTranslation(shifts.map { it.second })
        val support = if (pivot == null) emptySet() else shifts.filter { (_, shift) ->
            (shift - pivot).length <= 4
        }.mapTo(mutableSetOf()) { it.first }
        val status = when {
            previous == null -> FastMotionStatus.WARMUP
            imageClock != previous.imageClock || interval < 8_000_000L -> FastMotionStatus.CLOCK
            interval > 100_000_000L -> FastMotionStatus.GAP
            support.isEmpty() || support.size * 2 <= shifts.size -> FastMotionStatus.AMBIGUOUS
            checkNotNull(pivot).length > maxOf(45.0, interval * 950.0 / 1e9) -> FastMotionStatus.JUMP
            else -> FastMotionStatus.MATCHED
        }
        for (block in sample.disproved) invalidatedAt[block] = id
        if (status == FastMotionStatus.JUMP) for (block in support) invalidatedAt[block] = id
        val matched = status == FastMotionStatus.MATCHED
        val delta = if (matched && checkNotNull(pivot).length >= .55) pivot else Translation.ZERO
        val cumulative = medianTranslation(sample.positions.values.map { geometry.screenTranslation(it.cv) })
            ?: Translation.ZERO
        val velocity = if (matched) delta * (1e9 / interval) else Translation.ZERO
        val confidence = sample.positions.values.map { 1.0 - it.score }.average().takeIf(Double::isFinite) ?: 0.0
        val vector = VectorObservation(sample.positions, delta, cumulative, velocity, support, invalidatedAt.toMap())
        return FastMotionFrame(key, (previous?.epoch ?: 0L) + if (matched) 0 else 1, id, reference,
            acquire, imageClock, delta.y, cumulative.y, velocity.y, confidence, status, interval,
            if (previous == null) 0 else (id - previous.frameId - 1).coerceAtLeast(0), vector).also { last = it }
    }
}

internal data class VectorFusion(
    val observed: Translation = Translation.ZERO,
    val extrapolated: Translation = Translation.ZERO,
    val supported: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val reason: String,
    val animate: Boolean = false,
) {
    val shift get() = observed + extrapolated
}

internal fun fusePlanarMotion(
    anchor: FastMotionFrame?, latest: FastMotionFrame?, geometry: TrackingGeometry,
    preciseFrame: Long, now: Long, refreshPeriod: Long, eligible: Set<String>,
): VectorFusion {
    val current = latest?.vector
    val compatible = anchor != null && latest != null && latest.key == anchor.key && latest.frameId >= preciseFrame
    val hidden = if (compatible) current?.invalidatedAt.orEmpty().filterValues { it > preciseFrame }.keys
        else emptySet()
    if (!compatible || current == null || anchor.vector == null)
        return VectorFusion(hidden = hidden, reason = "NO_FAST_ANCHOR")
    if (now - latest.acquireNanos !in 0L..125_000_000L ||
        latest.referenceNanos - anchor.referenceNanos !in 0L..170_000_000L)
        return VectorFusion(hidden = hidden, reason = "FAST_STALE")
    if (latest.epoch != anchor.epoch || latest.status != FastMotionStatus.MATCHED)
        return VectorFusion(hidden = hidden, reason = "REBASE_${latest.status.name}")
    val offsets = eligible.intersect(current.support).minus(hidden).mapNotNull { id ->
        val start = anchor.vector.positions[id] ?: return@mapNotNull null
        val end = current.positions[id] ?: return@mapNotNull null
        id to geometry.screenTranslation(end.cv - start.cv)
    }
    val observed = medianTranslation(offsets.map { it.second })
        ?: return VectorFusion(hidden = hidden, reason = "NO_COMMON_SUPPORT")
    val supported = offsets.filter { (_, offset) -> (offset - observed).length <= 4 }
        .mapTo(mutableSetOf()) { it.first }
    if (supported.isEmpty()) return VectorFusion(hidden = hidden, reason = "INCONSISTENT_SUPPORT")
    val allowance = if (latest.imageClock) 2 * refreshPeriod else 0L
    val duration = (now - latest.referenceNanos + allowance).coerceIn(0L, 105_000_000L)
    val extrapolated = (current.velocity * (duration / 1e9)).bounded(36.0)
    return VectorFusion(observed, extrapolated, supported, hidden, "FAST_2D",
        current.velocity.length > 0 && duration < 105_000_000L && extrapolated.length < 36.0)
}
