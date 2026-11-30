package com.rotiss.kiosk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

public class LunarMonthView extends View {
    private String style = "month_lunar";
    private int textColor = Color.WHITE;
    private int accentColor = Color.parseColor("#38bdf8");
    private Typeface typeface = Typeface.SANS_SERIF;
    private float fontScale = 1.0f;
    private boolean showLunar = true;
    private boolean neumorph = false;
    private boolean retro = false;
    private boolean liquidGlass = false;
    private boolean weeklyShowMonth = false;
    private int pressedZone = 0;
    private String firstTodoNote = "";
    private Runnable onNewEventListener;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF segWeeklyRect = new RectF();
    private final RectF segMonthlyRect = new RectF();
    private final RectF gearBtnRect = new RectF();
    private final RectF newBtnRect = new RectF();
    private final Path arcPath = new Path();
    private final Path arcRimTop = new Path();
    private final Path arcRimBot = new Path();
    private LinearGradient bandGrad;
    private LinearGradient rimGrad;
    private int lastArcW = -1;
    private boolean lastArcRetro = false;
    private boolean lastArcLight = false;

    private static final String[] DOW_SHORT = {"T2", "T3", "T4", "T5", "T6", "T7", "CN"};
    private static final String[] DOW_CAL = {"CN", "T2", "T3", "T4", "T5", "T6", "T7"};
    private static final String[] DOW_VI = {"Chủ Nhật", "Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy"};
    private static final int[] EDGE_ALPHA = {92, 198, 244, 255, 244, 198, 92};

