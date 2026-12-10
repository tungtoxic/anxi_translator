package com.anxitranslator.vn.anxi_translator.overlay

import com.anxitranslator.vn.anxi_translator.translation.Product
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.anxitranslator.vn.anxi_translator.capture.FixtureProbe
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun Context.dp(value: Int): Int = (resources.displayMetrics.density * value).roundToInt()

internal class BubbleView(
    context: Context,
    private val expanded: Boolean,
    onMenu: () -> Unit,
    onSelect: () -> Unit,
    onInline: () -> Unit,
    onFloating: () -> Unit,
    onStop: () -> Unit,
    onEvidence: (() -> Unit)? = null,
) : LinearLayout(context) {
    val grip: TextView = TextView(context).apply {
        text = if (expanded) "Anxi · Thu menu" else "AX"
        contentDescription = if (expanded) "Thu menu Anxi" else "Mở menu Anxi"
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setTypeface(null, Typeface.BOLD)
        setOnClickListener { onMenu() }
    }

    private val info = TextView(context).apply {
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        textSize = 12f
        maxLines = 2
    }
    private val refresh = object : Runnable {
        override fun run() {
            val status = if (Product.paused) "Đã tạm dừng" else Product.status
            if (expanded) {
                val label = if (Product.inlineOverflow && Product.options.display == "INLINE" &&
                    !status.startsWith("Đang") && !status.startsWith("Lỗi") && !Product.paused)
                    "Đoạn dài · mở Cửa sổ nổi" else status
                if (info.text.toString() != label) info.text = label
            } else {
                grip.contentDescription = "Mở menu Anxi. $status"
            }
            postDelayed(this, 500)
        }
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Product.active) refresh.run()
    }
    override fun onDetachedFromWindow() {
        removeCallbacks(refresh)
        super.onDetachedFromWindow()
    }

    init {
        orientation = VERTICAL
        background = cardBackground(Color.rgb(17, 72, 75), context.dp(16))
        if (expanded) {
            setPadding(context.dp(4), context.dp(4), context.dp(4), context.dp(4))
            addView(grip, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(48)))
            if (Product.active) addView(info, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(44)))
            addAction("Chọn vùng", onSelect)
            addAction(if(Product.active) "Dịch ngay" else "Inline giả lập", onInline)
            addAction(if(Product.active && Product.options.display=="FLOATING") "Trên dòng" else if(Product.active && Product.inlineOverflow) "Cửa sổ nổi · đoạn dài" else "Cửa sổ nổi", onFloating)
            if (Product.active) {
                addAction(if (Product.paused) "Tiếp tục" else "Tạm dừng") {
                    Product.paused=!Product.paused
                    Product.epoch.incrementAndGet()
                    OverlaySession.owner?.showTracking(null)
                    onMenu()
                }
                addAction("Chế độ · "+Product.options.mode) {
                    val modes=listOf("FULL","REGION","LIVE")
                    Product.save(context,mapOf("mode" to modes[(modes.indexOf(Product.options.mode)+1)%3]))
                    OverlaySession.owner?.showTracking(null)
                    onMenu()
                }
            }
            if (onEvidence != null) addAction("Lưu mẫu P2", onEvidence)
            addAction("Dừng", onStop)
        } else {
            addView(grip, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
    }

    private val markerPen = Paint()
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (Product.active) {
            markerPen.color=0xffde15eb.toInt()
            canvas.drawRect(10f,10f,22f,20f,markerPen)
            markerPen.color=0xff14eb8b.toInt()
            canvas.drawRect(22f,10f,34f,20f,markerPen)
        }
    }
    private fun addAction(label: String, action: () -> Unit) {
        addView(Button(context).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(48)))
    }
}

