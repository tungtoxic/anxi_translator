package com.anxitranslator.vn.overlayfixture;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.Locale;

public final class FixtureActivity extends Activity {
    private TextView counters;
    private int starts;
    private int taps;
    private int swipes;
    private int longPresses;
    private int pinchGestures;
    private float offsetX;
    private float offsetY;
    private float zoom = 1f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets safe = insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        root.addView(new GestureSurface(this), new FrameLayout.LayoutParams(-1, -1));

        Button start = new Button(this);
        start.setText("START");
        start.setOnClickListener(view -> {
            starts++;
            renderCounters();
        });
        root.addView(start, new FrameLayout.LayoutParams(dp(124), dp(52), Gravity.CENTER));

        counters = new TextView(this);
        counters.setTextColor(Color.rgb(12, 30, 35));
        counters.setTextSize(16);
        counters.setPadding(dp(12), dp(8), dp(12), dp(8));
        counters.setBackgroundColor(0xFFF5FDFB);
        FrameLayout.LayoutParams info = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        root.addView(counters, info);
        renderCounters();
        setContentView(root);
        root.requestApplyInsets();
    }

    private void renderCounters() {
        counters.setText(String.format(Locale.ROOT,
                "Anxi P1 Fixture\nSTART %d  ·  Tap %d  ·  Long %d\nSwipe %d  ·  X %.0f  ·  Y %.0f\nPinch %d  ·  Zoom %.2f×",
                starts, taps, longPresses, swipes, offsetX, offsetY, pinchGestures, zoom));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class GestureSurface extends View {
        private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ScaleGestureDetector scaling;
        private final GestureDetector gestures;
        private boolean moved;
        private boolean multiTouch;

        GestureSurface(Context context) {
            super(context);
            setContentDescription("Two-axis scroll and pinch area");
            scaling = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScaleBegin(ScaleGestureDetector detector) {
                    pinchGestures++;
                    renderCounters();
                    return true;
                }

                @Override
                public boolean onScale(ScaleGestureDetector detector) {
                    zoom = Math.max(0.5f, Math.min(4f, zoom * detector.getScaleFactor()));
                    renderCounters();
                    invalidate();
                    return true;
                }
            });
            scaling.setQuickScaleEnabled(false);
            scaling.setStylusScaleEnabled(false);
            gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onDown(MotionEvent event) { return true; }

                @Override
                public boolean onSingleTapUp(MotionEvent event) {
                    if (!multiTouch) performClick();
                    return true;
                }

                @Override
                public void onLongPress(MotionEvent event) {
                    if (!multiTouch) {
                        longPresses++;
                        renderCounters();
                    }
                }

                @Override
                public boolean onScroll(MotionEvent start, MotionEvent current, float dx, float dy) {
                    if (multiTouch) return false;
                    if (!moved) {
                        moved = true;
                        swipes++;
                    }
                    offsetX -= dx;
                    offsetY -= dy;
                    renderCounters();
                    invalidate();
                    return true;
                }
            });
        }

        @Override
        public boolean performClick() {
            super.performClick();
            taps++;
            renderCounters();
            return true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                moved = false;
                multiTouch = false;
            }
            if (event.getPointerCount() > 1) multiTouch = true;
            scaling.onTouchEvent(event);
            gestures.onTouchEvent(event);
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(0xFFD4F2E5);
            grid.setColor(0xFF729C94);
            grid.setStrokeWidth(dp(1));
            float step = dp(44) * zoom;
            for (float x = offsetX % step; x < getWidth(); x += step) {
                canvas.drawLine(x, 0, x, getHeight(), grid);
            }
            for (float y = offsetY % step; y < getHeight(); y += step) {
                canvas.drawLine(0, y, getWidth(), y, grid);
            }
        }
    }
}
