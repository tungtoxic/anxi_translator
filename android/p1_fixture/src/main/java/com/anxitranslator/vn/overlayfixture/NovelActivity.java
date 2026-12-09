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
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Scroller;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public final class NovelActivity extends Activity {
    private static final String ANXI = "com.anxitranslator.vn.anxi_translator";
    private NovelView novel;
    private boolean resumed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets area = insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(area.left, area.top, area.right, area.bottom);
            return insets;
        });
        novel = new NovelView();
        root.addView(novel, new FrameLayout.LayoutParams(-1, -1));
        Button run = new Button(this);
        run.setText("Benchmark P3");
        run.setOnClickListener(view -> novel.startBenchmark(false));
        root.addView(run, new FrameLayout.LayoutParams(-2, dp(46), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        Button variable = new Button(this);
        variable.setText("Variable P3");
        variable.setOnClickListener(view -> novel.startBenchmark(true));
        root.addView(variable, new FrameLayout.LayoutParams(-2, dp(46), Gravity.BOTTOM | Gravity.RIGHT));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        novel.invalidate();
    }

    @Override
    protected void onPause() {
        resumed = false;
        novel.finishBenchmark();
        novel.publishGeometry(false);
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (novel != null) {
            if (!focused) novel.publishGeometry(false);
            novel.invalidate();
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class NovelView extends View {
        private final String[][] lines = {
                {"Mara saw the lamp on the bridge.", "It still burned when the mist", "rose from the riverbank."},
                {"She tucked the letter away and", "followed the old road toward", "the quiet harbour."},
                {"In the last house on the street,", "a stranger waited beside", "the half-open window."},
                {"At daybreak the wind shifted.", "Scarlet sails drifted past", "the last of the sea walls."},
                {"The tide came in without a sound.", "Beneath the wooden steps, she", "found a small silver key."},
                {"A voice called from the garden.", "The narrow gate swung open", "and the lantern went dark."},
                {"The tide came in without a sound.", "Beneath the wooden steps, she", "found a small silver key."},
        };
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint background = new Paint();
        private final Scroller fling = new Scroller(NovelActivity.this);
        private final GestureDetector gestures = new GestureDetector(NovelActivity.this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDown(MotionEvent event) {
                        if (started == 0) fling.forceFinished(true);
                        return true;
                    }

                    @Override public boolean onScroll(MotionEvent first, MotionEvent event, float dx, float dy) {
                        if (started == 0) scroll = Math.max(0, Math.min(dp(740), scroll + dy));
                        invalidate();
                        return true;
                    }

                    @Override public boolean onFling(MotionEvent first, MotionEvent event, float vx, float vy) {
                        if (started == 0) fling.fling(0, Math.round(scroll), 0, Math.round(-vy),
                                0, 0, 0, dp(740));
                        return true;
                    }
                });
        private final int[] origin = new int[2];
        private float scroll;
        private int tick;
        private long lastGeometry;
        private long started;
        private boolean variableBenchmark;
        private BufferedWriter groundTruth;
        private String phase = "manual";
        private int manualScrolls;

        NovelView() {
            super(NovelActivity.this);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            float previous = scroll;
            boolean handled = gestures.onTouchEvent(event);
            if (scroll != previous) {
                manualScrolls++;
            }
            return handled;
        }

        private int bodyTop() { return dp(87); }
        private int bodyBottom() { return getHeight() - dp(53); }
        private int textLeft() { return Math.round(getWidth() * .16f); }
        private int textRight() { return Math.round(getWidth() * .84f); }
        private int textTop(int index) { return index == 0 ? dp(25) : bodyTop() + dp(18 + (index - 1) * 128); }
        private int textHeight(int index) { return dp(index == 0 ? 35 : 86); }

        private void box(Canvas canvas, int color, float left, float top, float right, float bottom) {
            background.setColor(color);
            canvas.drawRect(left, top, right, bottom, background);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            long now = SystemClock.elapsedRealtimeNanos();
            if (getWidth() <= 0 || bodyBottom() <= bodyTop()) return;
            if (started != 0) animateBenchmark(now);
            else if (fling.computeScrollOffset()) scroll = fling.getCurrY();
            canvas.drawColor(0xFFFEF9EC);
            ink.setColor(0xFF242420);
            ink.setTypeface(Typeface.create("serif", Typeface.BOLD));
            ink.setTextSize(Math.min(dp(25), (textRight() - textLeft()) / 11f));
            canvas.drawText("The Map and the Lamp", textLeft(), textTop(0) + dp(26), ink);
            box(canvas, 0xFF927F58, textLeft(), bodyTop() - dp(6), textRight(), bodyTop() - dp(5));
            ink.setTypeface(Typeface.create("serif", Typeface.NORMAL));
            ink.setTextSize(Math.min(dp(20), (textRight() - textLeft()) / 15.2f));
            canvas.save();
            canvas.clipRect(0, bodyTop(), getWidth(), bodyBottom());
            for (int p = 0; p < lines.length; p++) {
                float top = textTop(p + 1) - scroll;
                for (int line = 0; line < lines[p].length; line++) {
                    canvas.drawText(lines[p][line], textLeft(), top + dp(21 + 25 * line), ink);
                }
            }
            canvas.restore();
            ink.setTextSize(dp(12));
            canvas.drawText(phase + " · Cuộn tay " + manualScrolls, dp(12), getHeight() - dp(34), ink);
            marker(canvas, .12f, .17f, 0xFFE83429);
            marker(canvas, .88f, .17f, 0xFF09AE47);
            marker(canvas, .12f, .85f, 0xFF185BF2);
            marker(canvas, .88f, .85f, 0xFFFFC427);
            int drawIndex = tick++ & 0xffff;
            int shade = 32 + ((drawIndex / 8) % 8) * 24;
            marker(canvas, .50f, .25f, 0xFF000000 | shade * 0x010101);
            timingStrip(canvas, drawIndex);
            if (groundTruth != null) recordGroundTruth(now, drawIndex);
            if (now - lastGeometry >= 360_000_000L) {
                lastGeometry = now;
                publishGeometry(true);
            }
            if (resumed) postInvalidateOnAnimation();
        }

        private void marker(Canvas canvas, float fx, float fy, int color) {
            float x = fx * getWidth();
            float y = fy * getHeight();
            float radius = dp(7);
            box(canvas, color, x - radius, y - radius, x + radius, y + radius);
        }

        private void timingStrip(Canvas canvas, int drawIndex) {
            float y = .986f * getHeight();
            float halfWidth = .006f * getWidth();
            float halfHeight = .004f * getHeight();
            int bits = (drawIndex << 2) | 2;
            for (int i = 0; i < 18; i++) {
                float x = (.025f + .016f * i) * getWidth();
                int color = ((bits >> i) & 1) == 0 ? 0xFF252525 : 0xFFD0D0D0;
                box(canvas, color, x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight);
            }
        }

        void publishGeometry(boolean visible) {
            if (getDisplay() == null || getWidth() <= 0 || bodyBottom() <= bodyTop()) return;
            getLocationOnScreen(origin);
            boolean valid = visible && resumed && hasWindowFocus()
                    && !isInMultiWindowMode() && !isInPictureInPictureMode() && getDisplay().getDisplayId() == 0;
            int[] screen = {origin[0], origin[1], origin[0] + getWidth(), origin[1] + getHeight()};
            sendBroadcast(new Intent("com.anxitranslator.vn.overlayfixture.CAPTURE_GEOMETRY")
                    .setPackage(ANXI)
                    .putExtra("valid", valid)
                    .putExtra("screen", screen)
                    .putExtra("rotation", getDisplay().getRotation())
                    .putExtra("density", getResources().getDisplayMetrics().densityDpi));
            if (!valid || scroll != 0 || started != 0 || textTop(4) + textHeight(4) > bodyBottom()) return;
            int[] blocks = new int[20];
            for (int i = 0; i < 5; i++) {
                int row = i * 4;
                blocks[row] = origin[0] + textLeft();
                blocks[row + 1] = origin[1] + textTop(i);
                blocks[row + 2] = origin[0] + textRight();
                blocks[row + 3] = origin[1] + textTop(i) + textHeight(i);
            }
            sendBroadcast(new Intent("com.anxitranslator.vn.overlayfixture.TRACKING_SEED")
                    .setPackage(ANXI)
                    .putExtra("screen", screen)
                    .putExtra("body", new int[] {origin[0], origin[1] + bodyTop(),
                            origin[0] + getWidth(), origin[1] + bodyBottom()})
                    .putExtra("blocks", blocks));
        }

        void startBenchmark(boolean variable) {
            if (started != 0) return;
            fling.forceFinished(true);
            scroll = 0;
            variableBenchmark = variable;
            try {
                File target = new File(getFilesDir(), "p3-ground-truth.csv");
                groundTruth = Files.newBufferedWriter(target.toPath(), StandardCharsets.UTF_8);
                groundTruth.write("truth_ns,fixture_draw_index,phase,id,left,top,right,bottom,visible_fraction,scroll_px\n");
                started = SystemClock.elapsedRealtimeNanos();
                invalidate();
            } catch (IOException exception) {
                Log.e("AnxiFixtureP3", "Ground truth open failed", exception);
            }
        }

        private void animateBenchmark(long now) {
            double seconds = (now - started) / 1_000_000_000.0;
            if (variableBenchmark) {
                animateVariable(seconds);
                return;
            }
            if (seconds < 2.0) {
                phase = "stationary";
                scroll = 0;
            } else if (seconds < 5.0) {
                phase = "slow";
                scroll = (float) ((seconds - 2.0) * 90);
            } else if (seconds < 6.25) {
                phase = "moderate";
                scroll = (float) (270 + (seconds - 5.0) * 320);
            } else if (seconds < 9.6) {
                phase = "reverse";
                scroll = Math.max(0f, (float) (670 - (seconds - 6.25) * 200));
            } else if (seconds < 11.6) {
                phase = "settled";
                scroll = 0;
            } else {
                finishBenchmark();
            }
        }

        private void animateVariable(double seconds) {
            if (seconds < 1.5) {
                phase = "stationary";
                scroll = 0;
            } else if (seconds < 2.7) {
                phase = "accelerate";
                double t = seconds - 1.5;
                scroll = (float) (150 * t * t);
            } else if (seconds < 3.7) {
                phase = "decelerate";
                double t = seconds - 2.7;
                scroll = (float) (216 + 360 * t - 100 * t * t);
            } else if (seconds < 5.2) {
                phase = "abrupt-stop";
                scroll = 476;
            } else if (seconds < 6.1) {
                phase = "reverse-acceleration";
                double t = seconds - 5.2;
                scroll = (float) (476 - 180 * t * t);
            } else if (seconds < 7.0) {
                phase = "reverse-variable";
                double t = seconds - 6.1;
                scroll = (float) (330.2 - 324 * t + 60 * t * t);
            } else if (seconds < 8.5) {
                phase = "reverse-stop";
                scroll = 87.2f;
            } else {
                finishBenchmark();
            }
        }

        private void recordGroundTruth(long now, int drawIndex) {
            getLocationOnScreen(origin);
            try {
                for (int i = 0; i < 5; i++) {
                    float top = origin[1] + textTop(i) - (i == 0 ? 0 : scroll);
                    float bottom = top + textHeight(i);
                    float overlap = Math.min(bottom, origin[1] + bodyBottom()) - Math.max(top, origin[1] + bodyTop());
                    float visible = i == 0 ? 1f : Math.max(0f, overlap / textHeight(i));
                    groundTruth.write(now + "," + drawIndex + "," + phase + "," + (i == 0 ? "title" : "paragraph-" + i) + ","
                            + (origin[0] + textLeft()) + "," + top + "," + (origin[0] + textRight()) + ","
                            + bottom + "," + visible + "," + scroll + "\n");
                }
            } catch (IOException exception) {
                Log.e("AnxiFixtureP3", "Ground truth write failed", exception);
                finishBenchmark();
            }
        }

        void finishBenchmark() {
            started = 0;
            phase = "manual";
            if (groundTruth == null) return;
            try {
                groundTruth.close();
            } catch (IOException exception) {
                Log.e("AnxiFixtureP3", "Ground truth close failed", exception);
            }
            groundTruth = null;
        }
    }
}
