package com.anxitranslator.vn.overlayfixture;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class PlanarActivity extends Activity {
    private static final String ANXI = "com.anxitranslator.vn.anxi_translator";
    private Document document;
    private boolean resumed;
    private enum Scenario { HORIZONTAL, DIAGONAL, VARIABLE, JUMPS, ZOOM }

    protected boolean isZoomFixture() { return false; }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets safe = insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            root.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        document = new Document();
        root.addView(document, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout controls = new LinearLayout(this);
        for (Scenario scenario : Scenario.values()) {
            if ((scenario == Scenario.ZOOM) != isZoomFixture()) continue;
            Button button = new Button(this);
            button.setText(scenario == Scenario.ZOOM ? "Benchmark Zoom" : scenario.name().substring(0, 3));
            button.setContentDescription(scenario.name());
            button.setOnClickListener(view -> document.start(scenario));
            controls.addView(button, new LinearLayout.LayoutParams(0, dp(46), 1));
        }
        FrameLayout.LayoutParams controlsPosition = new FrameLayout.LayoutParams(-1, dp(46), Gravity.BOTTOM);
        controlsPosition.bottomMargin = dp(13);
        root.addView(controls, controlsPosition);
        setContentView(root);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        document.invalidate();
    }

    @Override protected void onPause() {
        resumed = false;
        document.finish();
        document.publish(false);
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (document == null) return;
        if (!focused) document.publish(false);
        document.invalidate();
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private final class Document extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint block = new Paint();
        private final Typeface serif = Typeface.create("serif", Typeface.NORMAL);
        private final Typeface bold = Typeface.create("serif", Typeface.BOLD);
        private final String[][] text = {
                {"Mara saw the lamp", "through the deep mist.", "The bridge was silent."},
                {"A sealed letter", "lay beneath the stone.", "She turned to the sea."},
                {"At the last house", "a stranger waited.", "He watched the road."},
                {"At dawn the sails", "caught the first light.", "The wind had changed."},
        };
        private final String[][] zoomText = {
                {"Mara found a lamp", "under the bridge.", "Mist hid the water."},
                {"A paper letter", "lay below a stone.", "It bore a red seal."},
                {"The last house", "had a narrow door.", "A stranger waited."},
                {"Sails caught light", "as dawn arrived.", "The wind shifted."},
        };
        private final int[] origin = new int[2];
        private final GestureDetector gestures = new GestureDetector(PlanarActivity.this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDown(MotionEvent event) { return true; }
                    @Override public boolean onScroll(MotionEvent first, MotionEvent last, float dx, float dy) {
                        if (started == 0) {
                            if (isZoomFixture()) {
                                zoomX -= dx;
                                zoomY -= dy;
                                manual++;
                                phase = "manual";
                                return true;
                            }
                            scrollX = Math.max(-dp(325), Math.min(dp(430), scrollX + dx));
                            scrollY = Math.max(-dp(150), Math.min(dp(545), scrollY + dy));
                            manual++;
                            phase = "manual";
                        }
                        return true;
                    }
                });
        private final ScaleGestureDetector pinch = new ScaleGestureDetector(PlanarActivity.this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override public boolean onScale(ScaleGestureDetector event) {
                        if (started != 0) return false;
                        float next = Math.max(1f, Math.min(2f, zoomScale * event.getScaleFactor()));
                        float ratio = next / zoomScale;
                        zoomX = event.getFocusX() + (zoomX - lastFocusX) * ratio;
                        zoomY = event.getFocusY() + (zoomY - lastFocusY) * ratio;
                        lastFocusX = event.getFocusX();
                        lastFocusY = event.getFocusY();
                        zoomScale = next;
                        pinches++;
                        phase = "manual";
                        return true;
                    }

                    @Override public boolean onScaleBegin(ScaleGestureDetector event) {
                        lastFocusX = event.getFocusX();
                        lastFocusY = event.getFocusY();
                        return started == 0;
                    }
                });
        private float scrollX, scrollY, vx, vy;
        private float zoomScale = 1f, zoomX, zoomY, lastFocusX, lastFocusY;
        private long started, lastGeometry;
        private int tick, manual, pinches;
        private String phase = "manual";
        private Scenario scenario;
        private BufferedWriter truth;

        Document() { super(PlanarActivity.this); }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!isZoomFixture()) return gestures.onTouchEvent(event);
            pinch.onTouchEvent(event);
            if (!pinch.isInProgress() && event.getPointerCount() == 1) gestures.onTouchEvent(event);
            return true;
        }
        private int left() { return Math.round(getWidth() * .155f); }
        private int right() { return Math.round(getWidth() * .845f); }
        private int top() { return dp(89); }
        private int bottom() { return getHeight() - dp(72); }
        private int x(int i) {
            if (i == 0) return left();
            return Math.round(getWidth() * (isZoomFixture() ? (i <= 2 ? .245f : .51f) : (i <= 2 ? .19f : .57f)));
        }
        private int y(int i) {
            if (i == 0) return dp(25);
            return top() + (isZoomFixture() ? dp(114 + ((i - 1) % 2) * 125) : dp(33 + ((i - 1) % 2) * 230));
        }
        private int width(int i) {
            return i == 0 ? right() - left() : Math.round(getWidth() * (isZoomFixture() ? .245f : .27f));
        }
        private int height(int i) { return dp(i == 0 ? 35 : 90); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (getWidth() == 0 || bottom() <= top()) return;
            long now = SystemClock.elapsedRealtimeNanos();
            if (started != 0) animate((now - started) / 1e9);
            canvas.drawColor(0xFFFEF9EC);
            ink.setColor(0xFF242420);
            ink.setTypeface(bold);
            ink.setTextSize(dp(22));
            canvas.drawText(isZoomFixture() ? "The Atlas Under Glass" : "The Atlas of Lost Roads",
                    x(0), y(0) + dp(27), ink);
            ink.setTypeface(serif);
            ink.setTextSize(Math.min(dp(18), width(1) / 11f));
            canvas.save();
            canvas.clipRect(left(), top(), right(), bottom());
            if (isZoomFixture()) {
                canvas.translate(zoomX, zoomY);
                canvas.scale(zoomScale, zoomScale);
                for (int i = 1; i <= zoomText.length; i++) paragraph(canvas, zoomText[i - 1], x(i), y(i));
            } else {
                for (int i = 1; i <= text.length; i++) paragraph(canvas, text[i - 1], x(i), y(i));
                // Extra document content includes a distant copy of a seeded paragraph.
                paragraph(canvas, text[0], x(3) + dp(420), y(3) + dp(530));
                paragraph(canvas, new String[]{"The moon rose", "above the garden.", "Rain silvered the path."},
                        x(1) + dp(360), y(2));
                paragraph(canvas, text[2], x(1), y(2) + dp(485));
            }
            canvas.restore();
            ink.setTextSize(dp(11));
            String status = isZoomFixture() ? String.format(java.util.Locale.ROOT,
                    "%s · %.2f× · Pinch %d", phase, zoomScale, pinches) : phase + " · Cuộn tay " + manual;
            canvas.drawText(status, dp(8), getHeight() - dp(62), ink);
            marker(canvas, .12f, .17f, 0xFFE83429);
            marker(canvas, .88f, .17f, 0xFF09AE47);
            marker(canvas, .12f, .85f, 0xFF185BF2);
            marker(canvas, .88f, .85f, 0xFFFFC427);
            int index = tick++ & 0xffff;
            marker(canvas, .50f, .25f, 0xFF000000 | (32 + ((index / 8) % 8) * 24) * 0x010101);
            int bits = (index << 2) | 2;
            for (int i = 0; i < 18; i++) {
                float cx = (.025f + .016f * i) * getWidth();
                float cy = .986f * getHeight();
                block.setColor((bits & (1 << i)) == 0 ? 0xFF252525 : 0xFFD0D0D0);
                canvas.drawRect(cx - .006f * getWidth(), cy - .004f * getHeight(),
                        cx + .006f * getWidth(), cy + .004f * getHeight(), block);
            }
            if (truth != null) record(now, index);
            if (now - lastGeometry >= 360_000_000L) {
                lastGeometry = now;
                publish(true);
            }
            if (resumed) postInvalidateOnAnimation();
        }

        private void paragraph(Canvas canvas, String[] lines, float x, float y) {
            for (int i = 0; i < lines.length; i++) {
                canvas.drawText(lines[i], x - scrollX, y - scrollY + dp(21 + 25 * i), ink);
            }
        }

        private void marker(Canvas canvas, float x, float y, int color) {
            float cx = x * getWidth(), cy = y * getHeight(), r = dp(7);
            block.setColor(color);
            canvas.drawRect(cx - r, cy - r, cx + r, cy + r, block);
        }

        void publish(boolean visible) {
            if (getDisplay() == null || bottom() <= top()) return;
            getLocationOnScreen(origin);
            boolean valid = visible && resumed && hasWindowFocus() && !isInMultiWindowMode()
                    && !isInPictureInPictureMode() && getDisplay().getDisplayId() == 0;
            int[] screen = {origin[0], origin[1], origin[0] + getWidth(), origin[1] + getHeight()};
            sendBroadcast(new Intent("com.anxitranslator.vn.overlayfixture.CAPTURE_GEOMETRY").setPackage(ANXI)
                    .putExtra("valid", valid).putExtra("screen", screen)
                    .putExtra("rotation", getDisplay().getRotation())
                    .putExtra("density", getResources().getDisplayMetrics().densityDpi));
            if (!valid || scrollX != 0 || scrollY != 0 || started != 0 || y(4) + height(4) > bottom()
                    || zoomScale != 1 || zoomX != 0 || zoomY != 0) return;
            int[] blocks = new int[20];
            for (int i = 0; i < 5; i++) {
                blocks[i * 4] = origin[0] + x(i);
                blocks[i * 4 + 1] = origin[1] + y(i);
                blocks[i * 4 + 2] = blocks[i * 4] + width(i);
                blocks[i * 4 + 3] = blocks[i * 4 + 1] + height(i);
            }
            sendBroadcast(new Intent("com.anxitranslator.vn.overlayfixture.TRACKING_SEED").setPackage(ANXI)
                    .putExtra("screen", screen).putExtra("blocks", blocks).putExtra("planar", true)
                    .putExtra("zoom_fixture", isZoomFixture())
                    .putExtra("body", new int[]{origin[0] + left(), origin[1] + top(),
                            origin[0] + right(), origin[1] + bottom()}));
        }

        void start(Scenario next) {
            if (started != 0) return;
            try {
                String name = next == Scenario.ZOOM ? "p3-3-ground-truth.csv" : "p3-2-ground-truth.csv";
                truth = Files.newBufferedWriter(new File(getFilesDir(), name).toPath(), StandardCharsets.UTF_8);
                truth.write("truth_ns,fixture_draw_index,phase,id,left,top,right,bottom,visible_fraction,"
                        + "scroll_x_px,scroll_y_px,velocity_x_px_s,velocity_y_px_s,speed_px_s"
                        + (next == Scenario.ZOOM ? ",scale\n" : "\n"));
                scenario = next;
                started = SystemClock.elapsedRealtimeNanos();
                invalidate();
            } catch (IOException error) {
                Log.e("AnxiPlanarFixture", "Cannot start ground truth", error);
                finish();
            }
        }

        private void animate(double t) {
            if (scenario == Scenario.ZOOM) {
                if (t < 1.5) setZoom("stationary", 1, 0, 0, .43, .36);
                else if (t < 4.5) setZoom("zoom-in", 1 + (t - 1.5) / 6, 0, 0, .43, .36);
                else if (t < 5.25) setZoom("hold-150", 1.5, 0, 0, .43, .36);
                else if (t < 8.25) {
                    double u = (t - 5.25) / 3;
                    setZoom("pan-zoom", 1.5 + u * .5, u * 85, u * -70, .43 + u * .11, .36 + u * .07);
                } else if (t < 9) setZoom("hold-200", 2, 85, -70, .54, .43);
                else if (t < 13.5) {
                    double u = 1 - (t - 9) / 4.5;
                    setZoom("zoom-out", 1 + u, u * 85, u * -70, .54, .43);
                } else if (t < 15) setZoom("returned", 1, 0, 0, .54, .43);
                else finish();
                return;
            }
            if (scenario == Scenario.JUMPS) {
                if (t < 1) set("stationary", 0, 0, 0, 0);
                else if (t < 2) set("jump-x", 87.2, 0, 0, 0);
                else if (t < 3) set("jump-y", 87.2, 87.2, 0, 0);
                else if (t < 5) set("jump-xy", 0, 0, 0, 0);
                else finish();
                return;
            }
            if (scenario == Scenario.VARIABLE) {
                if (t < 2) set("stationary", 0, 0, 0, 0);
                else if (t < 3) {
                    double dt = t - 2;
                    set("acceleration", 130 * dt * dt, 90 * dt, 260 * dt, 90);
                } else if (t < 4) {
                    double dt = t - 3;
                    set("deceleration", 130 + 260 * dt - 130 * dt * dt, 90 + 90 * dt, 260 * (1 - dt), 90);
                } else if (t < 5) set("first-stop", 260, 180, 0, 0);
                else if (t < 6) set("reverse-x", 260 - 150 * (t - 5), 180 + 60 * (t - 5), -150, 60);
                else if (t < 7) set("reverse-both", 110 - 90 * (t - 6), 240 - 180 * (t - 6), -90, -180);
                else if (t < 9) set("final-stop", 20, 60, 0, 0);
                else finish();
                return;
            }
            double dx = scenario == Scenario.HORIZONTAL ? 1.0 : Math.sqrt(.5);
            double dy = scenario == Scenario.HORIZONTAL ? 0.0 : dx;
            double moderateStart = scenario == Scenario.HORIZONTAL ? 3.5 : 5.0;
            double slowDistance = 90 * (moderateStart - 2);
            double total = slowDistance + 400;
            double reverseStart = moderateStart + 1.75;
            double returned = reverseStart + total / 200;
            double distance;
            double velocity;
            if (t < 2) { phase = "stationary"; distance = 0; velocity = 0; }
            else if (t < moderateStart) { phase = "slow"; distance = 90 * (t - 2); velocity = 90; }
            else if (t < moderateStart + 1.25) { phase = "moderate"; distance = slowDistance + 320 * (t - moderateStart); velocity = 320; }
            else if (t < reverseStart) { phase = "abrupt-stop"; distance = total; velocity = 0; }
            else if (t < returned) { phase = "reverse"; distance = Math.max(0, total - 200 * (t - reverseStart)); velocity = -200; }
            else if (t < returned + 2) { phase = "final-stop"; distance = 0; velocity = 0; }
            else { finish(); return; }
            set(phase, dx * distance, dy * distance, dx * velocity, dy * velocity);
        }

        private void setZoom(String phase, double scale, double panX, double panY, double fx, double fy) {
            this.phase = phase;
            zoomScale = (float) scale;
            zoomX = (float) ((1 - scale) * getWidth() * fx + panX);
            zoomY = (float) ((1 - scale) * getHeight() * fy + panY);
        }

        private void set(String phase, double x, double y, double speedX, double speedY) {
            this.phase = phase;
            scrollX = (float) x;
            scrollY = (float) y;
            vx = (float) speedX;
            vy = (float) speedY;
        }

        private void record(long now, int index) {
            try {
                for (int i = 0; i < 5; i++) {
                    float scale = i == 0 ? 1 : zoomScale;
                    float l = x(i) * scale + (i == 0 ? 0 : zoomX - scrollX);
                    float t = y(i) * scale + (i == 0 ? 0 : zoomY - scrollY);
                    float r = l + width(i) * scale, b = t + height(i) * scale;
                    float visible = i == 0 ? 1 : Math.max(0, Math.min(right(), r) - Math.max(left(), l))
                            * Math.max(0, Math.min(bottom(), b) - Math.max(top(), t)) / (width(i) * height(i) * scale * scale);
                    truth.write(now + "," + index + "," + phase + "," + (i == 0 ? "title" : "paragraph-" + i)
                            + "," + (origin[0] + l) + "," + (origin[1] + t) + "," + (origin[0] + r)
                            + "," + (origin[1] + b) + "," + visible + "," + scrollX + "," + scrollY
                            + "," + vx + "," + vy + "," + Math.hypot(vx, vy)
                            + (scenario == Scenario.ZOOM ? "," + scale + "\n" : "\n"));
                }
            } catch (IOException error) {
                Log.e("AnxiPlanarFixture", "Cannot record ground truth", error);
                finish();
            }
        }

        void finish() {
            started = 0;
            if (truth == null) return;
            try { truth.close(); }
            catch (IOException error) { Log.e("AnxiPlanarFixture", "Cannot close ground truth", error); }
            finally { truth = null; }
        }
    }
}
