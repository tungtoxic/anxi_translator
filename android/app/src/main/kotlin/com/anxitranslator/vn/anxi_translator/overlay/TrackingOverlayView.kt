package com.anxitranslator.vn.anxi_translator.overlay

import android.content.Context
import com.anxitranslator.vn.anxi_translator.translation.Product
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import com.anxitranslator.vn.anxi_translator.capture.Bounds
import com.anxitranslator.vn.anxi_translator.capture.FixtureProbe
import com.anxitranslator.vn.anxi_translator.tracking.FastMotionStatus
import com.anxitranslator.vn.anxi_translator.tracking.FastMotionUpdate
import com.anxitranslator.vn.anxi_translator.tracking.TrackingDraw
import com.anxitranslator.vn.anxi_translator.tracking.TrackingRenderMode
import com.anxitranslator.vn.anxi_translator.tracking.TrackingResult
import com.anxitranslator.vn.anxi_translator.tracking.Translation
import com.anxitranslator.vn.anxi_translator.tracking.fusePlanarMotion
import com.anxitranslator.vn.anxi_translator.tracking.fuseVerticalMotion
import com.anxitranslator.vn.anxi_translator.tracking.overlap
import kotlin.math.floor

internal class TrackingOverlayView(context: Context, private val window: Bounds) : View(context) {
    private val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF5CF.toInt() }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF14352B.toInt()
        textSize = 16 * resources.displayMetrics.density
    }
    private val marker = Paint().apply { color = FixtureProbe.OVERLAY_RGB }
    private val layouts = mutableMapOf<Pair<String, Int>, StaticLayout>()
    private var frame: TrackingResult? = null
    private var roi: Bounds? = null
    private var callback: ((TrackingDraw) -> Unit)? = null
    private var firstForResult = false
    private var heldOffset = 0.0
    private var fast: FastMotionUpdate? = null

    fun submit(result: TrackingResult, roi: Bounds?, drawn: ((TrackingDraw) -> Unit)?) {
        reportUndrawn()
        callback = drawn
        if(layouts.size>128) layouts.clear()
        this.roi = roi
        frame = result
        if (fast?.frame?.key != result.fastAnchor?.key) fast = null
        result.latestFast?.let(::updateMotion)
        firstForResult = true
        invalidate()
    }

    fun updateMotion(update: FastMotionUpdate) {
        val result = frame ?: return
        val motion = update.frame
        if ((if (motion.vector == null) result.renderMode != TrackingRenderMode.DUAL
            else if (motion.vector.interFrame) result.renderMode != TrackingRenderMode.DUAL_2D_RECOVERY
            else result.renderMode != TrackingRenderMode.DUAL_2D) || motion.key.session != result.session ||
            motion.key.generation != result.generation || motion.key.revision != result.revision) return
        val previous = fast?.frame
        if (previous != null && motion.frameId <= previous.frameId) return
        fast = update
        if (motion.vector == null && previous?.status == FastMotionStatus.MATCHED && motion.status == FastMotionStatus.MATCHED &&
            previous.key == motion.key && previous.epoch == motion.epoch && previous.cumulative == motion.cumulative &&
            previous.speed == 0.0 && motion.speed == 0.0) return
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val result = frame ?: return
        val now = SystemClock.elapsedRealtimeNanos()
        val mode = result.renderMode
        val refreshHz = display?.refreshRate?.takeIf { it in 24f..240f } ?: 60f
        val refreshPeriod = (1_000_000_000.0 / refreshHz).toLong()
        val fused = if (mode == TrackingRenderMode.DUAL) fuseVerticalMotion(result.fastAnchor,
            fast?.frame, now, result.motion, result.movingIds, fast?.jumpFrameId ?: 0L, result.frameId) else null
        val motion = fused?.prediction ?: result.motion
        val planar = if (mode.isPlanar) {
            val fusion = fusePlanarMotion(result.fastAnchor, fast?.frame, result.geometry,
                result.frameId, now, refreshPeriod, result.movingIds)
            if (fusion.supported.isEmpty()) result.vectorFallback?.applyTo(fusion, now, refreshPeriod) ?: fusion
            else fusion
        } else null
        if (firstForResult) heldOffset = motion.offsetAt(now, refreshPeriod)
        val shift = when (mode) {
            TrackingRenderMode.HOLD -> 0.0
            TrackingRenderMode.PREDICT -> heldOffset
            TrackingRenderMode.VSYNC -> motion.offsetAt(now, refreshPeriod)
            TrackingRenderMode.DUAL -> motion.offsetAt(now, refreshPeriod)
            TrackingRenderMode.DUAL_2D, TrackingRenderMode.DUAL_2D_RECOVERY -> planar?.extrapolated?.y ?: 0.0
            TrackingRenderMode.GEOMETRIC_ZOOM -> 0.0
        }
        val observedY = planar?.observed?.y ?: fused?.observed ?: 0.0
        val appliedShift = planar?.shift ?: Translation(0.0, shift + observedY)
        val supported = planar?.supported ?: motion.supportedIds
        val clip = result.geometry.screen.overlap(window)?.let { safe ->
            roi?.let { safe.overlap(it) } ?: safe.takeIf { roi == null }
        }
        val shown = mutableSetOf<String>()
        val shifted = mutableSetOf<String>()
        var overflow = false
        if (clip != null) {
            canvas.save()
            canvas.translate(-window.left.toFloat(), -window.top.toFloat())
            for (block in result.blocks) {
                val raw = block.screen ?: continue
                if (fused?.hideMoving == true && !block.anchor.fixed) continue
                if (block.anchor.id in planar?.hidden.orEmpty()) continue
                val moves = !block.anchor.fixed && appliedShift != Translation.ZERO && block.anchor.id in supported
                val bounds = if (moves) appliedShift.apply(raw) else raw
                val viewport = if (block.anchor.fixed) clip else clip.overlap(result.geometry.body) ?: continue
                val visible = bounds.overlap(viewport) ?: continue
                val scale = if (!block.anchor.fixed) result.geometricScale?.toFloat() ?: 1f else 1f
                val layoutBounds = if (mode == TrackingRenderMode.GEOMETRIC_ZOOM) block.anchor.screen else bounds
                val padding = 6f * resources.displayMetrics.density
                val usableWidth = floor(layoutBounds.width - 2 * padding).toInt().coerceAtLeast(1)
                val layout = layouts.getOrPut(block.anchor.id to usableWidth) {
                    StaticLayout.Builder.obtain(block.anchor.translation, 0, block.anchor.translation.length,
                        text, usableWidth).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setIncludePad(false).build()
                }
                val fitted = if (Product.active && layout.height > layoutBounds.height) {
                    val small = TextPaint(text).apply { textSize *= 0.8f }
                    StaticLayout.Builder.obtain(block.anchor.translation, 0, block.anchor.translation.length, small, usableWidth)
                        .setIncludePad(false).build().takeIf { it.height <= layoutBounds.height } ?: run { overflow = true; null }
                } else layout
                if (fitted == null) continue
                canvas.save()
                canvas.clipRect(visible.left.toFloat(), visible.top.toFloat(), visible.right.toFloat(), visible.bottom.toFloat())
                canvas.drawRect(bounds.left.toFloat(), bounds.top.toFloat(),
                    bounds.right.toFloat(), bounds.bottom.toFloat(), background)
                if (block.anchor.fixed) {
                    canvas.drawRect(bounds.right.toFloat() - 34f, bounds.top.toFloat() + 4f,
                        bounds.right.toFloat() - 4f, bounds.top.toFloat() + 20f, marker)
                }
                canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
                if (scale != 1f) canvas.scale(scale, scale)
                canvas.translate(padding, ((layoutBounds.height - fitted.height) / 2).toFloat().coerceAtLeast(0f))
                fitted.draw(canvas)
                canvas.restore()
                shown.add(block.anchor.id)
                if (moves) shifted.add(block.anchor.id)
            }
            canvas.restore()
        }
        if (overflow && Product.active) Product.inlineOverflow = true
        callback?.invoke(TrackingDraw(shown, now, appliedShift.y, firstForResult, shifted, mode,
            if (planar != null) fast?.frame else fused?.fast, observedY, shift, planar?.reason ?: fused?.reason.orEmpty(),
            appliedShift.x, planar?.observed?.x ?: 0.0, planar?.extrapolated?.x ?: 0.0,
            result.blocks.map { it.anchor.id }.toSet() - shown))
        firstForResult = false
        if (isAttachedToWindow && clip != null && (planar?.animate == true ||
            (mode == TrackingRenderMode.VSYNC || mode == TrackingRenderMode.DUAL) && motion.canAdvance(now, refreshPeriod))) {
            postInvalidateOnAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        reportUndrawn()
        callback = null
        frame = null
        fast = null
        super.onDetachedFromWindow()
    }

    private fun reportUndrawn() {
        val previous = frame ?: return
        if (firstForResult) callback?.invoke(TrackingDraw(emptySet(), 0, mode = previous.renderMode))
    }
}