    public LunarMonthView(Context ctx) {
        super(ctx);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(2.4f);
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

    public void setTodos(JSONArray todos) {
        String note = "";
        if (todos != null && todos.length() > 0) {
            JSONObject picked = null;
            for (int i = 0; i < todos.length(); i++) {
                JSONObject item = todos.optJSONObject(i);
                if (item != null && !item.optBoolean("done", false)) {
                    picked = item;
                    break;
                }
            }
            if (picked == null) picked = todos.optJSONObject(0);
            if (picked != null) {
                String t = picked.optString("time", "");
                String tx = picked.optString("text", "");
                note = (t.length() > 0 ? t + " " : "") + tx;
            }
        }
        this.firstTodoNote = note;
        invalidate();
    }

    public void setOnNewEventListener(Runnable listener) {
        this.onNewEventListener = listener;
    }

    public void configure(String style, int textColor, int accentColor, String fontFam, float fontScale, boolean showLunar) {
        this.style = style != null ? style : "month_lunar";
        this.textColor = textColor;
        this.accentColor = accentColor;
        this.fontScale = fontScale > 0.2f ? fontScale : 1.0f;
        this.showLunar = showLunar;
        if ("serif".equals(fontFam)) this.typeface = Typeface.SERIF;
        else if ("mono".equals(fontFam)) this.typeface = Typeface.MONOSPACE;
        else this.typeface = Typeface.SANS_SERIF;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!"weekly_arc".equals(style)) {
            return super.onTouchEvent(event);
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return super.onTouchEvent(event);

        float k = Math.max(0.58f, Math.min(w / 460f, h / 420f)) * fontScale;
        float pad = Math.max(14f, Math.round(20f * k));
        float pillH = Math.max(32f, Math.round(44f * k));
        float gapTop = Math.round(10f * k);
        float pillRight = w - pad - pillH - gapTop;
        float pillMidX = (pad + pillRight) / 2f;
        float gearCutX = w - pad - pillH - gapTop * 0.5f;
        float topHitBottom = pad + pillH + 22f;
        float footH = Math.max(30f, Math.round(38f * k));
        float footHitTop = h - pad - footH - 18f;

        int act = event.getActionMasked();
        float x = event.getX();
        float y = event.getY();

        if (act == MotionEvent.ACTION_DOWN) {
            pressedZone = 0;
            if (y <= topHitBottom) {
                if (x < pillMidX) pressedZone = 1;
                else if (x < gearCutX) pressedZone = 2;
                else pressedZone = 3;
                return true;
            }
            if (y >= footHitTop) {
                pressedZone = 4;
                return true;
            }
        } else if (act == MotionEvent.ACTION_CANCEL) {
            pressedZone = 0;
        } else if (act == MotionEvent.ACTION_UP) {
            int zone = pressedZone;
            pressedZone = 0;
            if (zone != 0 && x >= -24f && x <= w + 24f && y >= -24f && y <= h + 24f) {
                playSoundEffect(android.view.SoundEffectConstants.CLICK);
                if (zone == 1) {
                    if (weeklyShowMonth) {
                        weeklyShowMonth = false;
                        invalidate();
                    }
                    return true;
                }
                if (zone == 2) {
                    if (!weeklyShowMonth) {
                        weeklyShowMonth = true;
                        invalidate();
                    }
                    return true;
                }
                if (zone == 3) {
                    showLunar = !showLunar;
                    invalidate();
                    return true;
                }
                if (zone == 4) {
                    if (onNewEventListener != null) onNewEventListener.run();
                    return true;
                }
            }
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        Calendar now = Calendar.getInstance();
        int year = now.get(Calendar.YEAR);
        int month = now.get(Calendar.MONTH) + 1;
        int today = now.get(Calendar.DAY_OF_MONTH);
        int dowToday = now.get(Calendar.DAY_OF_WEEK);
        int[] lunarToday = LunarCalendar.solarToLunar(today, month, year);

        if ("weekly_arc".equals(style)) {
            drawWeeklyArc(canvas, w, h, now, year, month, today, lunarToday);
            return;
        }

        if ("today_card".equals(style)) {
            int wkndRed = getWeekendRed(textColor);
            boolean isWknd = (dowToday == Calendar.SATURDAY || dowToday == Calendar.SUNDAY);
            paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(accentColor);
            paint.setTextSize(16f * fontScale);
            canvas.drawText("THÁNG " + month + " / " + year, w / 2f, h * 0.22f, paint);

            paint.setColor(isWknd ? wkndRed : textColor);
            paint.setTextSize(Math.min(h * 0.42f, 96f) * fontScale);
            canvas.drawText(String.valueOf(today), w / 2f, h * 0.58f, paint);

            paint.setTextSize(18f * fontScale);
            canvas.drawText(DOW_VI[dowToday - 1], w / 2f, h * 0.74f, paint);

            paint.setTypeface(typeface);
            paint.setColor(accentColor);
            paint.setTextSize(15f * fontScale);
            canvas.drawText("Âm lịch: " + lunarToday[0] + " tháng " + lunarToday[1] + " (" + lunarToday[2] + ")", w / 2f, h * 0.88f, paint);
            return;
        }

        float pad = Math.max(8f, Math.min(20f, Math.min(w, h) * 0.032f));
        float titleSize = Math.max(12f, Math.min(28f, Math.min(w * 0.042f, h * 0.056f) * fontScale));
        float badgeSize = Math.max(10f, Math.min(20f, titleSize * 0.7f));
        // Header
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor((retro || liquidGlass) ? (liquidGlass ? Color.rgb(15, 23, 42) : Color.rgb(36, 32, 25)) : accentColor);
        paint.setTextSize(titleSize);
        canvas.drawText("THÁNG " + month + " / " + year, pad, pad + titleSize, paint);

        paint.setTypeface(typeface);
        paint.setTextAlign(Paint.Align.RIGHT);
        String lunarBadgeText = "Âm lịch: " + lunarToday[0] + "/" + lunarToday[1];
        paint.setTextSize(badgeSize);
        if (liquidGlass) {
            float bw = paint.measureText(lunarBadgeText) + 22f;
            float bh = badgeSize + 10f;
            rect.set(w - pad - bw, pad + titleSize - badgeSize - 3f, w - pad, pad + titleSize + 5f);
            cellPaint.setStyle(Paint.Style.FILL);
            cellPaint.setColor(Color.argb(175, 207, 250, 254));
            canvas.drawRoundRect(rect, bh / 2f, bh / 2f, cellPaint);
            borderPaint.setStrokeWidth(1.3f);
            borderPaint.setColor(Color.argb(230, 255, 255, 255));
            canvas.drawRoundRect(rect, bh / 2f, bh / 2f, borderPaint);
            paint.setColor(Color.rgb(15, 23, 42));
            canvas.drawText(lunarBadgeText, w - pad - 11f, pad + titleSize - 1f, paint);
        } else if (neumorph) {
            float bw = paint.measureText(lunarBadgeText) + 22f;
            float bh = badgeSize + 10f;
            WidgetCards.drawNeumorphBox(canvas, cellPaint, rect, w - pad - bw, pad + titleSize - badgeSize - 3f, w - pad, pad + titleSize + 5f, bh / 2f, true);
            paint.setColor(Color.rgb(51, 65, 85));
            canvas.drawText(lunarBadgeText, w - pad - 11f, pad + titleSize - 1f, paint);
        } else if (retro) {
            String rBadge = "ÂM: " + lunarToday[0] + "/" + lunarToday[1];
            float bw = paint.measureText(rBadge) + 16f;
            rect.set(w - pad - bw, pad + titleSize - badgeSize - 2f, w - pad, pad + titleSize + 4f);
            cellPaint.setStyle(Paint.Style.FILL);
            cellPaint.setColor(Color.rgb(216, 208, 191));
            canvas.drawRect(rect, cellPaint);
            borderPaint.setStrokeWidth(1.5f);
            borderPaint.setColor(Color.rgb(36, 32, 25));
            canvas.drawRect(rect, borderPaint);
            paint.setColor(Color.rgb(36, 32, 25));
            canvas.drawText(rBadge, w - pad - 8f, pad + titleSize - 1f, paint);
            WidgetCards.drawDottedRule(canvas, paint, pad, w - pad, pad + titleSize + 10f, Color.argb(145, 36, 32, 25));
        } else {
            paint.setColor(textColor);
            paint.setAlpha(220);
            canvas.drawText(lunarBadgeText, w - pad, pad + titleSize - 1f, paint);
            paint.setAlpha(255);
        }

        float gridTop = pad + titleSize + 10f;
        drawMonthGrid(canvas, pad, gridTop, w - pad * 2f, h - gridTop - pad, year, month, today);
    }

    private void drawWeeklyArc(Canvas canvas, int w, int h, Calendar now, int year, int month, int today, int[] lunarToday) {
        float k = Math.max(0.58f, Math.min(w / 460f, h / 420f)) * fontScale;
        float pad = Math.max(14f, Math.round(20f * k));
        boolean lightUi = liquidGlass || neumorph;
        int fg = retro ? Color.rgb(36, 32, 25) : (lightUi ? Color.rgb(15, 23, 42) : textColor);

        // 1. Top Segmented Pill ("Weekly" | "Monthly") + Lunar Circle Badge
        float pillH = Math.max(32f, Math.round(44f * k));
        float pillTop = pad;
        float gearD = pillH;
        float gapTop = Math.round(10f * k);
        float pillRight = w - pad - gearD - gapTop;
        float pillW = Math.max(120f, pillRight - pad);

        rect.set(pad, pillTop, pillRight, pillTop + pillH);
        cellPaint.setShader(null);
        cellPaint.setStyle(Paint.Style.FILL);
        cellPaint.setColor(retro ? Color.rgb(216, 208, 191)
                : (lightUi ? Color.argb(95, 255, 255, 255) : Color.argb(38, 255, 255, 255)));
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, cellPaint);
        borderPaint.setShader(null);
        borderPaint.setStrokeWidth(1.2f);
        borderPaint.setColor(retro ? Color.rgb(36, 32, 25)
                : (lightUi ? Color.argb(195, 255, 255, 255) : Color.argb(65, 255, 255, 255)));
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, borderPaint);

        float segPad = 4f;
        float halfW = (pillW - segPad * 2f) / 2f;
        segWeeklyRect.set(pad + segPad, pillTop + segPad, pad + segPad + halfW, pillTop + pillH - segPad);
        segMonthlyRect.set(pad + segPad + halfW, pillTop + segPad, pillRight - segPad, pillTop + pillH - segPad);

        RectF activeSeg = weeklyShowMonth ? segMonthlyRect : segWeeklyRect;
        cellPaint.setColor(retro ? Color.rgb(36, 32, 25) : Color.WHITE);
        canvas.drawRoundRect(activeSeg, (pillH - segPad * 2f) / 2f, (pillH - segPad * 2f) / 2f, cellPaint);

        float tabFs = Math.max(11f, Math.round(14.5f * k));
        paint.setShader(null);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(tabFs);
        Paint.FontMetrics fmTab = paint.getFontMetrics();
        float tabBaseY = pillTop + pillH / 2f - (fmTab.ascent + fmTab.descent) / 2f;

        paint.setTypeface(Typeface.create(typeface, !weeklyShowMonth ? Typeface.BOLD : Typeface.NORMAL));
        paint.setColor(!weeklyShowMonth ? (retro ? Color.rgb(206, 197, 179) : Color.rgb(15, 23, 42)) : fg);
        paint.setAlpha(!weeklyShowMonth ? 255 : 195);
        canvas.drawText("Weekly", segWeeklyRect.centerX(), tabBaseY, paint);

        paint.setTypeface(Typeface.create(typeface, weeklyShowMonth ? Typeface.BOLD : Typeface.NORMAL));
        paint.setColor(weeklyShowMonth ? (retro ? Color.rgb(206, 197, 179) : Color.rgb(15, 23, 42)) : fg);
        paint.setAlpha(weeklyShowMonth ? 255 : 195);
        canvas.drawText("Monthly", segMonthlyRect.centerX(), tabBaseY, paint);
        paint.setAlpha(255);

        // Top-right circular Lunar / Settings badge (vector drawn — avoids missing Unicode glyphs on Android 4.2)
        gearBtnRect.set(w - pad - gearD, pillTop, w - pad, pillTop + gearD);
        cellPaint.setColor(retro ? Color.rgb(216, 208, 191)
                : (lightUi ? Color.argb(110, 255, 255, 255) : Color.argb(38, 255, 255, 255)));
        canvas.drawRoundRect(gearBtnRect, gearD / 2f, gearD / 2f, cellPaint);
        canvas.drawRoundRect(gearBtnRect, gearD / 2f, gearD / 2f, borderPaint);
        float gx = gearBtnRect.centerX();
        float gy = gearBtnRect.centerY();
        float gr = gearD * 0.22f;
        paint.setColor(fg);
        borderPaint.setShader(null);
        if (showLunar) {
            // Crisp vector crescent moon using an outer ring + overlapping offset punch? Simpler: saveLayer or clean star+crescent arc
            borderPaint.setColor(fg);
            borderPaint.setStrokeWidth(2.2f);
            rect.set(gx - gr, gy - gr, gx + gr, gy + gr);
            canvas.drawArc(rect, 35f, 235f, false, borderPaint);
            arcPath.reset();
            arcPath.moveTo(gx + (float) (gr * Math.cos(Math.toRadians(35))), gy + (float) (gr * Math.sin(Math.toRadians(35))));
            arcPath.quadTo(gx - gr * 0.1f, gy + gr * 0.1f,
                    gx + (float) (gr * Math.cos(Math.toRadians(270))), gy + (float) (gr * Math.sin(Math.toRadians(270))));
            canvas.drawPath(arcPath, borderPaint);
        } else {
            borderPaint.setColor(fg);
            borderPaint.setStrokeWidth(2.0f);
            canvas.drawCircle(gx, gy, gr * 0.52f, borderPaint);
            for (int a = 0; a < 8; a++) {
                double ang = a * Math.PI / 4.0;
                canvas.drawLine(
                        gx + (float) (Math.cos(ang) * gr * 0.70f), gy + (float) (Math.sin(ang) * gr * 0.70f),
                        gx + (float) (Math.cos(ang) * gr * 1.05f), gy + (float) (Math.sin(ang) * gr * 1.05f),
                        borderPaint);
            }
        }

        // 2. Bottom Footer Row: "✎ note..." + "+ Việc mới"
        float footH = Math.max(30f, Math.round(38f * k));
        float footTop = h - pad - footH;
        float footFs = Math.max(11f, Math.round(13.5f * k));
        paint.setTextSize(footFs);
        paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
        String newLabel = "+ Việc mới";
        float newBtnW = Math.max(96f, paint.measureText(newLabel) + Math.round(28f * k));
        newBtnRect.set(w - pad - newBtnW, footTop, w - pad, footTop + footH);

        cellPaint.setColor(retro ? Color.rgb(216, 208, 191)
                : (lightUi ? Color.argb(115, 255, 255, 255) : Color.argb(42, 255, 255, 255)));
        canvas.drawRoundRect(newBtnRect, footH / 2f, footH / 2f, cellPaint);
        borderPaint.setStrokeWidth(1.2f);
        borderPaint.setColor(retro ? Color.rgb(36, 32, 25)
                : (lightUi ? Color.argb(195, 255, 255, 255) : Color.argb(72, 255, 255, 255)));
        canvas.drawRoundRect(newBtnRect, footH / 2f, footH / 2f, borderPaint);
        paint.setColor(fg);
        paint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fmBtn = paint.getFontMetrics();
        canvas.drawText(newLabel, newBtnRect.centerX(),
                newBtnRect.centerY() - (fmBtn.ascent + fmBtn.descent) / 2f, paint);

        String noteDisplay = (firstTodoNote != null && firstTodoNote.length() > 0) ? ("✎  " + firstTodoNote) : "✎  Thêm ghi chú...";
        paint.setTypeface(typeface);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setAlpha((firstTodoNote != null && firstTodoNote.length() > 0) ? 230 : 165);
        float maxNoteW = Math.max(40f, newBtnRect.left - pad - Math.round(12f * k));
        String ellipsized = android.text.TextUtils.ellipsize(noteDisplay, new android.text.TextPaint(paint), maxNoteW, android.text.TextUtils.TruncateAt.END).toString();
        canvas.drawText(ellipsized, pad, newBtnRect.centerY() - (fmBtn.ascent + fmBtn.descent) / 2f, paint);
        paint.setAlpha(255);

        float midTop = pillTop + pillH + Math.round(14f * k);
        float midBot = footTop - Math.round(10f * k);

        if (weeklyShowMonth) {
            float mTitleFs = Math.max(13f, Math.round(19f * k));
            paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setColor(fg);
            paint.setTextSize(mTitleFs);
            canvas.drawText("THÁNG " + month + " / " + year, pad, midTop + mTitleFs, paint);

            if (showLunar) {
                paint.setTypeface(typeface);
                paint.setTextAlign(Paint.Align.RIGHT);
                paint.setTextSize(Math.max(10f, Math.round(12.5f * k)));
                paint.setAlpha(210);
                canvas.drawText("Âm lịch: " + lunarToday[0] + "/" + lunarToday[1], w - pad, midTop + mTitleFs - 1f, paint);
                paint.setAlpha(255);
            }
            float subGridTop = midTop + mTitleFs + 10f;
            drawMonthGrid(canvas, pad, subGridTop, w - pad * 2f, Math.max(80f, midBot - subGridTop), year, month, today);
            return;
        }

        // 3. Hero Month Title ("Tháng 11") + Giant Day ("30")
        int weekendRed = getWeekendRed(fg);
        int dowHero = now.get(Calendar.DAY_OF_WEEK);
        float monthFs = Math.max(24f, Math.round(44f * k));
        float dayFs = Math.max(26f, Math.round(48f * k));
        paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
        paint.setColor(fg);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(monthFs);
        canvas.drawText("Tháng " + month, pad, midTop + monthFs * 0.88f, paint);

        paint.setColor((dowHero == Calendar.SATURDAY || dowHero == Calendar.SUNDAY) ? weekendRed : fg);
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setTextSize(dayFs);
        canvas.drawText(String.valueOf(today), w - pad, midTop + dayFs * 0.88f, paint);
        paint.setColor(fg);

        float heroBottom = midTop + Math.max(monthFs, dayFs) * 0.94f;
        if (showLunar) {
            float subFs = Math.max(10f, Math.round(12.5f * k));
            paint.setTypeface(typeface);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTextSize(subFs);
            paint.setAlpha(185);
            canvas.drawText("Âm lịch: " + lunarToday[0] + " tháng " + lunarToday[1] + " (" + lunarToday[2] + ")", pad + 2f, heroBottom + subFs + 4f, paint);
            paint.setAlpha(255);
            heroBottom += subFs + 8f;
        }

        // 4. Curved Translucent Glass Ribbon & 7-Day Parabolic Arch
        float stageTop = heroBottom + Math.round(6f * k);
        float stageH = Math.max(78f, midBot - stageTop);
        float archH = Math.min(32f * k, stageH * 0.21f);
        float dotCenterEdgeY = stageTop + stageH * 0.54f;
        float todayR = Math.max(15f, Math.min((w - pad * 2f) / 17f, 22f * k));
        float lunArcFs = Math.max(8f, Math.round(10f * k));
        float topClear = todayR + 6f * k;
        float botClear = todayR + (showLunar ? (lunArcFs + 16f * k) : 7f * k);
        float yBandTopEdge = dotCenterEdgeY - topClear;
        float yBandBotEdge = dotCenterEdgeY + botClear;

        if (bandGrad == null || lastArcW != w || lastArcLight != lightUi || lastArcRetro != retro) {
            lastArcW = w;
            lastArcLight = lightUi;
            lastArcRetro = retro;
            int c0 = retro ? 0x00D8D0BF : 0x00FFFFFF;
            int c1 = retro ? 0x66D8D0BF : (lightUi ? 0x62FFFFFF : 0x22FFFFFF);
            int c2 = retro ? 0x8CD8D0BF : (lightUi ? 0x8EFFFFFF : 0x36FFFFFF);
            bandGrad = new LinearGradient(0f, 0f, w, 0f,
                    new int[]{c0, c1, c2, c1, c0},
                    new float[]{0f, 0.16f, 0.50f, 0.84f, 1f}, Shader.TileMode.CLAMP);

            int r0 = retro ? 0x00242019 : 0x00FFFFFF;
            int r1 = retro ? 0x55242019 : (lightUi ? 0xC8FFFFFF : 0x58FFFFFF);
            int r2 = retro ? 0x88242019 : (lightUi ? 0xF2FFFFFF : 0x80FFFFFF);
            rimGrad = new LinearGradient(0f, 0f, w, 0f,
                    new int[]{r0, r1, r2, r1, r0},
                    new float[]{0f, 0.18f, 0.50f, 0.82f, 1f}, Shader.TileMode.CLAMP);
        }

        float rx0 = pad * 0.35f;
        float rx1 = w - pad * 0.35f;
        arcPath.reset();
        arcPath.moveTo(rx0, yBandTopEdge);
        arcPath.quadTo(w / 2f, yBandTopEdge - 2f * archH, rx1, yBandTopEdge);
        arcPath.lineTo(rx1, yBandBotEdge);
        arcPath.quadTo(w / 2f, yBandBotEdge - 2f * archH, rx0, yBandBotEdge);
        arcPath.close();

        cellPaint.setStyle(Paint.Style.FILL);
        cellPaint.setColor(Color.WHITE);
        cellPaint.setShader(bandGrad);
        canvas.drawPath(arcPath, cellPaint);
        cellPaint.setShader(null);

        arcRimTop.reset();
        arcRimTop.moveTo(rx0, yBandTopEdge);
        arcRimTop.quadTo(w / 2f, yBandTopEdge - 2f * archH, rx1, yBandTopEdge);
        borderPaint.setColor(Color.WHITE);
        borderPaint.setShader(rimGrad);
        borderPaint.setStrokeWidth(1.6f);
        canvas.drawPath(arcRimTop, borderPaint);

        arcRimBot.reset();
        arcRimBot.moveTo(rx0, yBandBotEdge);
        arcRimBot.quadTo(w / 2f, yBandBotEdge - 2f * archH, rx1, yBandBotEdge);
        borderPaint.setStrokeWidth(1.1f);
        canvas.drawPath(arcRimBot, borderPaint);
        borderPaint.setShader(null);

        float usableW = w - pad * 2f;
        float dowArcFs = Math.max(10f, Math.round(13.5f * k));
        float numArcFs = Math.max(13f, Math.round(17.5f * k));
        Calendar dayCal = (Calendar) now.clone();
        dayCal.add(Calendar.DAY_OF_MONTH, -3);

        for (int i = 0; i < 7; i++) {
            float cx = pad + ((i + 0.5f) / 7f) * usableW;
            float u = (cx - w / 2f) / (usableW / 2f);
            float yDot = dotCenterEdgeY - archH * (1f - u * u);
            int alpha = EDGE_ALPHA[i];
            boolean isToday = (i == 3);

            int dDay = dayCal.get(Calendar.DAY_OF_MONTH);
            int dMonth = dayCal.get(Calendar.MONTH) + 1;
            int dYear = dayCal.get(Calendar.YEAR);
            int dDow = dayCal.get(Calendar.DAY_OF_WEEK);
            boolean isWeekend = (dDow == Calendar.SATURDAY || dDow == Calendar.SUNDAY);

            // DOW label above band
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create(typeface, (isToday || isWeekend) ? Typeface.BOLD : Typeface.NORMAL));
            paint.setColor(isWeekend ? weekendRed : fg);
            paint.setAlpha(isWeekend ? Math.max(145, alpha) : alpha);
            paint.setTextSize(dowArcFs);
            canvas.drawText(DOW_CAL[dDow - 1], cx, yDot - topClear - Math.round(9f * k), paint);

            // Today circular pill
            if (isToday) {
                cellPaint.setStyle(Paint.Style.FILL);
                if (retro) {
                    cellPaint.setColor(Color.rgb(36, 32, 25));
                } else if (lightUi) {
                    cellPaint.setColor(Color.rgb(37, 99, 235));
                } else {
                    cellPaint.setColor(Color.argb(72, 255, 255, 255));
                }
                canvas.drawCircle(cx, yDot, todayR, cellPaint);
                borderPaint.setColor(retro ? Color.rgb(36, 32, 25) : Color.argb(lightUi ? 235 : 155, 255, 255, 255));
                borderPaint.setStrokeWidth(1.8f);
                canvas.drawCircle(cx, yDot, todayR, borderPaint);
            }

            // Day number inside curve
            paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
            paint.setColor(isToday ? (retro ? Color.rgb(206, 197, 179) : Color.WHITE) : (isWeekend ? weekendRed : fg));
            paint.setAlpha(isToday ? 255 : (isWeekend ? Math.max(145, alpha) : alpha));
            paint.setTextSize(numArcFs);
            Paint.FontMetrics fmN = paint.getFontMetrics();
            canvas.drawText(String.valueOf(dDay), cx, yDot - (fmN.ascent + fmN.descent) / 2f, paint);

            // Lunar date tucked cleanly below Today circle with clear separation
            if (showLunar) {
                int[] lun = LunarCalendar.solarToLunar(dDay, dMonth, dYear);
                String lTxt = (lun[0] == 1) ? (lun[0] + "/" + lun[1]) : String.valueOf(lun[0]);
                paint.setTypeface(typeface);
                paint.setColor(isToday ? (retro ? Color.rgb(206, 197, 179) : Color.argb(235, 255, 255, 255)) : (isWeekend ? weekendRed : fg));
                paint.setAlpha(isToday ? 235 : Math.max(70, Math.round(alpha * 0.78f)));
                paint.setTextSize(lunArcFs);
                canvas.drawText(lTxt, cx, yDot + todayR + 6f * k + lunArcFs * 0.88f, paint);
            }

            dayCal.add(Calendar.DAY_OF_MONTH, 1);
        }
        paint.setAlpha(255);
    }

    private int getWeekendRed(int baseFg) {
        if (retro || liquidGlass || neumorph) {
            return Color.rgb(220, 38, 38);
        }
        double lum = Color.red(baseFg) * 0.299 + Color.green(baseFg) * 0.587 + Color.blue(baseFg) * 0.114;
        return lum < 128 ? Color.rgb(220, 38, 38) : Color.rgb(248, 113, 113);
    }

    private void drawMonthGrid(Canvas canvas, float padX, float gridTop, float availW, float availH, int year, int month, int today) {
        float dowSize = Math.max(9f, Math.min(16f, Math.min(availW / 40f, availH / 26f) * fontScale));
        float dowH = dowSize + 10f;
        float colW = availW / 7f;
        float gridH = Math.max(60f, availH - dowH);
        float rowH = gridH / 6f;

        // Days of week
        int weekendRed = getWeekendRed(textColor);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
        paint.setTextSize(dowSize);
        for (int c = 0; c < 7; c++) {
            boolean isWknd = (c >= 5);
            paint.setColor(isWknd ? weekendRed : textColor);
            paint.setAlpha(isWknd ? 245 : 175);
            canvas.drawText(DOW_SHORT[c], padX + c * colW + colW / 2f, gridTop + dowSize + 1f, paint);
        }
        paint.setAlpha(255);

        Calendar first = Calendar.getInstance();
        first.set(year, month - 1, 1);
        int dow1 = first.get(Calendar.DAY_OF_WEEK); // Sun=1, Mon=2..Sat=7
        int startOffset = (dow1 + 5) % 7; // Mon=0..Sun=6
        int daysInMonth = first.getActualMaximum(Calendar.DAY_OF_MONTH);

        Calendar prevCal = (Calendar) first.clone();
        prevCal.add(Calendar.MONTH, -1);
        int prevDays = prevCal.getActualMaximum(Calendar.DAY_OF_MONTH);

        float cellTopStart = gridTop + dowH;
        float cellGap = 3.5f;

        for (int idx = 0; idx < 42; idx++) {
            int row = idx / 7;
            int col = idx % 7;
            int dayNum, curM = month, curY = year;
            boolean isOther = false;
            if (idx < startOffset) {
                dayNum = prevDays - startOffset + 1 + idx;
                curM = month == 1 ? 12 : month - 1;
                curY = month == 1 ? year - 1 : year;
                isOther = true;
            } else if (idx >= startOffset + daysInMonth) {
                dayNum = idx - (startOffset + daysInMonth) + 1;
                curM = month == 12 ? 1 : month + 1;
                curY = month == 12 ? year + 1 : year;
                isOther = true;
            } else {
                dayNum = idx - startOffset + 1;
            }

            boolean isToday = !isOther && dayNum == today;
            float cx = padX + col * colW + cellGap / 2f;
            float cy = cellTopStart + row * rowH + cellGap / 2f;
            float cw = colW - cellGap;
            float ch = rowH - cellGap;
            rect.set(cx, cy, cx + cw, cy + ch);

            if (liquidGlass) {
                if (isToday) {
                    cellPaint.setStyle(Paint.Style.FILL);
                    cellPaint.setColor(Color.rgb(37, 99, 235));
                    canvas.drawRoundRect(rect, 12f, 12f, cellPaint);
                    borderPaint.setStrokeWidth(2.2f);
                    borderPaint.setColor(Color.argb(235, 255, 255, 255));
                    canvas.drawRoundRect(rect, 12f, 12f, borderPaint);
                } else {
                    cellPaint.setStyle(Paint.Style.FILL);
                    cellPaint.setColor(Color.argb(isOther ? 16 : 36, 255, 255, 255));
                    canvas.drawRoundRect(rect, 11f, 11f, cellPaint);
                    borderPaint.setStrokeWidth(1.0f);
                    borderPaint.setColor(Color.argb(isOther ? 42 : 95, 255, 255, 255));
                    canvas.drawRoundRect(rect, 11f, 11f, borderPaint);
                }
            } else if (retro) {
                if (isToday) {
                    cellPaint.setStyle(Paint.Style.FILL);
                    cellPaint.setColor(Color.rgb(36, 32, 25));
                    canvas.drawRect(rect, cellPaint);
                } else {
                    borderPaint.setStrokeWidth(1.0f);
                    borderPaint.setColor(Color.argb(isOther ? 36 : 75, 36, 32, 25));
                    canvas.drawRect(rect, borderPaint);
                }
            } else if (neumorph) {
                if (isToday) {
                    WidgetCards.drawNeumorphBox(canvas, cellPaint, rect, cx, cy, cx + cw, cy + ch, 10f, false);
                    borderPaint.setColor(accentColor);
                    rect.set(cx, cy, cx + cw, cy + ch);
                    canvas.drawRoundRect(rect, 10f, 10f, borderPaint);
                } else if (!isOther) {
                    WidgetCards.drawNeumorphBox(canvas, cellPaint, rect, cx, cy, cx + cw, cy + ch, 9f, true);
                }
            } else if (isToday) {
                cellPaint.setColor(Color.argb(56, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)));
                canvas.drawRoundRect(rect, 8f, 8f, cellPaint);
                borderPaint.setColor(accentColor);
                canvas.drawRoundRect(rect, 8f, 8f, borderPaint);
            } else {
                cellPaint.setColor(Color.argb(isOther ? 6 : 16, 255, 255, 255));
                canvas.drawRoundRect(rect, 8f, 8f, cellPaint);
            }

            boolean isWeekend = (col >= 5);
            int dayFg = ((retro || liquidGlass) && isToday)
                    ? (liquidGlass ? Color.WHITE : Color.rgb(206, 197, 179))
                    : (isWeekend ? weekendRed : textColor);
            // Solar day
            paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setColor(dayFg);
            paint.setAlpha(isOther ? 75 : 255);
            float solSize = Math.max(9f, Math.min(26f, Math.min(ch * 0.45f, cw * 0.34f) * fontScale));
            paint.setTextSize(solSize);
            canvas.drawText(String.valueOf(dayNum), cx + 6f, cy + solSize + 2f, paint);

            // Lunar day
            if (showLunar) {
                int[] lun = LunarCalendar.solarToLunar(dayNum, curM, curY);
                String lunStr = (lun[0] == 1) ? (lun[0] + "/" + lun[1]) : String.valueOf(lun[0]);
                paint.setTypeface(typeface);
                paint.setTextAlign(Paint.Align.RIGHT);
                boolean highlight = !isOther && (lun[0] == 1 || lun[0] == 15);
                paint.setColor(((retro || liquidGlass) && isToday) ? dayFg : (highlight ? accentColor : (isWeekend ? weekendRed : textColor)));
                paint.setAlpha(isOther ? 60 : (highlight ? 255 : 175));
                float lunSize = Math.max(7f, Math.min(16f, Math.min(ch * 0.28f, cw * 0.22f) * fontScale));
                paint.setTextSize(lunSize);
                canvas.drawText(lunStr, cx + cw - 5f, cy + ch - 5f, paint);
            }
            paint.setAlpha(255);
        }
    }
}
