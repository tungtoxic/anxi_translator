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
    private var callback: ((Set<String>, Long) -> Unit)? = null

    fun submit(result: TrackingResult, roi: Bounds?, drawn: ((Set<String>, Long) -> Unit)?) {
        callback?.invoke(emptySet(), 0)
        callback = drawn
        this.roi = roi
        frame = result
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val result = frame ?: return
        val clip = result.geometry.screen.overlap(window)?.let { safe ->
            roi?.let { safe.overlap(it) } ?: safe.takeIf { roi == null }
        }
        val shown = mutableSetOf<String>()
        if (clip != null) {
            canvas.save()
            canvas.translate(-window.left.toFloat(), -window.top.toFloat())
            for (block in result.blocks) {
                val bounds = block.screen ?: continue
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
            }
            canvas.restore()
        }
        callback?.invoke(shown, SystemClock.elapsedRealtimeNanos())
        callback = null
    }

    override fun onDetachedFromWindow() {
        callback?.invoke(emptySet(), 0)
        callback = null
        super.onDetachedFromWindow()
    }
}
