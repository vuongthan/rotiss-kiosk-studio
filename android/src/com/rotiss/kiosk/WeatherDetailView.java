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
import android.view.SoundEffectConstants;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Lightweight Canvas-rendered detailed weather Bento overlay (API 17+ compatible).
 * Uses a single View + static Paint/Path/Shader objects so opening it consumes minimal RAM/CPU.
 */
public class WeatherDetailView extends View {
    public interface Listener {
        void onClose();
        void onRefresh();
        void onChangeCityPrompt();
        void onSelectCity(String city);
        void onUserInteraction();
    }

    private Listener listener;
    private String city = "Ha Noi";
    private String source = "pc";
    private float temp = 24f;
    private float tempMax = 27f;
    private float tempMin = 18f;
    private float wind = 12f;
    private int windDir = 45;
    private int humidity = 75;
    private int pressure = 1012;
    private int code = 2;
    private String desc = "Nhiều mây";
    private String icon = "partly_cloudy";
    private String sunrise = "06:15";
    private String sunset = "17:15";
    private boolean loading = false;

    private static final int MAX_H = 8;
    private final String[] hLabel = new String[MAX_H];
    private final float[] hTemp = new float[MAX_H];
    private final int[] hPop = new int[MAX_H];
    private final String[] hIcon = new String[MAX_H];
    private int hCount = 0;

    private static final int MAX_D = 7;
    private final String[] dLabel = new String[MAX_D];
    private final boolean[] dWeekend = new boolean[MAX_D];
    private final float[] dMax = new float[MAX_D];
    private final float[] dMin = new float[MAX_D];
    private final int[] dPop = new int[MAX_D];
    private final String[] dIcon = new String[MAX_D];
    private int dCount = 0;

    private final String[] quickCities = new String[2];
    private final String[] quickMeta = new String[2];
    private final String[] quickTemps = new String[2];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF panelRect = new RectF();
    private final RectF btnCityRect = new RectF();
    private final RectF btnRefreshRect = new RectF();
    private final RectF btnCloseRect = new RectF();
    private final RectF[] quickCardRects = {new RectF(), new RectF()};
    private final Path sparkPath = new Path();
    private final Path windPath = new Path();

    private LinearGradient heroGrad;
    private LinearGradient curveGrad;
    private float lastHeroW = -1f;
    private String lastHeroIcon = "";
    private float lastCurveW = -1f;
    private int pressedTarget = 0; // 1=close, 2=refresh, 3=cityPrompt, 4=quick0, 5=quick1

    private static final String[] DOW_SHORT = {"CN", "T2", "T3", "T4", "T5", "T6", "T7"};
    private static final String[] DOW_FULL = {"Chủ Nhật", "Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy"};

    public WeatherDetailView(Context ctx, Listener listener) {
        super(ctx);
        this.listener = listener;
        strokePaint.setStyle(Paint.Style.STROKE);
        setClickable(true);
    }

    public void setLoading(boolean loading) {
        this.loading = loading;
        invalidate();
    }

    public void setQuickCities(String c1, String t1, String m1, String c2, String t2, String m2) {
        quickCities[0] = c1; quickTemps[0] = t1; quickMeta[0] = m1;
        quickCities[1] = c2; quickTemps[1] = t2; quickMeta[1] = m2;
        invalidate();
    }

