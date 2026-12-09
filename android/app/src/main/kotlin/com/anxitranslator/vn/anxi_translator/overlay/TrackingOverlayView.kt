package com.anxitranslator.vn.anxi_translator.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import com.anxitranslator.vn.anxi_translator.capture.Bounds
import com.anxitranslator.vn.anxi_translator.capture.FixtureProbe
import com.anxitranslator.vn.anxi_translator.tracking.TrackingDraw
import com.anxitranslator.vn.anxi_translator.tracking.TrackingRenderMode
import com.anxitranslator.vn.anxi_translator.tracking.TrackingResult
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

    fun submit(result: TrackingResult, roi: Bounds?, drawn: ((TrackingDraw) -> Unit)?) {
        reportUndrawn()
        callback = drawn
        this.roi = roi
        frame = result
        firstForResult = true
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val result = frame ?: return
        val now = SystemClock.elapsedRealtimeNanos()
        val mode = result.renderMode
        val refreshHz = display?.refreshRate?.takeIf { it in 24f..240f } ?: 60f
        val refreshPeriod = (1_000_000_000.0 / refreshHz).toLong()
        val motion = result.motion
        if (firstForResult) heldOffset = motion.offsetAt(now, refreshPeriod)
        val shift = when (mode) {
            TrackingRenderMode.HOLD -> 0.0
            TrackingRenderMode.PREDICT -> heldOffset
            TrackingRenderMode.VSYNC -> motion.offsetAt(now, refreshPeriod)
        }
        val clip = result.geometry.screen.overlap(window)?.let { safe ->
            roi?.let { safe.overlap(it) } ?: safe.takeIf { roi == null }
        }
        val shown = mutableSetOf<String>()
        val shifted = mutableSetOf<String>()
        if (clip != null) {
            canvas.save()
            canvas.translate(-window.left.toFloat(), -window.top.toFloat())
            for (block in result.blocks) {
                val raw = block.screen ?: continue
                val moves = shift != 0.0 && block.anchor.id in motion.supportedIds
                val bounds = if (moves) raw.copy(top = raw.top + shift, bottom = raw.bottom + shift) else raw
                val viewport = if (block.anchor.fixed) clip else clip.overlap(result.geometry.body) ?: continue
                val visible = bounds.overlap(viewport) ?: continue
                val padding = 6f * resources.displayMetrics.density
                val usableWidth = floor(bounds.width - 2 * padding).toInt().coerceAtLeast(1)
                val layout = layouts.getOrPut(block.anchor.id to usableWidth) {
                    StaticLayout.Builder.obtain(block.anchor.translation, 0, block.anchor.translation.length,
                        text, usableWidth).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setIncludePad(false).build()
                }
                canvas.save()
                canvas.clipRect(visible.left.toFloat(), visible.top.toFloat(), visible.right.toFloat(), visible.bottom.toFloat())
                canvas.drawRect(bounds.left.toFloat(), bounds.top.toFloat(),
                    bounds.right.toFloat(), bounds.bottom.toFloat(), background)
                if (block.anchor.fixed) {
                    canvas.drawRect(bounds.right.toFloat() - 34f, bounds.top.toFloat() + 4f,
                        bounds.right.toFloat() - 4f, bounds.top.toFloat() + 20f, marker)
                }
                canvas.translate(bounds.left.toFloat() + padding, bounds.top.toFloat() +
                    ((bounds.height - layout.height) / 2).toFloat().coerceAtLeast(0f))
                layout.draw(canvas)
                canvas.restore()
                shown.add(block.anchor.id)
                if (moves) shifted.add(block.anchor.id)
            }
            canvas.restore()
        }
        callback?.invoke(TrackingDraw(shown, now, shift, firstForResult, shifted, mode))
        firstForResult = false
        if (mode == TrackingRenderMode.VSYNC && isAttachedToWindow && clip != null &&
            motion.canAdvance(now, refreshPeriod)) {
            postInvalidateOnAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        reportUndrawn()
        callback = null
        frame = null
        super.onDetachedFromWindow()
    }

    private fun reportUndrawn() {
        val previous = frame ?: return
        if (firstForResult) callback?.invoke(TrackingDraw(emptySet(), 0, mode = previous.renderMode))
    }
}