internal class InlinePreviewView(context: Context, private val evidenceMode: Boolean = false) : View(context) {
    private val backgroundPaint = Paint().apply { color = Color.rgb(19, 34, 38) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val markerPaint = Paint().apply { color = FixtureProbe.OVERLAY_RGB }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(),
            context.dp(12).toFloat(), context.dp(12).toFloat(), backgroundPaint)
        textPaint.textSize = minOf(context.dp(24).toFloat(), height * 0.7f)
        if (textPaint.measureText(LABEL) > width * 0.9f) {
            textPaint.textSize *= width * 0.9f / textPaint.measureText(LABEL)
        }
        canvas.drawText(LABEL, width / 2f, height / 2f - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
        if (evidenceMode) {
            val x = width / 2f
            val y = height * .72f
            textPaint.textSize = minOf(context.dp(15).toFloat(), height * .18f, width / 11f)
            canvas.drawText(FixtureProbe.OVERLAY_MARKER, x, y, textPaint)
            val radius = minOf(context.dp(12).toFloat(), height * .08f)
            canvas.drawRect(x - radius, y + radius / 2, x + radius, y + radius * 2.5f, markerPaint)
        }
    }

    private companion object { const val LABEL = "BẮT ĐẦU" }
}

internal class FloatingPreviewView(context: Context, onClose: () -> Unit) : LinearLayout(context) {
    val grip = TextView(context).apply {
        text = if(Product.active) "Bản dịch" else "Bản dịch mẫu"
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(12), 0, 0, 0)
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.WHITE)
    }
    val translation=TextView(context)
    val resizeHandle = TextView(context).apply {
        text = "Kéo để đổi cỡ ↘"
        gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
        setPadding(0, 0, context.dp(10), 0)
        setTextColor(Color.WHITE)
    }
    var onCollapse: (Boolean) -> Unit = {}
    private var collapsed = false

    init {
        orientation = VERTICAL
        background = cardBackground(Color.rgb(21, 55, 60), context.dp(12))
        val header = LinearLayout(context)
        val collapse = header.action("−", "Thu gọn cửa sổ")
        val close = header.action("×", "Đóng cửa sổ")
        header.addView(grip, 0, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(48)))

        val body = ScrollView(context).apply {
            isFillViewport = true
            addView(translation.apply {
                text = if(Product.active) "" else List(10) { index ->
                    "Đoạn mẫu " + (index + 1) + "\nNgười hiệp sĩ đứng một mình trước cánh cổng."
                }.joinToString("\n\n")
                setTextColor(Color.WHITE)
                textSize = 15f
                setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(8))
            })
        }
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(resizeHandle, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(42)))

        collapse.setOnClickListener {
            collapsed = !collapsed
            body.visibility = if (collapsed) GONE else VISIBLE
            resizeHandle.visibility = if (collapsed) GONE else VISIBLE
            collapse.text = if (collapsed) "+" else "−"
            collapse.contentDescription = if (collapsed) "Mở rộng cửa sổ" else "Thu gọn cửa sổ"
            onCollapse(collapsed)
        }
        close.setOnClickListener { onClose() }
    }

    private fun LinearLayout.action(label: String, description: String) = TextView(context).apply {
        text = label
        textSize = 24f
        gravity = Gravity.CENTER
        contentDescription = description
        setTextColor(Color.WHITE)
        addView(this, LayoutParams(context.dp(48), LayoutParams.MATCH_PARENT))
    }
}

internal fun attachDrag(grip: View, onMove: (Int, Int) -> Unit) {
    val slop = ViewConfiguration.get(grip.context).scaledTouchSlop
    var lastX = 0f
    var lastY = 0f
    var dragging = false
    grip.setOnTouchListener { view, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.rawX
                lastY = event.rawY
                dragging = false
                true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - lastX
                val dy = event.rawY - lastY
                if (dragging || abs(dx) >= slop || abs(dy) >= slop) {
                    dragging = true
                    lastX = event.rawX
                    lastY = event.rawY
                    onMove(dx.roundToInt(), dy.roundToInt())
                }
                true
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging) view.performClick()
                true
            }
            MotionEvent.ACTION_CANCEL -> true
            else -> false
        }
    }
}

private fun cardBackground(color: Int, radius: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius.toFloat()
}
