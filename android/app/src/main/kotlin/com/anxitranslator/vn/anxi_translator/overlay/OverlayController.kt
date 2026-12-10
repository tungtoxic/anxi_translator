package com.anxitranslator.vn.anxi_translator.overlay

import com.anxitranslator.vn.anxi_translator.translation.Product
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.util.Log
import android.view.Display.DEFAULT_DISPLAY
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import com.anxitranslator.vn.anxi_translator.capture.Bounds
import com.anxitranslator.vn.anxi_translator.capture.CaptureSession
import com.anxitranslator.vn.anxi_translator.capture.EvidenceOverlay
import com.anxitranslator.vn.anxi_translator.tracking.TrackingResult
import com.anxitranslator.vn.anxi_translator.tracking.TrackingDraw
import com.anxitranslator.vn.anxi_translator.tracking.FastMotionUpdate

internal class OverlayController(
    service: Context,
    private val stop: () -> Unit,
    private val onChange: (OverlayController) -> Unit,
    private val onFailure: (RuntimeException) -> Unit,
) {
    private val display = checkNotNull(service.getSystemService(DisplayManager::class.java).getDisplay(DEFAULT_DISPLAY))
    private val context = service.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    private val manager = context.getSystemService(WindowManager::class.java)
    private var bubble: OverlayWindow? = null
    private var selector: OverlayWindow? = null
    private var inline: OverlayWindow? = null
    private var floating: OverlayWindow? = null
    private var bubblePosition: Point? = null
    private var mode = Display.NONE
    private var captureVisible = OverlaySession.captureVisible
    private var captureRevision = OverlaySession.captureRevision
    var roi: RectF? = null
        private set

    val bubbleVisible get() = bubble != null
    val selectorVisible get() = selector != null
    val inlineAlpha get() = inline?.params?.alpha ?: 0f
    val floatingVisible get() = floating != null

    fun start() {
        if (captureVisible != false) showBubble()
        onChange(this)
    }

    fun applyCaptureGate(visible: Boolean?, revision: Long) {
        val revisionChanged = captureVisible != null && revision != captureRevision
        val wasVisible = captureVisible
        captureVisible = visible
        captureRevision = revision
        if (revisionChanged) roi = null
        if (wasVisible != visible || revisionChanged) {
            remove(selector)
            selector = null
            removeDisplay()
            removeBubble()
            if (visible != false) {
                showBubble()
                showDisplay()
            }
        }
        onChange(this)
    }

    fun showTracking(result: TrackingResult?, drawn: ((TrackingDraw) -> Unit)?): Boolean {
        val current = inline?.view as? TrackingOverlayView
        if (result == null) {
            if (current != null || Product.active && floating != null) {
                removeDisplay()
                onChange(this)
            }
            return false
        }
        if (captureVisible != true || captureRevision != result.revision || selectorVisible) return false
        if (Product.active && Product.options.display=="FLOATING") {
            if (result.blocks.isEmpty() && floating==null) return false
            if (floating==null) { removeDisplay(); showFloating(); if(bubbleVisible) showBubble(); onChange(this) }
            val panel=floating?.view as? FloatingPreviewView ?: return false
            val text=result.blocks.filter { it.screen!=null }.joinToString("\n\n") { it.anchor.translation }
            if(panel.translation.text.toString()!=text) panel.translation.text=text
            return true
        }
        if (Product.active && result.blocks.isEmpty() && current==null) return false
        val area = safeArea()
        val bounds = Bounds(area.left.toDouble(), area.top.toDouble(), area.right.toDouble(), area.bottom.toDouble())
        val view = current ?: TrackingOverlayView(context, bounds).also {
            removeDisplay()
            mode = Display.NONE
            inline = add(it, "Tracking", area.left, area.top, area.width(), area.height(),
                passThrough = true, alpha = inlineOpacity())
            if (bubbleVisible) showBubble()
            onChange(this)
        }
        val region = roi?.takeIf { !Product.active || Product.options.mode=="REGION" }?.let {
            bounds.project(Bounds(it.left.toDouble(), it.top.toDouble(), it.right.toDouble(), it.bottom.toDouble()))
        }
        view.submit(result, region, drawn)
        return true
    }

    private fun inlineOpacity() = minOf(0.62f, OverlaySession.state.maxAlpha * 0.95f)

    fun updateTrackingMotion(update: FastMotionUpdate) {
        if (captureVisible == true && captureRevision == update.frame.key.revision) {
            (inline?.view as? TrackingOverlayView)?.updateMotion(update)
        }
    }

    fun toggleInline() = setDisplay(if (mode == Display.INLINE) Display.NONE else Display.INLINE)

    fun toggleFloating() = setDisplay(if (mode == Display.FLOATING) Display.NONE else Display.FLOATING)

    private fun setDisplay(display: Display) {
        if (selectorVisible || captureVisible == false) throw OverlayFailure("INVALID_STATE")
        removeDisplay()
        mode = display
        showDisplay()
        onChange(this)
    }

    fun selectRegion() {
        if (captureVisible == false) throw OverlayFailure("INVALID_STATE")
        if (selectorVisible) return
        val area = safeArea()
        if(Product.active) Product.epoch.incrementAndGet()
        val view = RegionSelectorView(context) { selected ->
            windowAction {
                remove(selector)
                selector = null
                if (selected != null) roi = selected
                if(Product.active) Product.epoch.incrementAndGet()
                showBubble()
                showDisplay()
                onChange(this)
            }
        }
        removeDisplay()
        removeBubble()
        selector = add(view, "Selector", area.left, area.top, area.width(), area.height())
        onChange(this)
    }

    fun onGeometryChanged() {
        remove(selector)
        selector = null
        removeDisplay()
        removeBubble()
        roi = null
        mode = Display.NONE
        bubblePosition = null
        start()
    }

    fun close() {
        remove(selector)
        selector = null
        removeDisplay()
        removeBubble()
        mode = Display.NONE
        roi = null
        onChange(this)
    }

    private fun showBubble(expanded: Boolean = false) {
        val area = safeArea()
        val width = context.dp(if (expanded) 184 else 56).coerceAtMost(area.width())
        val evidenceAction = if (!Product.active && captureVisible == true) ({ CaptureSession.export() }) else null
        val expandedHeight = if(Product.active) 392 else if (evidenceAction != null) 296 else 248
        val height = context.dp(if (expanded) expandedHeight else 56).coerceAtMost(area.height())
        val position = bubblePosition ?: Point(area.right - width - context.dp(12), area.top + context.dp(40))
        val view = BubbleView(context, expanded, onMenu = { windowAction { showBubble(!expanded) } },
            onSelect = { windowAction { selectRegion() } },
            onInline = { windowAction { if(Product.active) {
                    Product.status = "Đang chờ khung hình để dịch"
                    Product.trigger.incrementAndGet()
                    showBubble(expanded = true)
                } else {
                    showBubble()
                    toggleInline()
                } } },
            onFloating = { windowAction { showBubble(); if(Product.active) {
                Product.save(context,mapOf("display" to if(Product.options.display=="INLINE") "FLOATING" else "INLINE"))
                removeDisplay()
            } else toggleFloating() } },
            onStop = stop, onEvidence = evidenceAction)
        removeBubble()
        val window = add(view, "Bubble", position.x, position.y, width, height)
        bubble = window
        attachDrag(view.grip) { dx, dy ->
            windowAction {
                move(window, window.params.x + dx, window.params.y + dy)
                bubblePosition = Point(window.params.x, window.params.y)
            }
        }
    }

    private fun removeBubble() {
        remove(bubble)
        bubble = null
    }

    private fun showDisplay() {
        when (mode) {
            Display.NONE -> Unit
            Display.INLINE -> showInline()
            Display.FLOATING -> showFloating()
        }
    }

    private fun showInline() {
        val area = safeArea()
        val region = roi ?: RectF(0.1f, 0.30f, 0.9f, 0.70f)
        val width = (area.width() * region.width()).toInt().coerceAtLeast(1)
        val height = (area.height() * region.height()).toInt().coerceAtLeast(1)
        val alpha = inlineOpacity()
        // Only this window is pass-through. Adding a second pass-through window
        // would require budgeting 1 - product(1 - alpha) across the overlap.
        val window = add(InlinePreviewView(context, captureVisible == true), "Inline",
            area.left + (area.width() * region.left).toInt(),
            area.top + (area.height() * region.top).toInt(),
            width, height, passThrough = true, alpha = alpha)
        inline = window
        if (captureVisible == true) {
            val params = window.params
            OverlaySession.evidenceOverlay = EvidenceOverlay(
                SystemClock.elapsedRealtimeNanos(), captureRevision,
                Bounds(params.x.toDouble(), params.y.toDouble(),
                    (params.x + params.width).toDouble(), (params.y + params.height).toDouble()),
                roi?.let { Bounds(it.left.toDouble(), it.top.toDouble(), it.right.toDouble(), it.bottom.toDouble()) },
                alpha,
            )
        }
        // Keep the bounded controls above the static preview.
        if (bubbleVisible) showBubble()
    }

    private fun showFloating() {
        val area = safeArea()
        var expandedHeight = context.dp(250).coerceAtMost(area.height())
        val collapsedHeight = context.dp(48).coerceAtMost(area.height())
        val panel = FloatingPreviewView(context, onClose = { windowAction { if(Product.active) Product.save(context,mapOf("display" to "INLINE")); setDisplay(Display.NONE) } })
        val window = add(panel, "Floating", area.left + context.dp(12), area.bottom - expandedHeight - context.dp(12),
            context.dp(280).coerceAtMost(area.width()), expandedHeight)
        floating = window
        attachDrag(panel.grip) { dx, dy ->
            windowAction { move(window, window.params.x + dx, window.params.y + dy) }
        }
        attachDrag(panel.resizeHandle) { dx, dy ->
            windowAction {
                val available = safeArea()
                val maxWidth = (available.right - window.params.x).coerceAtLeast(1)
                val maxHeight = (available.bottom - window.params.y).coerceAtLeast(1)
                window.params.width = (window.params.width + dx).coerceIn(context.dp(210).coerceAtMost(maxWidth), maxWidth)
                expandedHeight = (expandedHeight + dy).coerceIn(context.dp(156).coerceAtMost(maxHeight), maxHeight)
                window.params.height = expandedHeight
                manager.updateViewLayout(window.view, window.params)
            }
        }
        panel.onCollapse = { collapsed ->
            windowAction {
                window.params.height = if (collapsed) collapsedHeight else expandedHeight
                move(window, window.params.x, window.params.y)
            }
        }
    }

    private fun removeDisplay() {
        OverlaySession.evidenceOverlay = null
        remove(inline)
        inline = null
        remove(floating)
        floating = null
    }

    private fun safeArea(): Rect {
        val metrics = manager.currentWindowMetrics
        val bounds = Rect(metrics.bounds)
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        )
        bounds.inset(insets.left, insets.top, insets.right, insets.bottom)
        return bounds
    }

    private fun add(
        view: View, title: String, x: Int, y: Int, width: Int, height: Int,
        passThrough: Boolean = false, alpha: Float = 1f,
    ): OverlayWindow {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        val params = WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            if (passThrough) flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else flags,
            PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.LEFT
                setFitInsetsTypes(0)
                this.alpha = alpha
                setTitle("Anxi P1 " + title)
            }
        position(params, x, y)
        manager.addView(view, params)
        return OverlayWindow(view, params)
    }

    private fun position(params: WindowManager.LayoutParams, x: Int, y: Int) {
        val area = safeArea()
        params.x = x.coerceIn(area.left, (area.right - params.width).coerceAtLeast(area.left))
        params.y = y.coerceIn(area.top, (area.bottom - params.height).coerceAtLeast(area.top))
    }

    private fun move(window: OverlayWindow, x: Int, y: Int) {
        position(window.params, x, y)
        manager.updateViewLayout(window.view, window.params)
    }

    private fun remove(window: OverlayWindow?) {
        if (window == null) return
        try {
            manager.removeViewImmediate(window.view)
        } catch (error: IllegalArgumentException) {
            Log.d("AnxiOverlay", "Window was already detached", error)
        }
    }

    private fun windowAction(action: () -> Unit) {
        try {
            action()
        } catch (error: RuntimeException) {
            onFailure(error)
        }
    }

    private enum class Display { NONE, INLINE, FLOATING }
    private data class OverlayWindow(val view: View, val params: WindowManager.LayoutParams)
}