    public void setWeatherData(JSONObject wx) {
        if (wx == null) return;
        this.loading = false;
        this.city = wx.optString("city", this.city);
        this.source = wx.optString("source", "pc");
        this.temp = (float) wx.optDouble("temp", this.temp);
        this.tempMax = (float) wx.optDouble("tempMax", this.temp);
        this.tempMin = (float) wx.optDouble("tempMin", this.temp);
        this.wind = (float) wx.optDouble("wind", 0.0);
        this.windDir = wx.optInt("windDir", 0);
        this.humidity = wx.optInt("humidity", 75);
        this.pressure = wx.optInt("pressure", 1012);
        this.code = wx.optInt("code", 2);
        this.desc = wx.optString("desc", "Nhiều mây");
        this.icon = wx.optString("icon", "partly_cloudy");
        this.sunrise = parseTimeShort(wx.optString("sunrise", ""), "06:15");
        this.sunset = parseTimeShort(wx.optString("sunset", ""), "17:15");

        JSONArray hArr = wx.optJSONArray("hourly");
        hCount = 0;
        if (hArr != null) {
            int n = Math.min(MAX_H, hArr.length());
            for (int i = 0; i < n; i++) {
                JSONObject o = hArr.optJSONObject(i);
                if (o == null) continue;
                hLabel[hCount] = o.optString("label", (i == 0 ? "Bây giờ" : "+" + i + "h"));
                hTemp[hCount] = (float) o.optDouble("temp", temp);
                hPop[hCount] = o.optInt("pop", 0);
                hIcon[hCount] = o.optString("icon", icon);
                hCount++;
            }
        }
        if (hCount == 0) {
            // Lightweight synthesis from current min/max if old cache lacked hourly
            Calendar cal = Calendar.getInstance();
            int curH = cal.get(Calendar.HOUR_OF_DAY);
            for (int i = 0; i < MAX_H; i++) {
                int hh = (curH + i) % 24;
                hLabel[i] = (i == 0) ? "Bây giờ" : (hh + "h");
                float wave = (float) Math.sin((hh - 9) * Math.PI / 12.0);
                hTemp[i] = Math.round(((tempMin + tempMax) * 0.5f + (tempMax - tempMin) * 0.35f * wave) * 10f) / 10f;
                if (i == 0) hTemp[0] = temp;
                hPop[i] = "rain".equals(icon) || "storm".equals(icon) ? 60 : 10;
                hIcon[i] = (hh >= 18 || hh < 6) && "clear".equals(icon) ? "moon" : icon;
            }
            hCount = MAX_H;
        }

        JSONArray dArr = wx.optJSONArray("daily");
        dCount = 0;
        SimpleDateFormat isoFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        Calendar cal = Calendar.getInstance();
        if (dArr != null) {
            int n = Math.min(MAX_D, dArr.length());
            for (int i = 0; i < n; i++) {
                JSONObject o = dArr.optJSONObject(i);
                if (o == null) continue;
                boolean wknd = false;
                String lbl = i == 0 ? "Hôm nay" : ("N+" + i);
                try {
                    Date d = isoFmt.parse(o.optString("date", ""));
                    if (d != null) {
                        cal.setTime(d);
                        int dow = cal.get(Calendar.DAY_OF_WEEK);
                        wknd = (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY);
                        lbl = (i == 0) ? "Hôm nay" : DOW_SHORT[dow - 1];
                    }
                } catch (Exception ignored) {}
                dLabel[dCount] = lbl;
                dWeekend[dCount] = wknd;
                dMax[dCount] = (float) o.optDouble("tempMax", tempMax);
                dMin[dCount] = (float) o.optDouble("tempMin", tempMin);
                dPop[dCount] = o.optInt("pop", 0);
                dIcon[dCount] = o.optString("icon", icon);
                dCount++;
            }
        }
        if (dCount == 0) {
            Calendar base = Calendar.getInstance();
            for (int i = 0; i < MAX_D; i++) {
                int dow = base.get(Calendar.DAY_OF_WEEK);
                dLabel[i] = (i == 0) ? "Hôm nay" : DOW_SHORT[dow - 1];
                dWeekend[i] = (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY);
                dMax[i] = tempMax;
                dMin[i] = tempMin;
                dPop[i] = "rain".equals(icon) || "storm".equals(icon) ? 60 : 10;
                dIcon[i] = icon;
                base.add(Calendar.DAY_OF_MONTH, 1);
            }
            dCount = MAX_D;
        }
        lastHeroW = -1f;
        invalidate();
    }

    private String parseTimeShort(String iso, String fallback) {
        if (iso != null && iso.contains("T") && iso.length() >= iso.indexOf('T') + 6) {
            int t = iso.indexOf('T');
            return iso.substring(t + 1, t + 6);
        }
        return fallback;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int act = event.getActionMasked();
        float x = event.getX();
        float y = event.getY();
        if (act == MotionEvent.ACTION_DOWN) {
            if (listener != null) listener.onUserInteraction();
            pressedTarget = 0;
            if (!panelRect.contains(x, y) || hit(btnCloseRect, x, y, 10f)) pressedTarget = 1;
            else if (hit(btnRefreshRect, x, y, 8f)) pressedTarget = 2;
            else if (hit(btnCityRect, x, y, 8f)) pressedTarget = 3;
            else if (hit(quickCardRects[0], x, y, 4f)) pressedTarget = 4;
            else if (hit(quickCardRects[1], x, y, 4f)) pressedTarget = 5;
            return true;
        } else if (act == MotionEvent.ACTION_UP) {
            int t = pressedTarget;
            pressedTarget = 0;
            if (t != 0 && listener != null) {
                playSoundEffect(SoundEffectConstants.CLICK);
                if (t == 1) listener.onClose();
                else if (t == 2) { setLoading(true); listener.onRefresh(); }
                else if (t == 3) listener.onChangeCityPrompt();
                else if (t == 4 && quickCities[0] != null) listener.onSelectCity(quickCities[0]);
                else if (t == 5 && quickCities[1] != null) listener.onSelectCity(quickCities[1]);
            }
            return true;
        }
        return true;
    }

