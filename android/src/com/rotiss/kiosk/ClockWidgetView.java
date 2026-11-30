package com.rotiss.kiosk;

import android.content.Context;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.util.Calendar;

public class ClockWidgetView extends View {
    private String style = "flip";
    private int cardBgColor = Color.parseColor("#0f172a");
    private float flipOpacity = 0.78f;
    private boolean neumorph = false;
    private boolean retro = false;
    private boolean liquidGlass = false;
    private int textColor = Color.WHITE;
    private int accentColor = Color.parseColor("#38bdf8");
    private Typeface typeface = Typeface.SANS_SERIF;
    private float fontScale = 1.0f;
    private boolean showSeconds = true;
    private boolean use24h = true;
    private boolean showLunar = true;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final android.graphics.Rect digitBounds = new android.graphics.Rect();
    private final Camera camera = new Camera();
    private final Matrix camMatrix = new Matrix();

    private int prevHour = -1, prevMin = -1, prevSec = -1;
    private int curHour = -1, curMin = -1, curSec = -1;
    private long flipStartH = 0, flipStartM = 0, flipStartS = 0;
    private static final long FLIP_DURATION_MS = 460L;

    private static final String[] DOW_VI = {
        "Chủ Nhật", "Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy"
    };

    private boolean running = false;
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            invalidate();
            long nowMs = SystemClock.uptimeMillis();
            boolean animating = "flip".equals(style) && (
                    (nowMs - flipStartH < FLIP_DURATION_MS)
                    || (nowMs - flipStartM < FLIP_DURATION_MS)
                    || (showSeconds && (nowMs - flipStartS < FLIP_DURATION_MS))
            );
            if (animating) {
                postDelayed(this, 24);
            } else {
                long msIntoSec = System.currentTimeMillis() % 1000L;
                postDelayed(this, Math.max(40L, 1005L - msIntoSec));
            }
        }
    };

    public ClockWidgetView(Context ctx) {
        super(ctx);
    }

    public void setNeumorph(boolean neu) {
        this.neumorph = neu;
        invalidate();
    }

    public void setRetro(boolean r) {
        this.retro = r;
        invalidate();
    }

    public void setLiquidGlass(boolean lg) {
        this.liquidGlass = lg;
        invalidate();
    }

    public void configure(String style, int bgColor, float bgOpacity, float flipOpacity,
                          int textColor, int accentColor, String fontFam, float fontScale,
                          boolean showSeconds, boolean use24h, boolean showLunar) {
        this.style = style != null ? style : "flip";
        this.cardBgColor = bgColor;
        this.flipOpacity = Math.max(0f, Math.min(1f, flipOpacity));
        this.textColor = textColor;
        this.accentColor = accentColor;
        this.fontScale = fontScale > 0.2f ? fontScale : 1.0f;
        this.showSeconds = showSeconds;
        this.use24h = use24h;
        this.showLunar = showLunar;
        if ("serif".equals(fontFam)) this.typeface = Typeface.SERIF;
        else if ("mono".equals(fontFam)) this.typeface = Typeface.MONOSPACE;
        else this.typeface = Typeface.SANS_SERIF;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        removeCallbacks(ticker);
        post(ticker);
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }

    private String pad2(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        Calendar cal = Calendar.getInstance();
        int hour = use24h ? cal.get(Calendar.HOUR_OF_DAY) : (cal.get(Calendar.HOUR) == 0 ? 12 : cal.get(Calendar.HOUR));
        int min = cal.get(Calendar.MINUTE);
        int sec = cal.get(Calendar.SECOND);

        long nowMs = SystemClock.uptimeMillis();
        if (curHour == -1) {
            curHour = prevHour = hour;
            curMin = prevMin = min;
            curSec = prevSec = sec;
        } else {
            if (hour != curHour) { prevHour = curHour; curHour = hour; flipStartH = nowMs; }
            if (min != curMin) { prevMin = curMin; curMin = min; flipStartM = nowMs; }
            if (sec != curSec) { prevSec = curSec; curSec = sec; flipStartS = nowMs; }
        }

        if ("analog".equals(style)) {
            float cx = w / 2f;
            float cy = h / 2f;
            float r = Math.min(w * 0.44f, h * 0.44f) * Math.min(1.15f, fontScale);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.5f);
            paint.setColor(accentColor);
            paint.setAlpha(210);
            canvas.drawCircle(cx, cy, r, paint);

            paint.setStrokeWidth(2f);
            paint.setColor(textColor);
            paint.setAlpha(140);
            for (int i = 0; i < 12; i++) {
                double a = Math.toRadians(i * 30.0);
                float r1 = r * 0.86f;
                float r2 = r * 0.95f;
                canvas.drawLine(cx + (float) Math.sin(a) * r1, cy - (float) Math.cos(a) * r1,
                        cx + (float) Math.sin(a) * r2, cy - (float) Math.cos(a) * r2, paint);
            }

            double hAng = Math.toRadians((cal.get(Calendar.HOUR) + min / 60.0) * 30.0);
            double mAng = Math.toRadians((min + sec / 60.0) * 6.0);
            double sAng = Math.toRadians(sec * 6.0);

            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(textColor);
            paint.setAlpha(255);
            paint.setStrokeWidth(5f);
            canvas.drawLine(cx, cy, cx + (float) Math.sin(hAng) * r * 0.52f, cy - (float) Math.cos(hAng) * r * 0.52f, paint);

            paint.setStrokeWidth(3.2f);
            canvas.drawLine(cx, cy, cx + (float) Math.sin(mAng) * r * 0.76f, cy - (float) Math.cos(mAng) * r * 0.76f, paint);

            if (showSeconds) {
                paint.setColor(accentColor);
                paint.setStrokeWidth(1.8f);
                canvas.drawLine(cx, cy, cx + (float) Math.sin(sAng) * r * 0.84f, cy - (float) Math.cos(sAng) * r * 0.84f, paint);
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(accentColor);
            canvas.drawCircle(cx, cy, 4.5f, paint);
            return;
        }

        if ("digital".equals(style)) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
            float mainSize = Math.min(h * 0.56f, w * 0.22f) * fontScale;
            paint.setTextSize(mainSize);
            paint.setColor(textColor);

            String hm = pad2(hour) + ":" + pad2(min);
            Paint.FontMetrics fmD = paint.getFontMetrics();
            float baseY = h / 2f - (fmD.ascent + fmD.descent) / 2f;
            if (showSeconds) {
                String full = hm + ":" + pad2(sec);
                float hmW = paint.measureText(hm + ":");
                float totalW = paint.measureText(full);
                float startX = (w - totalW) / 2f;

                paint.setTextAlign(Paint.Align.LEFT);
                paint.setColor(textColor);
                canvas.drawText(hm + ":", startX, baseY, paint);

                paint.setColor(accentColor);
                canvas.drawText(pad2(sec), startX + hmW, baseY, paint);
            } else {
                canvas.drawText(hm, w / 2f, baseY, paint);
            }
            return;
        }

        // Default: True 3D Flip Clock with 3 equal-sized cards (HH : MM : SS)
        float footerReserve = 10f;
        int numCards = showSeconds ? 3 : 2;
        int numColons = showSeconds ? 2 : 1;
        float gap = Math.max(4f, w * 0.018f);
        float colonW = Math.max(8f, w * 0.032f);
        float cardW = Math.min(w * 0.27f, (h - footerReserve) * 0.92f) * Math.min(1.15f, fontScale);
        float cardH = cardW * 0.90f;
        float totalW = cardW * numCards + colonW * numColons + gap * (numCards + numColons - 1);
        if (totalW > w - 20f) {
            float k = (w - 20f) / totalW;
            cardW *= k; cardH *= k; gap *= k; colonW *= k;
            totalW = w - 20f;
        }
        if (cardH > h - 18f) {
            float k = (h - 18f) / cardH;
            cardW *= k; cardH *= k;
            totalW = cardW * numCards + colonW * numColons + gap * (numCards + numColons - 1);
        }

        float startX = (w - totalW) / 2f;
        float topY = (h - cardH) / 2f;

        float progH = Math.min(1f, Math.max(0f, (nowMs - flipStartH) / (float) FLIP_DURATION_MS));
        float progM = Math.min(1f, Math.max(0f, (nowMs - flipStartM) / (float) FLIP_DURATION_MS));
        float progS = Math.min(1f, Math.max(0f, (nowMs - flipStartS) / (float) FLIP_DURATION_MS));

        drawAnimatedFlipCard(canvas, startX, topY, cardW, cardH, pad2(prevHour), pad2(curHour), progH, textColor, Color.rgb(249, 115, 22));
        drawColon(canvas, startX + cardW + gap + colonW / 2f, topY, cardH);

        float minX = startX + cardW + gap * 2 + colonW;
        drawAnimatedFlipCard(canvas, minX, topY, cardW, cardH, pad2(prevMin), pad2(curMin), progM, textColor, Color.rgb(59, 130, 246));

        if (showSeconds) {
            drawColon(canvas, minX + cardW + gap + colonW / 2f, topY, cardH);
            float secX = minX + cardW + gap * 2 + colonW;
            drawAnimatedFlipCard(canvas, secX, topY, cardW, cardH, pad2(prevSec), pad2(curSec), progS, accentColor, Color.rgb(20, 184, 166));

            if (progH < 1f || progM < 1f || progS < 1f) {
                removeCallbacks(ticker);
                postDelayed(ticker, 24);
            }
        } else if (progH < 1f || progM < 1f) {
            removeCallbacks(ticker);
            postDelayed(ticker, 24);
        }
    }

    private void drawColon(Canvas canvas, float cx, float topY, float cardH) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor((retro || liquidGlass) ? (liquidGlass ? Color.rgb(15, 23, 42) : Color.rgb(36, 32, 25)) : (neumorph ? Color.rgb(100, 112, 130) : textColor));
        paint.setAlpha((neumorph || retro || liquidGlass) ? 230 : 185);
        paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(cardH * 0.52f);
        canvas.drawText(":", cx, topY + cardH * 0.65f, paint);
        paint.setAlpha(255);
    }

    private void drawCardHalf(Canvas canvas, float x, float y, float w, float h, String txt, int numColor, boolean topHalf, float shadeAlpha, float textOpacity, boolean drawBg) {
        float midY = y + h / 2f;
        canvas.save();
        if (topHalf) {
            canvas.clipRect(x, y, x + w, midY);
        } else {
            canvas.clipRect(x, midY, x + w, y + h);
        }
        rect.set(x, y, x + w, y + h);
        float crRad = retro ? 2f : (liquidGlass ? 18f : 13f);
        int baseAlpha = (neumorph || retro) ? 255 : (liquidGlass ? 120 : Math.round(flipOpacity * 240f));
        if (drawBg && baseAlpha > 2) {
            if (liquidGlass) {
                cardPaint.setColor(topHalf ? Color.argb(128, 255, 255, 255) : Color.argb(82, 226, 238, 252));
            } else if (retro) {
                cardPaint.setColor(topHalf ? Color.rgb(220, 212, 195) : Color.rgb(207, 198, 179));
            } else if (neumorph) {
                cardPaint.setColor(topHalf ? Color.rgb(238, 240, 244) : Color.rgb(227, 230, 238));
            } else {
                int cr = Color.red(cardBgColor);
                int cg = Color.green(cardBgColor);
                int cb = Color.blue(cardBgColor);
                int halfAlpha = topHalf ? baseAlpha : Math.min(248, Math.round(baseAlpha * 1.12f));
                if (!topHalf) {
                    cr = Math.round(cr * 0.78f);
                    cg = Math.round(cg * 0.78f);
                    cb = Math.round(cb * 0.78f);
                }
                cardPaint.setColor(Color.argb(halfAlpha, cr, cg, cb));
            }
            canvas.drawRoundRect(rect, crRad, crRad, cardPaint);
        }

        int tAlpha = Math.max(0, Math.min(255, Math.round(textOpacity * 255f)));
        if (tAlpha > 4) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(h * 0.62f);
            paint.setColor(Color.argb(tAlpha, Color.red(numColor), Color.green(numColor), Color.blue(numColor)));
            // Align baseline using actual ink bounds of "00" so 0/8 are split dead-center by hinge line
            paint.getTextBounds("00", 0, 2, digitBounds);
            float textY = y + h / 2f - (digitBounds.top + digitBounds.bottom) / 2f;
            canvas.drawText(txt, x + w / 2f, textY, paint);
        }

        if (drawBg && shadeAlpha > 0.01f && baseAlpha > 8) {
            int sAlpha = Math.min(200, Math.round(shadeAlpha * ((neumorph || retro || liquidGlass) ? 75f : 255f * (baseAlpha / 240f))));
            shadePaint.setColor(retro ? Color.argb(sAlpha, 36, 32, 25) : ((neumorph || liquidGlass) ? Color.argb(sAlpha, 148, 160, 178) : Color.argb(sAlpha, 0, 0, 0)));
            canvas.drawRoundRect(rect, crRad, crRad, shadePaint);
        }
        canvas.restore();
    }

    private void drawAnimatedFlipCard(Canvas canvas, float x, float y, float w, float h, String prevTxt, String curTxt, float progress, int numColor, int glowColor) {
        float cx = x + w / 2f;
        float midY = y + h / 2f;
        boolean glass = (!neumorph && !retro && flipOpacity < 0.75f) || liquidGlass;

        if (neumorph) {
            WidgetCards.drawNeumorphBox(canvas, cardPaint, rect, x, y, x + w, y + h, 14f, false);
        } else if (retro) {
            rect.set(x + 3f, y + 3f, x + w + 3f, y + h + 3f);
            cardPaint.setColor(Color.argb(42, 36, 32, 25));
            canvas.drawRect(rect, cardPaint);
        }

        if (progress >= 1f || prevTxt.equals(curTxt)) {
            drawCardHalf(canvas, x, y, w, h, curTxt, numColor, true, 0f, 1f, !liquidGlass);
            drawCardHalf(canvas, x, y, w, h, curTxt, numColor, false, 0f, 1f, !liquidGlass);
        } else {
            float topRevealAlpha = glass ? (progress < 0.5f ? Math.min(1f, progress * 2f) : 1f) : 1f;
            float botRemainAlpha = glass ? (progress < 0.5f ? 1f : Math.max(0f, 1f - (progress - 0.5f) * 2f)) : 1f;
            drawCardHalf(canvas, x, y, w, h, curTxt, numColor, true, 0f, topRevealAlpha, !liquidGlass);
            drawCardHalf(canvas, x, y, w, h, prevTxt, numColor, false, 0f, botRemainAlpha, !liquidGlass);

            // Animated 3D flap pivoting around center hinge (midY)
            canvas.save();
            camera.save();
            if (progress < 0.5f) {
                float p = progress * 2f; // 0 -> 1
                float angle = -90f * p;
                camera.rotateX(angle);
                camera.getMatrix(camMatrix);
                camMatrix.preTranslate(-cx, -midY);
                camMatrix.postTranslate(cx, midY);
                canvas.concat(camMatrix);
                drawCardHalf(canvas, x, y, w, h, prevTxt, numColor, true, 0.35f * p, glass ? (1f - 0.85f * p) : 1f, !glass);
            } else {
                float p = (progress - 0.5f) * 2f; // 0 -> 1
                float angle = 90f * (1f - p);
                camera.rotateX(angle);
                camera.getMatrix(camMatrix);
                camMatrix.preTranslate(-cx, -midY);
                camMatrix.postTranslate(cx, midY);
                canvas.concat(camMatrix);
                drawCardHalf(canvas, x, y, w, h, curTxt, numColor, false, 0.30f * (1f - p), glass ? (0.2f + 0.8f * p) : 1f, !glass);
            }
            camera.restore();
            canvas.restore();
        }

        // Center hinge line + subtle card border scaled for translucent/transparent/neumorph/retro/liquid look
        if (liquidGlass) {
            linePaint.setColor(Color.argb(36, 15, 23, 42));
            linePaint.setStrokeWidth(1.0f);
            canvas.drawLine(x + 6f, midY, x + w - 6f, midY, linePaint);
        } else if (retro) {
            WidgetCards.drawDottedRule(canvas, linePaint, x + 3f, x + w - 3f, midY, Color.argb(170, 36, 32, 25));
            rect.set(x, y, x + w, y + h);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f);
            paint.setColor(Color.rgb(36, 32, 25));
            canvas.drawRect(rect, paint);
        } else if (neumorph) {
            linePaint.setColor(Color.argb(145, 148, 160, 178));
            linePaint.setStrokeWidth(1.8f);
            canvas.drawLine(x + 3f, midY, x + w - 3f, midY, linePaint);
            linePaint.setColor(Color.argb(215, 255, 255, 255));
            linePaint.setStrokeWidth(1.1f);
            canvas.drawLine(x + 3f, midY + 1.6f, x + w - 3f, midY + 1.6f, linePaint);

            rect.set(x, y, x + w, y + h);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.2f);
            paint.setColor(Color.argb(185, 255, 255, 255));
            canvas.drawRoundRect(rect, 14f, 14f, paint);
        } else {
            linePaint.setColor(Color.argb(Math.round(55f + flipOpacity * 135f), 0, 0, 0));
            linePaint.setStrokeWidth(flipOpacity < 0.1f ? 1.2f : 2.2f);
            canvas.drawLine(x + 2f, midY, x + w - 2f, midY, linePaint);

            rect.set(x, y, x + w, y + h);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.1f);
            paint.setColor(Color.argb(Math.round(24f + flipOpacity * 24f), 255, 255, 255));
            canvas.drawRoundRect(rect, 13f, 13f, paint);
        }
    }

    private void drawDateFooter(Canvas canvas, String dateText, int w, float y) {
        int h = getHeight();
        float fs = Math.max(10f, Math.min(24f, h * 0.082f * fontScale));
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface((retro || liquidGlass) ? Typeface.create(typeface, Typeface.BOLD) : typeface);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(fs);
        paint.setColor(retro ? Color.rgb(36, 32, 25) : (liquidGlass ? Color.rgb(15, 23, 42) : (neumorph ? Color.rgb(100, 112, 130) : textColor)));
        paint.setAlpha((retro || liquidGlass) ? 230 : (neumorph ? 245 : 220));
        canvas.drawText(retro ? dateText.toUpperCase() : dateText, w / 2f, y, paint);
        paint.setAlpha(255);
    }
}
