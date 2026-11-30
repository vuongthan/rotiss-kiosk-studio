package com.rotiss.kiosk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.io.File;
import java.util.Random;

public class BackgroundView extends View {
    private String mode = "ocean";
    private int color1 = Color.parseColor("#09111e");
    private int color2 = Color.parseColor("#13294b");
    private float dimAlpha = 0.25f;
    private Bitmap bgBitmap = null;
    private Bitmap prismBitmap = null;
    private String currentImageFile = "";

    private final Paint bgPaint = new Paint();
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dimPaint = new Paint();
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path wavePath = new Path();
    private LinearGradient gradient = null;
    private int lastW = 0, lastH = 0;

    private long startMs = SystemClock.uptimeMillis();
    private float animTick = 0f;
    private final float[][] stars = new float[40][5];
    private boolean starsInited = false;
    private boolean running = false;

    private final Runnable frameTask = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            animTick += 0.045f;
            invalidate();
            postDelayed(this, 55); // ~18fps gentle motion, very light on AC8317
        }
    };

    public BackgroundView(Context ctx) {
        super(ctx);
        wavePaint.setStyle(Paint.Style.FILL);
        starPaint.setStyle(Paint.Style.FILL);
    }

    public void configure(String mode, String c1, String c2, float dim, String imagePath) {
        this.mode = mode != null ? mode : "ocean";
        this.color1 = parseColorSafe(c1, Color.parseColor("#09111e"));
        this.color2 = parseColorSafe(c2, Color.parseColor("#13294b"));
        this.dimAlpha = Math.max(0f, Math.min(0.9f, dim));
        this.gradient = null;

        if (("image".equals(this.mode) || "image_blur_pan".equals(this.mode)) && imagePath != null && imagePath.length() > 0) {
            if (!imagePath.equals(currentImageFile)) {
                File f = new File(imagePath);
                if (f.exists()) {
                    if (bgBitmap != null) {
                        bgBitmap.recycle();
                        bgBitmap = null;
                    }
                    bgBitmap = BitmapFactory.decodeFile(f.getAbsolutePath());
                    currentImageFile = imagePath;
                }
            }
        } else {
            currentImageFile = "";
        }

        boolean shouldAnimate = "ocean".equals(this.mode) || "starfall".equals(this.mode)
                || "image_blur_pan".equals(this.mode) || "liquid_prism".equals(this.mode);
        if (shouldAnimate && !running) {
            running = true;
            removeCallbacks(frameTask);
            postDelayed(frameTask, 55);
        } else if (!shouldAnimate) {
            running = false;
            removeCallbacks(frameTask);
        }
        invalidate();
    }

    public void stopAnim() {
        running = false;
        removeCallbacks(frameTask);
    }

    public void resumeAnim() {
        boolean shouldAnimate = "ocean".equals(this.mode) || "starfall".equals(this.mode)
                || "image_blur_pan".equals(this.mode) || "liquid_prism".equals(this.mode);
        if (shouldAnimate && !running) {
            running = true;
            removeCallbacks(frameTask);
            postDelayed(frameTask, 55);
        }
    }

    private void initStars(int w, int h) {
        Random rnd = new Random(42);
        for (int i = 0; i < stars.length; i++) {
            stars[i][0] = rnd.nextFloat() * w;
            stars[i][1] = rnd.nextFloat() * h;
            stars[i][2] = 1.0f + rnd.nextFloat() * 2.2f;
            stars[i][3] = -0.5f - rnd.nextFloat() * 0.7f;
            stars[i][4] = 0.7f + rnd.nextFloat() * 1.3f;
        }
        starsInited = true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (("image".equals(mode) || "image_blur_pan".equals(mode)) && bgBitmap != null && !bgBitmap.isRecycled()) {
            float panX = 0f, panY = 0f, scale = 1.0f;
            if ("image_blur_pan".equals(mode)) {
                scale = 1.08f + 0.03f * (float) Math.sin(animTick * 0.18f);
                panX = 28f * (float) Math.sin(animTick * 0.13f);
                panY = 16f * (float) Math.cos(animTick * 0.11f);
            }
            float bw = bgBitmap.getWidth();
            float bh = bgBitmap.getHeight();
            float baseScale = Math.max(w / bw, h / bh) * scale;
            float dw = bw * baseScale;
            float dh = bh * baseScale;
            float left = (w - dw) / 2f + panX;
            float top = (h - dh) / 2f + panY;
            Rect dst = new Rect((int) left, (int) top, (int) (left + dw), (int) (top + dh));
            canvas.drawBitmap(bgBitmap, null, dst, bmpPaint);
        } else if ("liquid_prism".equals(mode)) {
            if (prismBitmap == null || prismBitmap.isRecycled()) {
                try {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inPreferredConfig = Bitmap.Config.RGB_565;
                    java.io.InputStream is = getContext().getAssets().open("liquid_water_bg.jpg");
                    prismBitmap = BitmapFactory.decodeStream(is, null, opts);
                    is.close();
                } catch (Exception ignored) {}
            }
            if (prismBitmap != null && !prismBitmap.isRecycled()) {
                float elapsedSec = (SystemClock.uptimeMillis() - startMs) / 1000.0f;
                float sc = 1.12f + 0.03f * (float) Math.sin(elapsedSec * 0.22f);
                float panX = 32f * (float) Math.sin(elapsedSec * 0.16f);
                float panY = 18f * (float) Math.cos(elapsedSec * 0.13f);
                float bw = prismBitmap.getWidth();
                float bh = prismBitmap.getHeight();
                float baseScale = Math.max(w / bw, h / bh) * sc;
                float dw = bw * baseScale;
                float dh = bh * baseScale;
                float left = (w - dw) / 2f + panX;
                float top = (h - dh) / 2f + panY;
                Rect dst = new Rect((int) left, (int) top, (int) (left + dw), (int) (top + dh));
                canvas.drawBitmap(prismBitmap, null, dst, bmpPaint);
            } else {
                canvas.drawColor(color1);
            }
        } else {
            if ("color".equals(mode) || "retro_grid".equals(mode)) {
                canvas.drawColor(color1);
            } else {
                if (gradient == null || lastW != w || lastH != h) {
                    lastW = w;
                    lastH = h;
                    gradient = new LinearGradient(0, 0, w, h, color1, color2, Shader.TileMode.CLAMP);
                }
                bgPaint.setShader(gradient);
                canvas.drawRect(0, 0, w, h, bgPaint);
            }

            if ("retro_grid".equals(mode)) {
                starPaint.setStyle(Paint.Style.STROKE);
                starPaint.setStrokeWidth(1f);
                starPaint.setColor(Color.argb(65, 115, 106, 90));
                float step = Math.max(12f, 16f * (w / 1024f));
                for (float gx = 0; gx <= w; gx += step) {
                    canvas.drawLine(gx, 0, gx, h, starPaint);
                }
                for (float gy = 0; gy <= h; gy += step) {
                    canvas.drawLine(0, gy, w, gy, starPaint);
                }
                starPaint.setStyle(Paint.Style.FILL);
            } else if ("ocean".equals(mode)) {
                // Original 3-wave close-stacked out-of-phase cluster, rising seamlessly at 600px / 60s (10 px/s)
                float sy = h / 600f;
                float elapsedSec = (SystemClock.uptimeMillis() - startMs) / 1000.0f;
                float phase = (elapsedSec * 10.0f) % 1000.0f;
                float bandH = 220.0f * sy;

                for (int pass = 0; pass < 2; pass++) {
                    float logicalGroupY = 660.0f - ((phase + pass * 500.0f) % 1000.0f);
                    float groupY = logicalGroupY * sy;
                    if (groupY + 84f * sy + bandH < -20f || groupY - 30f * sy > h + 20f) continue;

                    for (int layer = 0; layer < 3; layer++) {
                        float baseY = groupY + (layer * 42.0f) * sy;
                        float amp = (18.0f + layer * 7.0f) * sy;
                        float freq = 0.0045f - layer * 0.0008f;
                        float hSpeed = elapsedSec * (0.55f + layer * 0.22f) + layer * 1.4f;
                        float tailY = baseY + bandH;

                        wavePath.reset();
                        for (int x = 0; x <= w; x += 32) {
                            float y = baseY + (float) Math.sin(x * freq + hSpeed) * amp
                                    + (float) Math.cos(x * freq * 0.5f - hSpeed * 0.6f) * (amp * 0.4f);
                            if (x == 0) wavePath.moveTo(x, y);
                            else wavePath.lineTo(x, y);
                        }
                        wavePath.lineTo(w, tailY);
                        wavePath.lineTo(0, tailY);
                        wavePath.close();

                        int aTop = 24 + layer * 12;
                        int aMid = Math.round(aTop * 0.55f);
                        LinearGradient wg = new LinearGradient(
                                0, baseY - amp, 0, tailY,
                                new int[]{
                                        Color.argb(aTop, 56, 189, 248),
                                        Color.argb(aMid, 56, 189, 248),
                                        Color.argb(0, 56, 189, 248)
                                },
                                new float[]{0f, 0.55f, 1f},
                                Shader.TileMode.CLAMP
                        );
                        wavePaint.setShader(wg);
                        canvas.drawPath(wavePath, wavePaint);
                        wavePaint.setShader(null);
                    }
                }
            } else if ("starfall".equals(mode)) {
                if (!starsInited) initStars(w, h);
                for (int i = 0; i < stars.length; i++) {
                    stars[i][0] += stars[i][3];
                    stars[i][1] += stars[i][4];
                    if (stars[i][1] > h + 10 || stars[i][0] < -10) {
                        stars[i][0] = (float) Math.random() * (w + 140);
                        stars[i][1] = -8f;
                    }
                    int alpha = 110 + (i % 5) * 28;
                    starPaint.setColor(Color.argb(Math.min(255, alpha), 226, 232, 240));
                    canvas.drawCircle(stars[i][0], stars[i][1], stars[i][2], starPaint);
                }
            }
        }

        if (dimAlpha > 0.01f) {
            dimPaint.setColor(Color.argb((int) (dimAlpha * 255), 0, 0, 0));
            canvas.drawRect(0, 0, w, h, dimPaint);
        }
    }

    public static int parseColorSafe(String hex, int fallback) {
        try {
            if (hex != null && hex.startsWith("#")) return Color.parseColor(hex);
        } catch (Exception ignored) {}
        return fallback;
    }
}