    private boolean hit(RectF r, float x, float y, float pad) {
        return x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        // 1. Scrim backdrop
        canvas.drawColor(Color.argb(226, 10, 13, 19));

        float marginX = Math.max(16f, w * 0.022f);
        float marginY = Math.max(14f, h * 0.032f);
        panelRect.set(marginX, marginY, w - marginX, h - marginY);

        fillPaint.setShader(null);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(Color.rgb(24, 27, 34));
        canvas.drawRoundRect(panelRect, 22f, 22f, fillPaint);

        strokePaint.setShader(null);
        strokePaint.setStrokeWidth(1.4f);
        strokePaint.setColor(Color.argb(46, 255, 255, 255));
        canvas.drawRoundRect(panelRect, 22f, 22f, strokePaint);

        float pad = 18f;
        float innerL = panelRect.left + pad;
        float innerT = panelRect.top + 14f;
        float innerR = panelRect.right - pad;
        float innerB = panelRect.bottom - 14f;

        // 2. Top Bar
        float headH = 40f;
        drawHeader(canvas, innerL, innerT, innerR, headH);

        float bodyTop = innerT + headH + 10f;
        float bodyH = innerB - bodyTop;
        float gap = 12f;
        float leftW = (innerR - innerL - gap) * 0.635f;
        float rightL = innerL + leftW + gap;
        float rightW = innerR - rightL;

        // 3. Left Column: Hero + Hourly + 7-Day
        float heroH = bodyH * 0.41f;
        float hourH = bodyH * 0.245f;
        float dailyH = bodyH - heroH - hourH - gap * 2f;

        drawHeroCard(canvas, innerL, bodyTop, leftW, heroH);
        drawHourlyStrip(canvas, innerL, bodyTop + heroH + gap, leftW, hourH);
        drawDailyStrip(canvas, innerL, bodyTop + heroH + gap + hourH + gap, leftW, dailyH);

        // 4. Right Column: Live Conditions + Quick Cities + Wind Map
        float liveH = bodyH * 0.355f;
        float recH = bodyH * 0.33f;
        float windH = bodyH - liveH - recH - gap * 2f;

        drawLiveConditionsCard(canvas, rightL, bodyTop, rightW, liveH);
        drawQuickCitiesCard(canvas, rightL, bodyTop + liveH + gap, rightW, recH);
        drawWindMapCard(canvas, rightL, bodyTop + liveH + gap + recH + gap, rightW, windH);
    }

    private void drawHeader(Canvas canvas, float l, float t, float r, float h) {
        // Location pin icon
        float px = l + 10f;
        float py = t + h * 0.42f;
        fillPaint.setColor(Color.WHITE);
        canvas.drawCircle(px, py - 2f, 6.5f, fillPaint);
        fillPaint.setColor(Color.rgb(24, 27, 34));
        canvas.drawCircle(px, py - 2f, 2.5f, fillPaint);

        Calendar now = Calendar.getInstance();
        String dateSub = DOW_FULL[now.get(Calendar.DAY_OF_WEEK) - 1]
                + ", " + now.get(Calendar.DAY_OF_MONTH) + " Tháng " + (now.get(Calendar.MONTH) + 1)
                + "  •  " + (loading ? "Đang cập nhật..." : ("direct".equals(source) ? "Online trực tiếp" : "Đồng bộ PC LAN"))
                + "  •  Tự đóng 30s";

        paint.setShader(null);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.WHITE);
        paint.setTextSize(17f);
        canvas.drawText(city, l + 26f, t + 18f, paint);

        paint.setTypeface(Typeface.SANS_SERIF);
        paint.setColor(Color.argb(165, 255, 255, 255));
        paint.setTextSize(11.5f);
        canvas.drawText(dateSub, l + 26f, t + 34f, paint);

        // Right buttons: Đổi TP | Làm mới | Đóng
        float btnH = 32f;
        float by = t + (h - btnH) / 2f;
        btnCloseRect.set(r - 78f, by, r, by + btnH);
        btnRefreshRect.set(btnCloseRect.left - 44f, by, btnCloseRect.left - 8f, by + btnH);
        btnCityRect.set(btnRefreshRect.left - 92f, by, btnRefreshRect.left - 8f, by + btnH);

