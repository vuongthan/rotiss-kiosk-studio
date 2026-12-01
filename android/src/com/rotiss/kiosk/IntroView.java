package com.rotiss.kiosk;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

/**
 * Welcome intro: a glowing wireframe "orb" (spherical spiral) that spins once,
 * fading green -> teal -> blue on black, then fades out and removes itself.
 * Styled after a neon loading-orb motion graphic. Shown only on cold start.
 */
public class IntroView extends View {

    public interface OnFinish { void onFinish(); }

    private static final long DURATION_MS = 2800L;
    private static final int POINTS = 150;
    private static final int TURNS = 7;
    private static final int FRAME_MS = 28;

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[] px = new float[POINTS];
    private final float[] py = new float[POINTS];

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long startTime;
    private int cx, cy;
    private float radius;
    private boolean finished = false;
    private OnFinish listener;

    private final Runnable ticker = new Runnable() {
        @Override public void run() { invalidate(); }
    };

    public IntroView(Context ctx) {
        super(ctx);
        // BlurMaskFilter needs a software layer to render on API 19 hardware canvas.
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setBackgroundColor(Color.BLACK);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(2.2f);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeWidth(7.0f);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);
        glowPaint.setMaskFilter(new BlurMaskFilter(14f, BlurMaskFilter.Blur.NORMAL));

        startTime = SystemClock.uptimeMillis();
    }

    public void setOnFinish(OnFinish l) { this.listener = l; }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        cx = w / 2;
        cy = h / 2;
        radius = Math.min(w, h) * 0.30f;
        // green (bottom-left) -> teal -> blue (top-right), matching the reference
        LinearGradient lg = new LinearGradient(
                cx - radius, cy + radius, cx + radius, cy - radius,
                new int[]{0xFF37FF8B, 0xFF26E0C8, 0xFF2E7DF6}, null, Shader.TileMode.CLAMP);
        linePaint.setShader(lg);
        glowPaint.setShader(lg);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float elapsed = (now - startTime) / (float) DURATION_MS;
        canvas.drawColor(Color.BLACK);

        float alpha;
        if (elapsed < 0.18f) alpha = elapsed / 0.18f;
        else if (elapsed < 0.72f) alpha = 1f;
        else alpha = Math.max(0f, 1f - (elapsed - 0.72f) / 0.28f);
        int a = (int) (alpha * 255);

        if (a > 0 && radius > 0) {
            float spin = (now - startTime) / 1000f;
            drawSpiral(canvas, spin, 1, a);
            drawSpiral(canvas, -spin * 0.8f + 1.6f, -1, (int) (a * 0.6f));
        }

        if (elapsed >= 1f) {
            if (!finished) {
                finished = true;
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (listener != null) listener.onFinish();
                    }
                });
            }
            return;
        }
        handler.postDelayed(ticker, FRAME_MS);
    }

    private void drawSpiral(Canvas c, float yaw, int dir, int alpha) {
        if (alpha <= 0) return;
        final float tilt = 0.52f;
        float cosY = (float) Math.cos(yaw), sinY = (float) Math.sin(yaw);
        float cosT = (float) Math.cos(tilt), sinT = (float) Math.sin(tilt);
        for (int i = 0; i < POINTS; i++) {
            float t = i / (float) (POINTS - 1);
            float phi = (float) Math.acos(1f - 2f * t);
            float theta = dir * t * TURNS * (float) (2 * Math.PI);
            float sx = (float) (Math.sin(phi) * Math.cos(theta));
            float sy = (float) Math.cos(phi);
            float sz = (float) (Math.sin(phi) * Math.sin(theta));
            float rx = sx * cosY + sz * sinY;      // rotate around Y
            float rz = -sx * sinY + sz * cosY;
            float ry = sy * cosT - rz * sinT;       // tilt around X
            px[i] = cx + rx * radius;
            py[i] = cy + ry * radius;
        }
        path.reset();
        path.moveTo(px[0], py[0]);
        for (int i = 1; i < POINTS; i++) path.lineTo(px[i], py[i]);

        glowPaint.setAlpha((int) (alpha * 0.5f));
        c.drawPath(path, glowPaint);
        linePaint.setAlpha(alpha);
        c.drawPath(path, linePaint);
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }
}
