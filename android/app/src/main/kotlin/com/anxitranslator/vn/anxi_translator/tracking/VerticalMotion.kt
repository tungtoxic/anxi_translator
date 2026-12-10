package com.anxitranslator.vn.anxi_translator.tracking

import kotlin.math.abs

internal enum class TrackingRenderMode {
    HOLD, PREDICT, VSYNC, DUAL, DUAL_2D, DUAL_2D_RECOVERY, GEOMETRIC_ZOOM;

    val isPlanar get() = this == DUAL_2D || this == DUAL_2D_RECOVERY
    val usesOwnedFrames get() = this == DUAL_2D_RECOVERY || this == GEOMETRIC_ZOOM
}

internal data class VerticalMotion(
    val referenceNanos: Long,
    val pixelsPerSecond: Double,
    val useProducerAllowance: Boolean,
    val supportedIds: Set<String> = emptySet(),
) {
    fun offsetAt(drawNanos: Long, refreshPeriodNanos: Long): Double {
        val horizon = horizonAt(drawNanos, refreshPeriodNanos)
        return (pixelsPerSecond * horizon / 1_000_000_000.0).coerceIn(-MAX_OFFSET_PX, MAX_OFFSET_PX)
    }

    fun canAdvance(drawNanos: Long, refreshPeriodNanos: Long): Boolean =
        pixelsPerSecond != 0.0 && horizonAt(drawNanos, refreshPeriodNanos) < MAX_HORIZON_NS &&
            abs(offsetAt(drawNanos, refreshPeriodNanos)) < MAX_OFFSET_PX

    private fun horizonAt(now: Long, refreshPeriodNanos: Long): Long {
        // Allow for producer buffering in display periods, independently of the fixture.
        // This is a bounded prediction hypothesis, not a measured frame timestamp.
        val allowance = if (useProducerAllowance) 2 * refreshPeriodNanos else 0L
        return (now - referenceNanos + allowance).coerceIn(0L, MAX_HORIZON_NS)
    }

    companion object {
        private const val MAX_HORIZON_NS = 105_000_000L
        private const val MAX_OFFSET_PX = 36.0
    }
}

/** Uses consecutive pixel matches in screen coordinates. Fixed content never votes. */
internal class VerticalMotionEstimator {
    private var previous = emptyMap<String, Double>()
    private var previousNanos = 0L
    private var previousUsesImageClock = false
    private var velocity = 0.0

    fun estimate(blocks: List<TrackedBlock>, imageNanos: Long, acquireNanos: Long): VerticalMotion {
        val useImageClock = imageNanos > 0 && acquireNanos - imageNanos in -2_000_000L..150_000_000L
        val reference = if (useImageClock) minOf(imageNanos, acquireNanos) else acquireNanos
        val positions = blocks.mapNotNull { block ->
            val bounds = block.screen
            if (block.anchor.fixed || bounds == null || block.state != TrackState.TRACKING ||
                block.confidence < .80) null else block.anchor.id to bounds.top
        }.toMap()
        val interval = reference - previousNanos
        val shifts = if (useImageClock == previousUsesImageClock && previousNanos != 0L &&
            interval in 25_000_000L..135_000_000L) {
            positions.mapNotNull { (id, top) -> previous[id]?.let { id to (top - it) } }
        } else emptyList()
        previous = positions
        previousNanos = reference
        previousUsesImageClock = useImageClock

        val pivot = shifts.map { it.second }.sorted().let { sorted ->
            if (sorted.isEmpty()) 0.0 else (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
        }
        val inliers = shifts.filter { abs(it.second - pivot) <= 4.0 }
        val raw = if (inliers.size >= 2 && inliers.size * 2 > shifts.size && abs(pivot) > 2.0)
            (inliers.sumOf { it.second } / inliers.size) * 1_000_000_000.0 / interval else 0.0
        // A stop, inconsistent motion or change of direction drops the old velocity immediately.
        velocity = if (abs(raw) > 800.0 || velocity * raw < 0.0) 0.0 else raw
        val eligible = if (velocity == 0.0) emptySet() else inliers.mapTo(mutableSetOf()) { it.first }
        return VerticalMotion(reference, velocity, useImageClock, eligible)
    }
}

internal data class TrackingDraw(
    val shown: Set<String>,
    val timeNanos: Long,
    val shiftY: Double = 0.0,
    val firstForResult: Boolean = true,
    val shifted: Set<String> = emptySet(),
    val mode: TrackingRenderMode = TrackingRenderMode.HOLD,
    val fast: FastMotionFrame? = null,
    val observedY: Double = 0.0,
    val extrapolatedY: Double = 0.0,
    val fusionReason: String = "",
    val shiftX: Double = 0.0,
    val observedX: Double = 0.0,
    val extrapolatedX: Double = 0.0,
    val hidden: Set<String> = emptySet(),
)