        drawPillButton(canvas, btnCityRect, "Đổi TP", false);
        drawPillButton(canvas, btnRefreshRect, "↻", false);
        drawPillButton(canvas, btnCloseRect, "✕ Đóng", true);
    }

    private void drawPillButton(Canvas canvas, RectF box, String label, boolean accent) {
        fillPaint.setColor(accent ? Color.argb(46, 239, 68, 68) : Color.argb(26, 255, 255, 255));
        canvas.drawRoundRect(box, box.height() / 2f, box.height() / 2f, fillPaint);
        strokePaint.setStrokeWidth(1.1f);
        strokePaint.setColor(accent ? Color.argb(145, 248, 113, 113) : Color.argb(56, 255, 255, 255));
        canvas.drawRoundRect(box, box.height() / 2f, box.height() / 2f, strokePaint);

        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(accent ? Color.rgb(254, 202, 202) : Color.WHITE);
        paint.setTextSize(12f);
        Paint.FontMetrics fm = paint.getFontMetrics();
        canvas.drawText(label, box.centerX(), box.centerY() - (fm.ascent + fm.descent) / 2f, paint);
    }

    private void drawHeroCard(Canvas canvas, float l, float t, float w, float h) {
        rect.set(l, t, l + w, t + h);
        if (heroGrad == null || Math.abs(lastHeroW - w) > 1f || !icon.equals(lastHeroIcon)) {
            lastHeroW = w;
            lastHeroIcon = icon;
            int cTop = Color.rgb(34, 42, 54);
            int cBot = Color.rgb(20, 24, 32);
            if ("clear".equals(icon) && temp >= 33f) {
                cTop = Color.rgb(124, 58, 22);
                cBot = Color.rgb(38, 25, 28);
            } else if ("clear".equals(icon) || "partly_cloudy".equals(icon)) {
                cTop = Color.rgb(28, 56, 86);
                cBot = Color.rgb(20, 29, 44);
            } else if ("storm".equals(icon)) {
                cTop = Color.rgb(42, 46, 56);
                cBot = Color.rgb(19, 22, 28);
            }
            heroGrad = new LinearGradient(l, t, l + w, t + h, cTop, cBot, Shader.TileMode.CLAMP);
        }
        fillPaint.setColor(Color.WHITE);
        fillPaint.setShader(heroGrad);
        canvas.drawRoundRect(rect, 18f, 18f, fillPaint);
        fillPaint.setShader(null);

        // Atmospheric lightweight clouds backdrop on top-right of hero
        canvas.save();
        sparkPath.reset();
        sparkPath.addRoundRect(rect, 18f, 18f, Path.Direction.CW);
        canvas.clipPath(sparkPath);
        fillPaint.setColor(Color.argb(28, 255, 255, 255));
        canvas.drawCircle(l + w * 0.62f, t + h * 0.28f, h * 0.36f, fillPaint);
        canvas.drawCircle(l + w * 0.78f, t + h * 0.22f, h * 0.44f, fillPaint);
        canvas.drawCircle(l + w * 0.90f, t + h * 0.40f, h * 0.34f, fillPaint);
        if ("clear".equals(icon)) {
            fillPaint.setColor(Color.argb(45, 251, 191, 36));
            canvas.drawCircle(l + w * 0.80f, t + h * 0.26f, h * 0.26f, fillPaint);
        }
        canvas.restore();

        strokePaint.setStrokeWidth(1.1f);
        strokePaint.setColor(Color.argb(42, 255, 255, 255));
        canvas.drawRoundRect(rect, 18f, 18f, strokePaint);

        // Big temperature
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        paint.setColor(Color.WHITE);
        paint.setTextSize(Math.min(68f, h * 0.35f));
        String tTxt = Math.round(temp) + "°";
        canvas.drawText(tTxt, l + 22f, t + h * 0.43f, paint);

        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setTextSize(Math.min(24f, h * 0.135f));
        canvas.drawText(desc, l + 24f, t + h * 0.65f, paint);

        paint.setTypeface(Typeface.SANS_SERIF);
        paint.setColor(Color.argb(185, 255, 255, 255));
        paint.setTextSize(13f);
        canvas.drawText("Mặt trời: " + sunrise + " – " + sunset, l + 24f, t + h * 0.77f, paint);

        // H / L pills
        float pillY = t + h * 0.82f;
        drawTinyStatPill(canvas, l + 24f, pillY, "C " + Math.round(tempMax) + "°");
        drawTinyStatPill(canvas, l + 94f, pillY, "T " + Math.round(tempMin) + "°");

        // Floating glass advisory card on right side of Hero
        float noteW = Math.min(224f, w * 0.39f);
        float noteH = 82f;
        float noteL = l + w - noteW - 18f;
        float noteT = t + h - noteH - 16f;
        rect.set(noteL, noteT, noteL + noteW, noteT + noteH);
        fillPaint.setColor(Color.argb(95, 16, 19, 26));
        canvas.drawRoundRect(rect, 14f, 14f, fillPaint);
        strokePaint.setColor(Color.argb(38, 255, 255, 255));
        canvas.drawRoundRect(rect, 14f, 14f, strokePaint);

        String[] lines = buildAdvisoryLines();
        paint.setTypeface(Typeface.SANS_SERIF);
        paint.setColor(Color.argb(225, 241, 245, 249));
        paint.setTextSize(12f);
        float ly = noteT + 22f;
        for (String line : lines) {
            canvas.drawText(line, noteL + 14f, ly, paint);
            ly += 18f;
        }
    }

    private void drawTinyStatPill(Canvas canvas, float x, float y, String txt) {
        rect.set(x, y, x + 62f, y + 24f);
        fillPaint.setColor(Color.argb(38, 255, 255, 255));
        canvas.drawRoundRect(rect, 8f, 8f, fillPaint);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Color.WHITE);
        paint.setTextSize(12f);
        canvas.drawText(txt, rect.centerX(), rect.centerY() + 4f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private String[] buildAdvisoryLines() {
        if ("storm".equals(icon)) {
            return new String[]{"Cảnh báo dông bão", "Hạn chế đỗ xe dưới tán", "cây cao & chú ý tầm nhìn."};
        }
        if ("rain".equals(icon)) {
            return new String[]{"Trời có mưa (" + humidity + "%)", "Đường trơn, giữ khoảng", "cách an toàn khi lái xe."};
        }
        if (temp >= 35f) {
            return new String[]{"Nắng nóng cao (" + Math.round(temp) + "°C)", "Che chắn kính lái khi đỗ", "ngoài trời nắng gắt."};
        }
        return new String[]{"Gió " + wind + " km/h • Ẩm " + humidity + "%", "Thời tiết ổn định, rất", "thuận tiện cho di chuyển."};
    }

    private void drawHourlyStrip(Canvas canvas, float l, float t, float w, float h) {
        rect.set(l, t, l + w, t + h);
        fillPaint.setColor(Color.rgb(31, 35, 44));
        canvas.drawRoundRect(rect, 16f, 16f, fillPaint);
        strokePaint.setColor(Color.argb(36, 255, 255, 255));
        canvas.drawRoundRect(rect, 16f, 16f, strokePaint);

        if (hCount <= 0) return;
        float pad = 8f;
        float colW = (w - pad * 2f) / hCount;
        for (int i = 0; i < hCount; i++) {
            float cx = l + pad + i * colW + colW / 2f;
            if (i == 0) {
                rect.set(l + pad + 2f, t + 6f, l + pad + colW - 2f, t + h - 6f);
                fillPaint.setColor(Color.argb(30, 255, 255, 255));
                canvas.drawRoundRect(rect, 12f, 12f, fillPaint);
                strokePaint.setColor(Color.argb(46, 255, 255, 255));
                canvas.drawRoundRect(rect, 12f, 12f, strokePaint);
            }
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, i == 0 ? Typeface.BOLD : Typeface.NORMAL));
            paint.setColor(i == 0 ? Color.WHITE : Color.argb(180, 255, 255, 255));
            paint.setTextSize(11.5f);
            canvas.drawText(hLabel[i], cx, t + 23f, paint);

            drawTinyWeatherIcon(canvas, hIcon[i], cx, t + h * 0.49f, 11.5f);

            if (hPop[i] >= 20) {
                paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
                paint.setColor(Color.rgb(56, 189, 248));
                paint.setTextSize(10f);
                canvas.drawText(hPop[i] + "%", cx, t + h * 0.72f, paint);
            }

            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setColor(Color.WHITE);
            paint.setTextSize(14.5f);
            canvas.drawText(Math.round(hTemp[i]) + "°", cx, t + h - 13f, paint);
        }
    }

    private void drawDailyStrip(Canvas canvas, float l, float t, float w, float h) {
        if (dCount <= 0) return;
        float gap = 8f;
        float cardW = (w - gap * (dCount - 1)) / dCount;
        for (int i = 0; i < dCount; i++) {
            float cl = l + i * (cardW + gap);
            float cx = cl + cardW / 2f;
            rect.set(cl, t, cl + cardW, t + h);
            fillPaint.setColor(i == 0 ? Color.rgb(42, 47, 58) : Color.rgb(31, 35, 44));
            canvas.drawRoundRect(rect, 14f, 14f, fillPaint);
            strokePaint.setColor(i == 0 ? Color.argb(72, 255, 255, 255) : Color.argb(32, 255, 255, 255));
            canvas.drawRoundRect(rect, 14f, 14f, strokePaint);

            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setColor(dWeekend[i] ? Color.rgb(248, 113, 113) : (i == 0 ? Color.WHITE : Color.argb(200, 255, 255, 255)));
            paint.setTextSize(12.5f);
            canvas.drawText(dLabel[i], cx, t + 22f, paint);

            drawTinyWeatherIcon(canvas, dIcon[i], cx, t + h * 0.44f, 12.5f);

            if (dPop[i] >= 20) {
                paint.setColor(Color.rgb(56, 189, 248));
                paint.setTextSize(10.5f);
                canvas.drawText(dPop[i] + "%", cx, t + h * 0.64f, paint);
            }

            paint.setColor(Color.WHITE);
            paint.setTextSize(15f);
            canvas.drawText(Math.round(dMax[i]) + "°", cx, t + h - 28f, paint);

            paint.setTypeface(Typeface.SANS_SERIF);
            paint.setColor(Color.argb(150, 255, 255, 255));
            paint.setTextSize(13f);
            canvas.drawText(Math.round(dMin[i]) + "°", cx, t + h - 10f, paint);
        }
    }

    private void drawLiveConditionsCard(Canvas canvas, float l, float t, float w, float h) {
        rect.set(l, t, l + w, t + h);
        fillPaint.setColor(Color.rgb(31, 35, 44));
        canvas.drawRoundRect(rect, 16f, 16f, fillPaint);
        strokePaint.setColor(Color.argb(36, 255, 255, 255));
        canvas.drawRoundRect(rect, 16f, 16f, strokePaint);

        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.WHITE);
        paint.setTextSize(14f);
        canvas.drawText("Điều kiện hiện tại", l + 16f, t + 26f, paint);

        // Status pill
        String badge = "Ổn định";
        int badgeBg = Color.argb(65, 16, 185, 129);
        int badgeFg = Color.rgb(110, 231, 183);
        if ("storm".equals(icon)) {
            badge = "Cảnh báo"; badgeBg = Color.argb(75, 245, 158, 11); badgeFg = Color.rgb(253, 230, 138);
        } else if ("rain".equals(icon)) {
            badge = "Có mưa"; badgeBg = Color.argb(75, 56, 189, 248); badgeFg = Color.rgb(186, 230, 253);
        } else if (temp >= 35f) {
            badge = "Nắng gắt"; badgeBg = Color.argb(75, 249, 115, 22); badgeFg = Color.rgb(254, 215, 170);
        }
        rect.set(l + w - 92f, t + 11f, l + w - 14f, t + 33f);
        fillPaint.setColor(badgeBg);
        canvas.drawRoundRect(rect, 9f, 9f, fillPaint);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(badgeFg);
        paint.setTextSize(11f);
        canvas.drawText(badge, rect.centerX(), rect.centerY() + 4f, paint);

        // Smooth curved sparkline from hourly temps
        float gL = l + 18f;
        float gR = l + w - 18f;
        float gT = t + 46f;
        float gB = t + h - 56f;
        float minV = 999f, maxV = -999f;
        for (int i = 0; i < hCount; i++) {
            if (hTemp[i] < minV) minV = hTemp[i];
            if (hTemp[i] > maxV) maxV = hTemp[i];
        }
        if (maxV - minV < 1.5f) { maxV += 1f; minV -= 1f; }

        if (curveGrad == null || Math.abs(lastCurveW - w) > 1f) {
            lastCurveW = w;
            curveGrad = new LinearGradient(gL, 0f, gR, 0f,
                    new int[]{Color.rgb(56, 189, 248), Color.rgb(129, 140, 248), Color.rgb(245, 158, 11)},
                    null, Shader.TileMode.CLAMP);
        }
        sparkPath.reset();
        float dotX = gL, dotY = (gT + gB) / 2f;
        int nPts = Math.max(2, hCount);
        float prevX = gL, prevY = gB;
        for (int i = 0; i < nPts; i++) {
            float px = gL + (i / (float) (nPts - 1)) * (gR - gL);
            float norm = (hTemp[Math.min(i, hCount - 1)] - minV) / (maxV - minV);
            float py = gB - norm * (gB - gT);
            if (i == 0) {
                sparkPath.moveTo(px, py);
                dotX = px; dotY = py;
            } else {
                float midX = (prevX + px) * 0.5f;
                sparkPath.quadTo(prevX, prevY, midX, (prevY + py) * 0.5f);
                if (i == nPts - 1) sparkPath.lineTo(px, py);
            }
            if (i == 1) { dotX = px; dotY = py; }
            prevX = px; prevY = py;
        }
        strokePaint.setColor(Color.WHITE);
        strokePaint.setShader(curveGrad);
        strokePaint.setStrokeWidth(3.2f);
        canvas.drawPath(sparkPath, strokePaint);
        strokePaint.setShader(null);

        fillPaint.setColor(Color.rgb(24, 27, 34));
        canvas.drawCircle(dotX, dotY, 5.5f, fillPaint);
        strokePaint.setColor(Color.WHITE);
        strokePaint.setStrokeWidth(2.2f);
        canvas.drawCircle(dotX, dotY, 5.5f, strokePaint);

        // 3 Metrics at bottom: Humidity | Wind | Pressure
        float mTop = t + h - 44f;
        float mCol = w / 3f;
        drawMetricCol(canvas, l, mTop, mCol, humidity + "%", "Độ ẩm");
        drawMetricCol(canvas, l + mCol, mTop, mCol, Math.round(wind) + " km/h", "Tốc độ gió");
        drawMetricCol(canvas, l + mCol * 2f, mTop, mCol, pressure + " hPa", "Áp suất");
        fillPaint.setColor(Color.argb(32, 255, 255, 255));
        canvas.drawRect(l + mCol, mTop + 4f, l + mCol + 1f, t + h - 10f, fillPaint);
        canvas.drawRect(l + mCol * 2f, mTop + 4f, l + mCol * 2f + 1f, t + h - 10f, fillPaint);
    }

    private void drawMetricCol(Canvas canvas, float x, float y, float cw, String val, String lbl) {
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.WHITE);
        paint.setTextSize(14f);
        canvas.drawText(val, x + cw / 2f, y + 16f, paint);
        paint.setTypeface(Typeface.SANS_SERIF);
        paint.setColor(Color.argb(150, 255, 255, 255));
        paint.setTextSize(10.5f);
        canvas.drawText(lbl, x + cw / 2f, y + 32f, paint);
    }

    private void drawQuickCitiesCard(Canvas canvas, float l, float t, float w, float h) {
        rect.set(l, t, l + w, t + h);
        fillPaint.setColor(Color.rgb(31, 35, 44));
        canvas.drawRoundRect(rect, 16f, 16f, fillPaint);
        strokePaint.setColor(Color.argb(36, 255, 255, 255));
        canvas.drawRoundRect(rect, 16f, 16f, strokePaint);

        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.WHITE);
        paint.setTextSize(13.5f);
        canvas.drawText("Khu vực nhanh", l + 16f, t + 24f, paint);

        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setTypeface(Typeface.SANS_SERIF);
        paint.setColor(Color.argb(145, 255, 255, 255));
        paint.setTextSize(11f);
        canvas.drawText("Chạm để chuyển ›", l + w - 14f, t + 24f, paint);

        float rowTop = t + 36f;
        float rowH = (h - 46f - 8f) / 2f;
        for (int i = 0; i < 2; i++) {
            float ry = rowTop + i * (rowH + 8f);
            quickCardRects[i].set(l + 12f, ry, l + w - 12f, ry + rowH);
            fillPaint.setColor(Color.rgb(40, 45, 56));
            canvas.drawRoundRect(quickCardRects[i], 12f, 12f, fillPaint);
            strokePaint.setColor(Color.argb(30, 255, 255, 255));
            canvas.drawRoundRect(quickCardRects[i], 12f, 12f, strokePaint);

            String qc = quickCities[i] != null ? quickCities[i] : (i == 0 ? "Ho Chi Minh" : "Da Nang");
            String qm = quickMeta[i] != null ? quickMeta[i] : "Chạm để cập nhật";
            String qt = quickTemps[i] != null ? quickTemps[i] : "→";

            drawTinyWeatherIcon(canvas, i == 0 ? "partly_cloudy" : "clear", l + 32f, quickCardRects[i].centerY(), 11f);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setColor(Color.WHITE);
            paint.setTextSize(13.5f);
            canvas.drawText(qc, l + 52f, quickCardRects[i].centerY() - 2f, paint);

            paint.setTypeface(Typeface.SANS_SERIF);
            paint.setColor(Color.argb(150, 255, 255, 255));
            paint.setTextSize(11f);
            canvas.drawText(qm, l + 52f, quickCardRects[i].centerY() + 14f, paint);

            paint.setTextAlign(Paint.Align.RIGHT);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setColor(Color.WHITE);
            paint.setTextSize(17f);
            canvas.drawText(qt, l + w - 24f, quickCardRects[i].centerY() + 6f, paint);
        }
    }

    private void drawWindMapCard(Canvas canvas, float l, float t, float w, float h) {
        rect.set(l, t, l + w, t + h);
        fillPaint.setColor(Color.rgb(31, 35, 44));
        canvas.drawRoundRect(rect, 16f, 16f, fillPaint);
        strokePaint.setColor(Color.argb(36, 255, 255, 255));
        canvas.drawRoundRect(rect, 16f, 16f, strokePaint);

        // Stylized wind streamlines on right half
        float mapL = l + w * 0.44f;
        float mapR = l + w - 12f;
        float mapT = t + 12f;
        float mapB = t + h - 12f;
        rect.set(mapL, mapT, mapR, mapB);
        fillPaint.setColor(Color.rgb(22, 25, 33));
        canvas.drawRoundRect(rect, 12f, 12f, fillPaint);

        canvas.save();
        sparkPath.reset();
        sparkPath.addRoundRect(rect, 12f, 12f, Path.Direction.CW);
        canvas.clipPath(sparkPath);
        strokePaint.setColor(Color.argb(42, 148, 163, 184));
        strokePaint.setStrokeWidth(1.2f);
        for (int row = 0; row < 5; row++) {
            float sy = mapT + 14f + row * ((mapB - mapT - 24f) / 4f);
            windPath.reset();
            windPath.moveTo(mapL - 8f, sy + (row % 2 == 0 ? 6f : -4f));
            windPath.quadTo((mapL + mapR) * 0.5f, sy - 10f + row * 2f, mapR + 8f, sy + 4f);
            canvas.drawPath(windPath, strokePaint);
        }
        canvas.restore();

        // Center compass pin + direction arrow
        float cx = (mapL + mapR) * 0.5f;
        float cy = (mapT + mapB) * 0.5f;
        fillPaint.setColor(Color.argb(35, 56, 189, 248));
        canvas.drawCircle(cx, cy, 24f, fillPaint);
        fillPaint.setColor(Color.WHITE);
        canvas.drawCircle(cx, cy, 13f, fillPaint);
        double rad = Math.toRadians(windDir);
        strokePaint.setColor(Color.rgb(22, 25, 33));
        strokePaint.setStrokeWidth(2.4f);
        canvas.drawLine(cx - (float) Math.sin(rad) * 6f, cy + (float) Math.cos(rad) * 6f,
                cx + (float) Math.sin(rad) * 7f, cy - (float) Math.cos(rad) * 7f, strokePaint);

        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.WHITE);
        paint.setTextSize(13.5f);
        canvas.drawText("Bản đồ gió", l + 16f, t + 28f, paint);

        paint.setTextSize(19f);
        canvas.drawText(wind + " km/h", l + 16f, t + h * 0.58f, paint);

        paint.setTypeface(Typeface.SANS_SERIF);
        paint.setColor(Color.argb(165, 255, 255, 255));
        paint.setTextSize(12f);
        canvas.drawText("Hướng: " + windCompassVi(windDir), l + 16f, t + h - 22f, paint);
    }

    private String windCompassVi(int deg) {
        String[] dirs = {"Bắc", "Đông Bắc", "Đông", "Đông Nam", "Nam", "Tây Nam", "Tây", "Tây Bắc"};
        int idx = Math.round(((deg % 360) + 360) % 360 / 45f) % 8;
        return dirs[idx];
    }

    private void drawTinyWeatherIcon(Canvas canvas, String ic, float cx, float cy, float r) {
        if ("clear".equals(ic)) {
            fillPaint.setColor(Color.rgb(251, 191, 36));
            canvas.drawCircle(cx, cy, r * 0.62f, fillPaint);
            strokePaint.setColor(Color.rgb(251, 191, 36));
            strokePaint.setStrokeWidth(1.5f);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                canvas.drawLine(cx + (float) Math.cos(a) * r * 0.78f, cy + (float) Math.sin(a) * r * 0.78f,
                        cx + (float) Math.cos(a) * r * 1.05f, cy + (float) Math.sin(a) * r * 1.05f, strokePaint);
            }
            return;
        }
        if ("moon".equals(ic)) {
            strokePaint.setColor(Color.rgb(226, 232, 240));
            strokePaint.setStrokeWidth(2.0f);
            rect.set(cx - r * 0.6f, cy - r * 0.6f, cx + r * 0.6f, cy + r * 0.6f);
            canvas.drawArc(rect, 35f, 235f, false, strokePaint);
            return;
        }
        if ("partly_cloudy".equals(ic)) {
            fillPaint.setColor(Color.rgb(251, 191, 36));
            canvas.drawCircle(cx - r * 0.35f, cy - r * 0.25f, r * 0.42f, fillPaint);
        }
        // Cloud base
        fillPaint.setColor(Color.rgb(203, 213, 225));
        canvas.drawCircle(cx - r * 0.25f, cy + r * 0.05f, r * 0.42f, fillPaint);
        canvas.drawCircle(cx + r * 0.22f, cy - r * 0.02f, r * 0.50f, fillPaint);
        rect.set(cx - r * 0.68f, cy - r * 0.05f, cx + r * 0.72f, cy + r * 0.48f);
        canvas.drawRoundRect(rect, r * 0.26f, r * 0.26f, fillPaint);

        if ("rain".equals(ic)) {
            strokePaint.setColor(Color.rgb(56, 189, 248));
            strokePaint.setStrokeWidth(1.6f);
            canvas.drawLine(cx - r * 0.3f, cy + r * 0.6f, cx - r * 0.45f, cy + r * 0.95f, strokePaint);
            canvas.drawLine(cx + r * 0.2f, cy + r * 0.6f, cx + r * 0.05f, cy + r * 0.95f, strokePaint);
        } else if ("storm".equals(ic)) {
            fillPaint.setColor(Color.rgb(250, 204, 21));
            windPath.reset();
            windPath.moveTo(cx + r * 0.05f, cy + r * 0.45f);
            windPath.lineTo(cx - r * 0.22f, cy + r * 0.85f);
            windPath.lineTo(cx + r * 0.02f, cy + r * 0.85f);
            windPath.lineTo(cx - r * 0.12f, cy + r * 1.15f);
            windPath.lineTo(cx + r * 0.28f, cy + r * 0.72f);
            windPath.lineTo(cx + r * 0.04f, cy + r * 0.72f);
            windPath.close();
            canvas.drawPath(windPath, fillPaint);
        }
    }
}
