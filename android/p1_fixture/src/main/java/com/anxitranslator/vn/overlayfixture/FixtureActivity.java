package com.anxitranslator.vn.overlayfixture;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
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
    private GestureSurface surface;
    private final Handler clock = new Handler(Looper.getMainLooper());
    private int frameTick;
    private boolean resumed;
    private boolean secure;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            frameTick++;
            surface.invalidate();
            publishGeometry();
            clock.postDelayed(this, 420);
        }
    };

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
        surface = new GestureSurface(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        surface.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom)
                -> publishGeometry());

        Button start = new Button(this);
        start.setText("START");
        start.setOnClickListener(view -> {
            starts++;
            renderCounters();
        });
        root.addView(start, new FrameLayout.LayoutParams(dp(124), dp(52), Gravity.CENTER));

        counters = new TextView(this);
        counters.setTextColor(Color.rgb(12, 30, 35));
        counters.setTextSize(14);
        counters.setPadding(dp(10), dp(4), dp(10), dp(4));
        counters.setBackgroundColor(0xFFF5FDFB);
        FrameLayout.LayoutParams info = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        root.addView(counters, info);
        Button protectedContent = new Button(this);
        protectedContent.setText("Secure OFF");
        protectedContent.setOnClickListener(view -> {
            secure = !secure;
            if (secure) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            protectedContent.setText(secure ? "Secure ON" : "Secure OFF");
            publishGeometry();
        });
        root.addView(protectedContent, new FrameLayout.LayoutParams(-2, dp(44), Gravity.BOTTOM | Gravity.RIGHT));
        renderCounters();
        setContentView(root);
        root.requestApplyInsets();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        clock.post(tick);
    }

    @Override
    protected void onPause() {
        resumed = false;
        clock.removeCallbacks(tick);
        publishGeometry();
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        publishGeometry();
    }

    private void publishGeometry() {
        if (surface == null || surface.getDisplay() == null) return;
        int[] origin = new int[2];
        surface.getLocationOnScreen(origin);
        boolean valid = resumed && hasWindowFocus() && !secure && !isInMultiWindowMode()
                && !isInPictureInPictureMode() && surface.getDisplay().getDisplayId() == 0
                && surface.getWidth() > 0 && surface.getHeight() > 0;
        sendBroadcast(new Intent("com.anxitranslator.vn.overlayfixture.CAPTURE_GEOMETRY")
                .setPackage("com.anxitranslator.vn.anxi_translator")
                .putExtra("valid", valid)
                .putExtra("screen", new int[] {origin[0], origin[1],
                        origin[0] + surface.getWidth(), origin[1] + surface.getHeight()})
                .putExtra("rotation", surface.getDisplay().getRotation())
                .putExtra("density", getResources().getDisplayMetrics().densityDpi));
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
        private final Paint source = new Paint(Paint.ANTI_ALIAS_FLAG);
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
            drawAnchor(canvas, .12f, .17f, 0xFFE83429);
            drawAnchor(canvas, .88f, .17f, 0xFF09AE47);
            drawAnchor(canvas, .12f, .85f, 0xFF185BF2);
            drawAnchor(canvas, .88f, .85f, 0xFFFFC427);
            int level = 32 + (frameTick % 8) * 24;
            drawAnchor(canvas, .50f, .25f, Color.rgb(level, level, level));
            source.setColor(Color.rgb(13, 39, 48));
            source.setTextAlign(Paint.Align.CENTER);
            source.setTextSize(dp(18));
            canvas.drawText("ORIGINAL ENGLISH SOURCE", getWidth() * .50f, getHeight() * .41f, source);
            source.setTextSize(dp(13));
            canvas.drawText("Fixture tick " + frameTick, getWidth() * .50f, getHeight() * .30f, source);
        }

        private void drawAnchor(Canvas canvas, float x, float y, int color) {
            float cx = getWidth() * x;
            float cy = getHeight() * y;
            int radius = dp(10);
            source.setColor(color);
            canvas.drawRect(cx - radius, cy - radius, cx + radius, cy + radius, source);
        }
    }
}
