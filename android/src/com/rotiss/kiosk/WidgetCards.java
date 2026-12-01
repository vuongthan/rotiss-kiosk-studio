package com.rotiss.kiosk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

public class WidgetCards {
    public static GradientDrawable makeCardBg(int bgColor, float opacity, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        int alpha = Math.max(0, Math.min(255, Math.round(opacity * 255)));
        gd.setColor(Color.argb(alpha, Color.red(bgColor), Color.green(bgColor), Color.blue(bgColor)));
        gd.setCornerRadius(radiusDp);
        gd.setStroke(1, Color.argb(30, 255, 255, 255));
        return gd;
    }

    public static void drawNeumorphBox(Canvas c, Paint p, RectF r,
                                       float left, float top, float right, float bottom,
                                       float radius, boolean inset) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        if (inset) {
            r.set(left, top, right, bottom);
            p.setColor(Color.rgb(192, 200, 212));
            c.drawRoundRect(r, radius, radius, p);

            r.set(left + 1.6f, top + 1.6f, right, bottom);
            p.setColor(Color.argb(225, 255, 255, 255));
            c.drawRoundRect(r, radius, radius, p);

            r.set(left + 1.6f, top + 1.6f, right - 1.6f, bottom - 1.6f);
            p.setColor(Color.rgb(220, 224, 231));
            c.drawRoundRect(r, Math.max(2f, radius - 1.2f), Math.max(2f, radius - 1.2f), p);
            return;
        }

        // Raised outer dual shadows: bottom-right cool grey + top-left white highlight
        for (int i = 4; i >= 1; i--) {
            float off = i * 1.5f;
            float spread = i * 0.7f;
            p.setColor(Color.argb(14 + (5 - i) * 7, 152, 163, 180));
            r.set(left + off - spread, top + off - spread, right + off + spread, bottom + off + spread);
            c.drawRoundRect(r, radius + spread, radius + spread, p);

            p.setColor(Color.argb(26 + (5 - i) * 16, 255, 255, 255));
            r.set(left - off - spread, top - off - spread, right - off + spread, bottom - off + spread);
            c.drawRoundRect(r, radius + spread, radius + spread, p);
        }

