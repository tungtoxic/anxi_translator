package com.anxitranslator.vn.anxi_translator.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout

internal class RegionSelectorView(context: Context, complete: (RectF?) -> Unit) : FrameLayout(context) {
    init {
        val confirm = Button(context).apply {
            text = "Xác nhận"
            isAllCaps = false
            isEnabled = false
        }
        val canvas = SelectionCanvas(context) { confirm.isEnabled = it }
        confirm.setOnClickListener { canvas.normalizedRegion()?.let(complete) }
        val cancel = Button(context).apply {
            text = "Hủy"
            isAllCaps = false
            setOnClickListener { complete(null) }
        }
        val controls = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(19, 34, 38))
            addView(cancel)
            addView(confirm)
        }
        addView(canvas, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(controls, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(60), Gravity.BOTTOM))
    }

    private class SelectionCanvas(context: Context, val selectionReady: (Boolean) -> Unit) : View(context) {
        private val selection = RectF()
        private var originX = 0f
        private var originY = 0f
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x665ecfc5 }
        private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(112, 232, 213)
            style = Paint.Style.STROKE
            strokeWidth = context.dp(2).toFloat()
        }
        private val instructions = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = context.dp(16).toFloat()
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(0x66000000)
            canvas.drawText("Kéo để chọn vùng", context.dp(16).toFloat(), context.dp(32).toFloat(), instructions)
            canvas.drawRect(selection, fill)
            canvas.drawRect(selection, border)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val x = event.x.coerceIn(0f, width.toFloat())
            val y = event.y.coerceIn(0f, (height - context.dp(60)).coerceAtLeast(0).toFloat())
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    originX = x
                    originY = y
                    selection.set(x, y, x, y)
                    selectionReady(false)
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    selection.set(minOf(originX, x), minOf(originY, y), maxOf(originX, x), maxOf(originY, y))
                    if (event.actionMasked == MotionEvent.ACTION_UP) selectionReady(normalizedRegion() != null)
                }
                MotionEvent.ACTION_CANCEL -> {
                    selection.setEmpty()
                    selectionReady(false)
                }
                else -> return false
            }
            invalidate()
            return true
        }

        fun normalizedRegion(): RectF? {
            val minimum = context.dp(24)
            if (width == 0 || height == 0 || selection.width() < minimum || selection.height() < minimum) return null
            return RectF(selection.left / width, selection.top / height, selection.right / width, selection.bottom / height)
        }
    }
}