        r.set(left, top, right, bottom);
        LinearGradient lg = new LinearGradient(left, top, right, bottom,
                Color.rgb(236, 238, 242), Color.rgb(224, 227, 233), Shader.TileMode.CLAMP);
        p.setShader(lg);
        c.drawRoundRect(r, radius, radius, p);
        p.setShader(null);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f);
        p.setColor(Color.argb(175, 255, 255, 255));
        c.drawRoundRect(r, radius, radius, p);
        p.setStyle(Paint.Style.FILL);
    }

    public static class NeumorphBackdropView extends View {
        private final float radius;
        private final float pad;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public NeumorphBackdropView(Context ctx, float radius, float padPx) {
            super(ctx);
            this.radius = radius;
            this.pad = padPx;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= pad * 2 || h <= pad * 2) return;
            drawNeumorphBox(c, paint, rect, pad, pad, w - pad, h - pad, radius, false);
            // Tactile cobalt focus dot at top-right (signature detail)
            float dx = w - pad - 14f;
            float dy = pad + 14f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(46, 37, 99, 235));
            c.drawCircle(dx, dy, 6.5f, paint);
            paint.setColor(Color.rgb(37, 99, 235));
            c.drawCircle(dx, dy, 3.2f, paint);
        }
    }

    public static class NeumorphVolumeBar extends View {
        private int progress = 50;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public NeumorphVolumeBar(Context ctx) {
            super(ctx);
        }

        public void setVolume(int vol) {
            int v = Math.max(0, Math.min(100, vol));
            if (v != progress) {
                progress = v;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 20 || h <= 6) return;
            float cy = h / 2f;
            float th = 9f;
            float padX = 10f;
            drawNeumorphBox(c, paint, rect, padX, cy - th / 2f, w - padX, cy + th / 2f, th / 2f, true);

            float usable = (w - padX * 2f) * (progress / 100f);
            if (usable > 3f) {
                LinearGradient fg = new LinearGradient(padX, cy, padX + usable, cy,
                        Color.rgb(37, 99, 235), Color.rgb(59, 130, 246), Shader.TileMode.CLAMP);
                paint.setShader(fg);
                rect.set(padX + 1.5f, cy - th / 2f + 1.5f, padX + usable, cy + th / 2f - 1.5f);
                c.drawRoundRect(rect, th / 2f, th / 2f, paint);
                paint.setShader(null);
            }

            float kx = padX + usable;
            paint.setColor(Color.argb(95, 140, 150, 166));
            c.drawCircle(kx + 1.5f, cy + 2f, 7.5f, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(kx, cy, 7.2f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f);
            paint.setColor(Color.argb(120, 203, 213, 225));
            c.drawCircle(kx, cy, 7.2f, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    public static void drawDottedRule(Canvas c, Paint p, float x1, float x2, float y, int color) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        for (float x = x1; x <= x2 - 2f; x += 6f) {
            c.drawRect(x, y - 1f, x + 2.4f, y + 1.4f, p);
        }
    }

    public static void drawRetroSegBar(Canvas c, Paint p, RectF r,
                                       float left, float top, float right, float bottom,
                                       int pct, int numSegs, int ink) {
        p.setShader(null);
        float bh = bottom - top;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f);
        p.setColor(ink);
        c.drawLine(left, top, left, bottom, p);
        c.drawLine(left, top, left + 4f, top, p);
        c.drawLine(left, bottom, left + 4f, bottom, p);
        c.drawLine(right, top, right, bottom, p);
        c.drawLine(right - 4f, top, right, top, p);
        c.drawLine(right - 4f, bottom, right, bottom, p);

        float innerL = left + 5f;
        float innerR = right - 5f;
        float gap = 3.5f;
        float segW = (innerR - innerL - gap * (numSegs - 1)) / numSegs;
        int filled = Math.round((Math.max(0, Math.min(100, pct)) / 100f) * numSegs);
        for (int i = 0; i < numSegs; i++) {
            float sx = innerL + i * (segW + gap);
            r.set(sx, top + 1.5f, sx + segW, bottom - 1.5f);
            if (i < filled) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(ink);
                c.drawRect(r, p);
            } else {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.2f);
                p.setColor(ink);
                c.drawRect(r, p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.argb(120, Color.red(ink), Color.green(ink), Color.blue(ink)));
                c.drawRect(sx + segW * 0.35f, top + bh * 0.35f, sx + segW * 0.65f, bottom - bh * 0.35f, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    public static void drawPixelSprite(Canvas c, Paint p, String[] rows, float x, float y, float px, int ink) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(ink);
        float s = Math.max(2f, px - 1f);
        for (int r = 0; r < rows.length; r++) {
            String line = rows[r];
            for (int col = 0; col < line.length(); col++) {
                if (line.charAt(col) == '#') {
                    c.drawRect(x + col * px, y + r * px, x + col * px + s, y + r * px + s, p);
                }
            }
        }
    }

    public static class RetroBackdropView extends View {
        private final Paint paint = new Paint();

        public RetroBackdropView(Context ctx) {
            super(ctx);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 8 || h <= 8) return;
            int ink = Color.rgb(36, 32, 25);
            int dot = Color.argb(115, 36, 32, 25);
            drawDottedRule(c, paint, 2f, w - 2f, 1.5f, dot);
            drawDottedRule(c, paint, 2f, w - 2f, h - 1.5f, dot);
            paint.setColor(dot);
            for (float y = 6f; y < h - 4f; y += 6f) {
                c.drawRect(0.5f, y, 2.5f, y + 2.2f, paint);
                c.drawRect(w - 2.5f, y, w - 0.5f, y + 2.2f, paint);
            }
            paint.setColor(ink);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f);
            float bl = 9f;
            c.drawLine(1f, 1f, bl, 1f, paint);
            c.drawLine(1f, 1f, 1f, bl, paint);
            c.drawLine(w - bl, h - 1f, w - 1f, h - 1f, paint);
            c.drawLine(w - 1f, h - bl, w - 1f, h - 1f, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    public static class RetroBlockBar extends View {
        private int progress = 50;
        private final Paint paint = new Paint();
        private final RectF rect = new RectF();

        public RetroBlockBar(Context ctx) { super(ctx); }

        public void setVolume(int vol) {
            int v = Math.max(0, Math.min(100, vol));
            if (v != progress) {
                progress = v;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 20 || h <= 6) return;
            drawRetroSegBar(c, paint, rect, 2f, 2f, w - 2f, h - 2f, progress, 12, Color.rgb(36, 32, 25));
        }
    }

    public static void drawLiquidGlassBox(Canvas c, Paint p, RectF r,
                                          float left, float top, float right, float bottom,
                                          float radius, int glowColor, boolean cornerRivets) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        int gr = Color.red(glowColor), gg = Color.green(glowColor), gb = Color.blue(glowColor);

        // 1. Soft colored refractive caustic bloom under bottom edge
        for (int i = 4; i >= 1; i--) {
            float sp = i * 2.2f;
            float dy = i * 1.8f;
            p.setColor(Color.argb(12 + (5 - i) * 7, gr, gg, gb));
            r.set(left - sp * 0.4f, top + dy, right + sp * 0.4f, bottom + dy + sp);
            c.drawRoundRect(r, radius + sp * 0.4f, radius + sp * 0.4f, p);
        }

        // 2. Frosted translucent crystal fill
        r.set(left, top, right, bottom);
        LinearGradient fg = new LinearGradient(left, top, right, bottom,
                Color.argb(132, 255, 255, 255), Color.argb(62, 224, 238, 252), Shader.TileMode.CLAMP);
        p.setShader(fg);
        c.drawRoundRect(r, radius, radius, p);
        p.setShader(null);

        // 3. Soft glossy upper-left specular reflection highlight
        float hw = (right - left) * 0.72f;
        float hh = (bottom - top) * 0.44f;
        LinearGradient hg = new LinearGradient(left, top, left + hw * 0.5f, top + hh,
                Color.argb(92, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP);
        p.setShader(hg);
        r.set(left + 2f, top + 2f, left + hw, top + hh);
        c.drawRoundRect(r, Math.max(4f, radius - 2f), Math.max(4f, radius - 2f), p);
        p.setShader(null);

        // 4. Crisp double specular refractive rim
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f);
        p.setColor(Color.argb(215, 255, 255, 255));
        r.set(left, top, right, bottom);
        c.drawRoundRect(r, radius, radius, p);

        if (cornerRivets) {
            p.setStrokeWidth(1.2f);
            p.setColor(Color.argb(180, 255, 255, 255));
            float off = 12f;
            c.drawCircle(left + off, top + off, 3.2f, p);
            c.drawCircle(right - off, top + off, 3.2f, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    public static class LiquidGlassBackdropView extends View {
        private final float radius;
        private final float pad;
        private final int glowColor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public LiquidGlassBackdropView(Context ctx, float radius, float padPx, int glowColor) {
            super(ctx);
            this.radius = radius;
            this.pad = padPx;
            this.glowColor = glowColor;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= pad * 2 || h <= pad * 2) return;
            drawLiquidGlassBox(c, paint, rect, pad, pad, w - pad, h - pad, radius, glowColor, true);
        }
    }

    public static class LiquidGlassVolumeBar extends View {
        private int progress = 50;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public LiquidGlassVolumeBar(Context ctx) { super(ctx); }

        public void setVolume(int vol) {
            int v = Math.max(0, Math.min(100, vol));
            if (v != progress) {
                progress = v;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 20 || h <= 6) return;
            float r = h / 2f;
            rect.set(2f, 2f, w - 2f, h - 2f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(135, 30, 41, 59));
            c.drawRoundRect(rect, r, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.2f);
            paint.setColor(Color.argb(120, 255, 255, 255));
            c.drawRoundRect(rect, r, r, paint);
            paint.setStyle(Paint.Style.FILL);

            float usable = Math.max(8f, (w - 8f) * (progress / 100f));
            if (progress > 0) {
                LinearGradient fg = new LinearGradient(4f, 0, 4f + usable, 0,
                        Color.rgb(103, 232, 249), Color.rgb(34, 211, 238), Shader.TileMode.CLAMP);
                paint.setShader(fg);
                rect.set(4f, 4f, Math.min(w - 4f, 4f + usable), h - 4f);
                c.drawRoundRect(rect, r, r, paint);
                paint.setShader(null);
            }
        }
    }

    public static Typeface getTypeface(String fam) {
        if ("serif".equals(fam)) return Typeface.SERIF;
        if ("mono".equals(fam)) return Typeface.MONOSPACE;
        return Typeface.SANS_SERIF;
    }

    public static class WeatherIconView extends View {
        private String icon = "partly_cloudy";
        private int accentColor = Color.parseColor("#38bdf8");
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        public WeatherIconView(Context ctx) { super(ctx); }

        public void setState(String icon, int accentColor) {
            this.icon = icon != null ? icon : "partly_cloudy";
            this.accentColor = accentColor;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) * 0.24f;
            p.setStyle(Paint.Style.FILL);
            if ("clear".equals(icon) || "partly_cloudy".equals(icon)) {
                p.setColor(Color.parseColor("#fbbf24"));
                c.drawCircle("clear".equals(icon) ? cx : cx + r * 0.45f, "clear".equals(icon) ? cy : cy - r * 0.35f, r, p);
            }
            if (!"clear".equals(icon)) {
                p.setColor(Color.argb(235, 226, 232, 240));
                c.drawCircle(cx - r * 0.45f, cy + r * 0.1f, r * 0.72f, p);
                c.drawCircle(cx + r * 0.2f, cy - r * 0.05f, r * 0.85f, p);
                c.drawCircle(cx + r * 0.75f, cy + r * 0.15f, r * 0.62f, p);
                c.drawRect(cx - r * 0.9f, cy + r * 0.15f, cx + r * 0.95f, cy + r * 0.78f, p);
            }
            if ("rain".equals(icon) || "storm".equals(icon)) {
                p.setColor(accentColor);
                p.setStrokeWidth(3f);
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int i = -1; i <= 1; i++) {
                    float rx = cx + i * r * 0.55f;
                    c.drawLine(rx, cy + r * 0.95f, rx - 4f, cy + r * 1.45f, p);
                }
            }
        }
    }

    public static class WeatherCardView extends LinearLayout {
        private final TextView cityTv;
        private final TextView tempTv;
        private final TextView metaTv;
        private final WeatherIconView iconView;

        public WeatherCardView(Context ctx) {
            super(ctx);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(18, 12, 18, 12);

            LinearLayout left = new LinearLayout(ctx);
            left.setOrientation(VERTICAL);
            LayoutParams lpLeft = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            addView(left, lpLeft);

            cityTv = new TextView(ctx);
            cityTv.setAllCaps(true);
            cityTv.setTypeface(null, Typeface.BOLD);
            left.addView(cityTv);

            tempTv = new TextView(ctx);
            tempTv.setTypeface(null, Typeface.BOLD);
            left.addView(tempTv);

            metaTv = new TextView(ctx);
            left.addView(metaTv);

            iconView = new WeatherIconView(ctx);
            addView(iconView, new LayoutParams(76, 76));
        }

        public void configure(int textColor, int accentColor, String fontFam, float scale, String defaultCity, int boxW, int boxH) {
            float k = Math.max(0.55f, Math.min(boxW / 410f, boxH / 130f)) * scale;
            setPadding(Math.round(16 * k), Math.round(10 * k), Math.round(16 * k), Math.round(10 * k));
            LayoutParams icLp = (LayoutParams) iconView.getLayoutParams();
            int icSz = Math.max(36, Math.round(76 * k));
            icLp.width = icSz;
            icLp.height = icSz;
            iconView.setLayoutParams(icLp);

            Typeface tf = getTypeface(fontFam);
            cityTv.setTypeface(tf, Typeface.BOLD);
            cityTv.setTextColor(accentColor);
            cityTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * k);
            if (cityTv.getText().length() == 0) cityTv.setText(defaultCity);

            tempTv.setTypeface(tf, Typeface.BOLD);
            tempTv.setTextColor(textColor);
            tempTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f * k);
            if (tempTv.getText().length() == 0) tempTv.setText("--°C");

            metaTv.setTypeface(tf);
            metaTv.setTextColor(textColor);
            metaTv.setAlpha(0.85f);
            metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * k);
            if (metaTv.getText().length() == 0) metaTv.setText("Đang kết nối thời tiết...");
            iconView.setState("partly_cloudy", accentColor);
        }

        public void updateData(JSONObject wx, int accentColor) {
            if (wx == null) return;
            cityTv.setText(wx.optString("city", "TP.HCM"));
            tempTv.setText(wx.optString("temp", "--") + "°C");
            String desc = wx.optString("desc", "");
            String tmin = wx.optString("tempMin", "--");
            String tmax = wx.optString("tempMax", "--");
            metaTv.setText(desc + " • " + tmin + "° / " + tmax + "°");
            iconView.setState(wx.optString("icon", "partly_cloudy"), accentColor);
        }
    }

    public static class TodoCardView extends LinearLayout {
        private final TextView titleTv;
        private final LinearLayout listBox;

        public TodoCardView(Context ctx) {
            super(ctx);
            setOrientation(VERTICAL);
            setPadding(18, 12, 18, 12);

            titleTv = new TextView(ctx);
            titleTv.setTypeface(null, Typeface.BOLD);
            addView(titleTv);

            ScrollView sv = new ScrollView(ctx);
            sv.setVerticalScrollBarEnabled(false);
            listBox = new LinearLayout(ctx);
            listBox.setOrientation(VERTICAL);
            sv.addView(listBox);
            addView(sv, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        }

        public void configure(String title, JSONArray todos, int textColor, int accentColor, String fontFam, float scale, int boxW, int boxH) {
            float k = Math.max(0.7f, Math.min(1.6f, boxH / 145f)) * scale;
            setPadding(Math.round(16 * k), Math.round(10 * k), Math.round(16 * k), Math.round(10 * k));
            Typeface tf = getTypeface(fontFam);
            titleTv.setTypeface(tf, Typeface.BOLD);
            titleTv.setTextColor(accentColor);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * k);
            titleTv.setText(title != null ? title : "NHẮC VIỆC HÔM NAY");
            titleTv.setPadding(0, 0, 0, Math.round(6 * k));

            listBox.removeAllViews();
            if (todos == null || todos.length() == 0) {
                TextView empty = new TextView(getContext());
                empty.setText("Chưa có nhắc việc");
                empty.setTextColor(textColor);
                empty.setAlpha(0.6f);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * k);
                listBox.addView(empty);
                return;
            }
            for (int i = 0; i < todos.length(); i++) {
                JSONObject item = todos.optJSONObject(i);
                if (item == null) continue;
                boolean done = item.optBoolean("done", false);
                String time = item.optString("time", "");
                String text = item.optString("text", "");

                LinearLayout row = new LinearLayout(getContext());
                row.setOrientation(HORIZONTAL);
                row.setPadding(0, Math.round(4 * k), 0, Math.round(4 * k));

                TextView tm = new TextView(getContext());
                tm.setText(time);
                tm.setTextColor(accentColor);
                tm.setTypeface(tf, Typeface.BOLD);
                tm.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * k);
                tm.setPadding(0, 0, Math.round(10 * k), 0);
                row.addView(tm);

                TextView tx = new TextView(getContext());
                tx.setText(text);
                tx.setTextColor(textColor);
                tx.setTypeface(tf);
                tx.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * k);
                if (done) {
                    tx.setPaintFlags(tx.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                    row.setAlpha(0.45f);
                }
                row.addView(tx, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
                listBox.addView(row);
            }
        }
    }

    public interface MediaActionListener {
        void onAction(String action);
    }

    public static class MediaCardView extends LinearLayout {
        private final ImageView thumbIv;
        private final TextView appTv;
        private final TextView queuePillTv;
        private final TextView titleTv;
        private final TextView artistTv;
        private final Button btnPrev, btnPlay, btnNext, btnVolDown, btnVolUp;
        private final TextView volTv;
        private final NeumorphVolumeBar volBar;
        private final RetroBlockBar retroBar;
        private final LiquidGlassVolumeBar liquidBar;
        private boolean neumorph = false;
        private boolean retro = false;
        private boolean liquidGlass = false;
        private boolean liquid2 = false;
        private boolean isPlayingState = false;

        public MediaCardView(Context ctx, final MediaActionListener listener) {
            super(ctx);
            setOrientation(VERTICAL);
            setPadding(16, 10, 16, 10);

            LinearLayout top = new LinearLayout(ctx);
            top.setOrientation(HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.setClickable(true);
            top.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (listener != null) listener.onAction("open_queue");
                }
            });
            addView(top, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

            thumbIv = new ImageView(ctx);
            thumbIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbIv.setBackgroundColor(Color.argb(30, 255, 255, 255));
            LayoutParams lpThumb = new LayoutParams(84, 58);
            lpThumb.setMargins(0, 0, 12, 0);
            top.addView(thumbIv, lpThumb);

            LinearLayout info = new LinearLayout(ctx);
            info.setOrientation(VERTICAL);
            top.addView(info, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout appRow = new LinearLayout(ctx);
            appRow.setOrientation(HORIZONTAL);
            appRow.setGravity(Gravity.CENTER_VERTICAL);
            info.addView(appRow, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            appTv = new TextView(ctx);
            appTv.setTypeface(null, Typeface.BOLD);
            appTv.setSingleLine(true);
            appRow.addView(appTv, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

            queuePillTv = new TextView(ctx);
            queuePillTv.setText("≡ List");
            queuePillTv.setTypeface(null, Typeface.BOLD);
            queuePillTv.setSingleLine(true);
            queuePillTv.setPadding(8, 2, 8, 2);
            appRow.addView(queuePillTv, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

            titleTv = new TextView(ctx);
            titleTv.setTypeface(null, Typeface.BOLD);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(titleTv);

            artistTv = new TextView(ctx);
            artistTv.setSingleLine(true);
            artistTv.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(artistTv);

            LinearLayout ctrl = new LinearLayout(ctx);
            ctrl.setOrientation(HORIZONTAL);
            ctrl.setGravity(Gravity.CENTER_VERTICAL);
            ctrl.setPadding(0, 8, 0, 0);
            addView(ctrl, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            btnPrev = makeCtrlBtn(ctx, "|<", "prev", listener, 1f);
            btnPlay = makeCtrlBtn(ctx, ">", "play_pause", listener, 1.25f);
            btnNext = makeCtrlBtn(ctx, ">|", "next", listener, 1f);
            ctrl.addView(btnPrev);
            ctrl.addView(btnPlay);
            ctrl.addView(btnNext);

            View spacer = new View(ctx);
            ctrl.addView(spacer, new LayoutParams(12, 1));

            btnVolDown = makeCtrlBtn(ctx, "V-", "vol_down", listener, 1f);
            volTv = new TextView(ctx);
            volTv.setPadding(6, 0, 6, 0);
            volTv.setGravity(Gravity.CENTER);
            volTv.setTypeface(null, Typeface.BOLD);
            btnVolUp = makeCtrlBtn(ctx, "V+", "vol_up", listener, 1f);
            ctrl.addView(btnVolDown);
            ctrl.addView(volTv, new LayoutParams(48, LayoutParams.WRAP_CONTENT));
            ctrl.addView(btnVolUp);

            volBar = new NeumorphVolumeBar(ctx);
            volBar.setVisibility(GONE);
            addView(volBar, new LayoutParams(LayoutParams.MATCH_PARENT, 18));

            retroBar = new RetroBlockBar(ctx);
            retroBar.setVisibility(GONE);
            LayoutParams rblp = new LayoutParams(LayoutParams.MATCH_PARENT, 15);
            rblp.setMargins(0, 4, 0, 2);
            addView(retroBar, rblp);

            liquidBar = new LiquidGlassVolumeBar(ctx);
            liquidBar.setVisibility(GONE);
            LayoutParams lblp = new LayoutParams(LayoutParams.MATCH_PARENT, 14);
            lblp.setMargins(0, 4, 0, 2);
            addView(liquidBar, lblp);
        }

        private Drawable makeBtnBg(boolean neu, boolean activePill) {
            if (liquid2) {
                NineSliceDrawable d = GlassAssets.button(activePill);
                if (d != null) return d;
            }
            if (liquidGlass) {
                GradientDrawable gd = new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        activePill
                                ? new int[]{Color.rgb(34, 211, 238), Color.rgb(2, 132, 199)}
                                : new int[]{Color.argb(175, 255, 255, 255), Color.argb(95, 226, 238, 252)}
                );
                gd.setCornerRadius(999f);
                gd.setStroke(2, Color.argb(220, 255, 255, 255));
                return gd;
            }
            if (retro) {
                GradientDrawable gd = new GradientDrawable();
                gd.setColor(activePill ? Color.rgb(36, 32, 25) : Color.rgb(216, 208, 191));
                gd.setCornerRadius(2f);
                gd.setStroke(2, Color.rgb(36, 32, 25));
                return gd;
            }
            if (!neu) {
                GradientDrawable gd = new GradientDrawable();
                gd.setColor(Color.argb(42, 255, 255, 255));
                gd.setCornerRadius(14f);
                return gd;
            }
            GradientDrawable gd = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    activePill
                            ? new int[]{Color.rgb(154, 162, 176), Color.rgb(131, 140, 156)}
                            : new int[]{Color.rgb(238, 240, 244), Color.rgb(218, 223, 232)}
            );
            gd.setCornerRadius(16f);
            gd.setStroke(2, activePill ? Color.rgb(168, 176, 190) : Color.rgb(255, 255, 255));
            return gd;
        }

        public void setNeumorph(boolean neu) {
            this.neumorph = neu;
            refreshSkin();
        }

        public void setRetro(boolean r) {
            this.retro = r;
            refreshSkin();
        }

        public void setLiquidGlass(boolean lg) {
            this.liquidGlass = lg;
            refreshSkin();
        }

        public void setLiquid2(boolean v) {
            this.liquid2 = v;
            if (v) {
                this.liquidGlass = true;
                GlassAssets.ensure(getContext());
            }
            refreshSkin();
        }

        private void refreshSkin() {
            volBar.setVisibility(neumorph ? VISIBLE : GONE);
            retroBar.setVisibility(retro ? VISIBLE : GONE);
            liquidBar.setVisibility(liquidGlass ? VISIBLE : GONE);
            if (liquidGlass) {
                GradientDrawable tbg = new GradientDrawable();
                tbg.setColor(Color.argb(115, 255, 255, 255));
                tbg.setCornerRadius(12f);
                tbg.setStroke(2, Color.argb(200, 255, 255, 255));
                thumbIv.setBackground(tbg);
            } else if (retro) {
                GradientDrawable tbg = new GradientDrawable();
                tbg.setColor(Color.rgb(196, 187, 167));
                tbg.setCornerRadius(2f);
                tbg.setStroke(2, Color.rgb(36, 32, 25));
                thumbIv.setBackground(tbg);
            } else if (neumorph) {
                GradientDrawable tbg = new GradientDrawable();
                tbg.setColor(Color.rgb(216, 220, 228));
                tbg.setCornerRadius(10f);
                tbg.setStroke(2, Color.rgb(196, 203, 214));
                thumbIv.setBackground(tbg);
            } else {
                thumbIv.setBackgroundColor(Color.argb(30, 255, 255, 255));
            }
            Button[] btns = {btnPrev, btnPlay, btnNext, btnVolDown, btnVolUp};
            for (Button b : btns) {
                boolean active = (neumorph || retro || liquidGlass) && b == btnPlay && isPlayingState;
                b.setBackground(makeBtnBg(neumorph, active));
            }
        }

        private Button makeCtrlBtn(Context ctx, String label, final String cmd, final MediaActionListener listener, float weight) {
            Button b = new Button(ctx);
            b.setText(label);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
            b.setTypeface(null, Typeface.BOLD);
            b.setPadding(8, 6, 8, 6);
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(Color.argb(42, 255, 255, 255));
            gd.setCornerRadius(14f);
            b.setBackground(gd);
            LayoutParams lp = new LayoutParams(0, 74, weight);
            lp.setMargins(0, 0, 6, 0);
            b.setLayoutParams(lp);
            b.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (listener != null) listener.onAction(cmd);
                }
            });
            return b;
        }

        public void configure(int textColor, int accentColor, String fontFam, float scale, int boxW, int boxH) {
            float k = Math.max(0.58f, Math.min(boxW / 410f, boxH / 195f)) * scale;
            setPadding(Math.round(14 * k), Math.round(10 * k), Math.round(14 * k), Math.round((retro ? 12 : 10) * k));
            LayoutParams thLp = (LayoutParams) thumbIv.getLayoutParams();
            thLp.width = Math.max(40, Math.round(84 * k));
            thLp.height = Math.max(30, Math.round(58 * k));
            thLp.setMargins(0, 0, Math.round(12 * k), 0);
            thumbIv.setLayoutParams(thLp);

            Typeface tf = getTypeface(fontFam);
            appTv.setTypeface(tf, Typeface.BOLD);
            appTv.setTextColor(accentColor);
            appTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f * k);

            queuePillTv.setTypeface(tf, Typeface.BOLD);
            queuePillTv.setTextColor(accentColor);
            queuePillTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(9f, 10f * k));
            queuePillTv.setPadding(Math.round(7 * k), Math.round(2 * k), Math.round(7 * k), Math.round(2 * k));
            GradientDrawable qbg = new GradientDrawable();
            qbg.setColor(Color.argb(34, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)));
            qbg.setCornerRadius(Math.round(10 * k));
            queuePillTv.setBackground(qbg);

            titleTv.setTypeface(tf, Typeface.BOLD);
            titleTv.setTextColor(textColor);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * k);

            artistTv.setTypeface(tf);
            artistTv.setTextColor(textColor);
            artistTv.setAlpha(0.82f);
            artistTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * k);

            volTv.setTextColor(textColor);
            volTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * k);

            Button[] btns = {btnPrev, btnPlay, btnNext, btnVolDown, btnVolUp};
            int bh = Math.max((neumorph || retro || liquidGlass) ? 30 : 36, Math.round(((neumorph || retro || liquidGlass) ? (retro ? 48 : 54) : 70) * k));
            float bfs = Math.max(12f, (retro ? 15f : 18f) * k);
            for (Button b : btns) {
                boolean active = (neumorph || retro || liquidGlass) && b == btnPlay && isPlayingState;
                b.setTextColor(active ? (retro ? Color.rgb(206, 197, 179) : Color.WHITE) : textColor);
                b.setTypeface(tf, Typeface.BOLD);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, bfs);
                b.setBackground(makeBtnBg(neumorph, active));
                LayoutParams blp = (LayoutParams) b.getLayoutParams();
                blp.height = bh;
                b.setLayoutParams(blp);
            }
            LayoutParams vlp = (LayoutParams) volTv.getLayoutParams();
            vlp.width = Math.max(36, Math.round(48 * k));
            volTv.setLayoutParams(vlp);

            if (titleTv.getText().length() == 0) {
                appTv.setText("Windows Media");
                titleTv.setText("Chờ kết nối PC Server...");
                artistTv.setText("Mở YouTube/Spotify trên PC");
                volTv.setText("--%");
            }
        }

        public void updateData(JSONObject media, Bitmap thumbBmp) {
            if (media == null) return;
            String app = friendlyApp(media.optString("app", ""));
            String status = media.optString("status", "Stopped");
            String title = media.optString("title", "");
            String artist = media.optString("artist", "");
            int vol = media.optInt("volume", 50);
            boolean muted = media.optBoolean("muted", false);

            isPlayingState = "Playing".equalsIgnoreCase(status);
            appTv.setText(retro ? (app + " • " + status).toUpperCase() : (app + " • " + status));
            String tDisp = title.length() > 0 ? title : "Không có media đang phát";
            String aDisp = artist.length() > 0 ? artist : "Sẵn sàng điều khiển PC";
            titleTv.setText(retro ? tDisp.toUpperCase() : tDisp);
            artistTv.setText(retro ? aDisp.toUpperCase() : aDisp);
            btnPlay.setText(isPlayingState ? "||" : ">");
            if (neumorph || retro || liquidGlass) {
                btnPlay.setBackground(makeBtnBg(neumorph, isPlayingState));
                btnPlay.setTextColor(isPlayingState
                        ? (retro ? Color.rgb(206, 197, 179) : Color.WHITE)
                        : (retro ? Color.rgb(36, 32, 25) : (liquidGlass ? Color.rgb(15, 23, 42) : Color.rgb(31, 36, 45))));
            }
            volBar.setVolume(muted ? 0 : vol);
            retroBar.setVolume(muted ? 0 : vol);
            liquidBar.setVolume(muted ? 0 : vol);
            volTv.setText(muted ? "MUTE" : (vol + "%"));

            if (thumbBmp != null) {
                thumbIv.setImageBitmap(thumbBmp);
            } else {
                thumbIv.setImageDrawable(null);
            }
        }

        private String friendlyApp(String appId) {
            if (appId == null || appId.length() == 0) return "Windows Media";
            String lo = appId.toLowerCase();
            if (lo.contains("308046b0af4a39cb") || lo.contains("firefox")) return "Firefox";
            if (lo.contains("chrome")) return "Chrome";
            if (lo.contains("edge")) return "Edge";
            if (lo.contains("spotify")) return "Spotify";
            return appId;
        }
    }
}
