package com.rotiss.kiosk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.Random;

public class WeatherWidgetView extends View {
    private String city = "Ho Chi Minh";
    private String tempStr = "--";
    private float tempVal = 25f;
    private String desc = "Đang tải...";
    private String minStr = "--";
    private String maxStr = "--";
    private String icon = "partly_cloudy";
    private float sunriseHour = 6.0f;
    private float sunsetHour = 18.0f;

    private int baseBgColor = Color.parseColor("#0f172a");
    private float bgOpacity = 0.78f;
    private int textColor = Color.WHITE;
    private int accentColor = Color.parseColor("#38bdf8");
    private float cornerRadius = 18f;
    private Typeface typeface = Typeface.SANS_SERIF;
    private float fontScale = 1.0f;
    private boolean neumorph = false;
    private boolean retro = false;
    private boolean liquidGlass = false;
    private int humidityVal = 78;
    private float windVal = 3.0f;
    private String sunriseStr = "06:15";
    private String sunsetStr = "17:15";

    private static final String[] RETRO_CLEAR = {
        "......##......", "..#...##...#..", "...#......#...", ".....####.....",
        "...##....##...", "..#........#..", "##..........##", "##..........##",
        "..#........#..", "...##....##...", ".....####.....", "...#......#...",
        "..#...##...#..", "......##......"
    };
    private static final String[] RETRO_PARTLY = {
        "....#..#......", "..#.####.#....", "...#....#.....", "..#..#####....",
        "....#.....##..", "...##.......#.", "..#.........#.", ".#...........#",
        ".#..........#.", "..##########.."
    };
    private static final String[] RETRO_CLOUDY = {
        ".....#####....", "...##.....##..", "..#.........#.", ".#......###..#",
        "#......#...#.#", "#..........###", ".#...........#", "..###########."
    };
    private static final String[] RETRO_RAIN = {
        ".....#####....", "...##.....##..", "..#.........#.", ".#......###..#",
        "#...........##", ".############.", "..............", "...#....#...#.",
        "..#....#...#..", "..#........#.."
    };
    private static final String[] RETRO_STORM = {
        ".....#####....", "...##.....##..", "..#.........#.", ".#...........#",
        ".############.", "......##......", ".....##.......", "....####......",
        "......#.......", "....##........"
    };
    private static final String[] RETRO_MOON = {
        ".....#####....", "...###........", "..###.........", ".####.........",
        ".####.......#.", ".#####........", "..#####...#...", "...#######....",
        ".....#####...."
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Path boltPath = new Path();
    private final Path moonPath = new Path();
    private final RectF rect = new RectF();
    private final RectF cloudRect = new RectF();
    private final RectF moonOuterRect = new RectF();
    private final RectF moonInnerRect = new RectF();

    private final float[][] drops = new float[26][4]; // x, y, len, speed
    private boolean dropsInited = false;
    private long startMs = SystemClock.uptimeMillis();
    private long nextLightningMs = 0;
    private long lightningStartMs = 0;
    private float boltSeedX = 0.75f;
    private final Random rnd = new Random(77);

    private boolean running = false;
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            invalidate();
            long interval = ("rain".equals(icon) || "storm".equals(icon)) ? 55L : 140L;
            postDelayed(this, interval);
        }
    };

    public WeatherWidgetView(Context ctx) {
        super(ctx);
        // Software layer ensures rounded clipPath works cleanly on Android 4.2.2
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        strokePaint.setStyle(Paint.Style.STROKE);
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

    public void configure(int bgColor, float bgOpacity, int textColor, int accentColor,
                          float cornerRadius, String fontFam, float fontScale, String defaultCity) {
        this.baseBgColor = bgColor;
        this.bgOpacity = bgOpacity;
        this.textColor = textColor;
        this.accentColor = accentColor;
        this.cornerRadius = cornerRadius;
        this.fontScale = fontScale > 0.2f ? fontScale : 1.0f;
        if (this.city == null || this.city.length() == 0 || "Ho Chi Minh".equals(this.city)) {
            this.city = defaultCity != null ? defaultCity : "Ho Chi Minh";
        }
        if ("serif".equals(fontFam)) this.typeface = Typeface.SERIF;
        else if ("mono".equals(fontFam)) this.typeface = Typeface.MONOSPACE;
        else this.typeface = Typeface.SANS_SERIF;
        invalidate();
    }

    public void updateData(JSONObject wx) {
        if (wx == null) return;
        this.city = wx.optString("city", this.city);
        this.tempStr = wx.optString("temp", "--");
        try {
            this.tempVal = Float.parseFloat(this.tempStr);
        } catch (Exception ignored) {
            this.tempVal = 25f;
        }
        this.desc = wx.optString("desc", "");
        this.minStr = wx.optString("tempMin", "--");
        this.maxStr = wx.optString("tempMax", "--");
        this.icon = wx.optString("icon", "partly_cloudy");
        double sr = wx.optDouble("sunriseHour", 6.0);
        double ss = wx.optDouble("sunsetHour", 18.0);
        this.sunriseHour = Double.isNaN(sr) ? 6.0f : (float) sr;
        this.sunsetHour = Double.isNaN(ss) ? 18.0f : (float) ss;
        this.humidityVal = wx.optInt("humidity", 78);
        this.windVal = (float) wx.optDouble("wind", 3.0);
        String srIso = wx.optString("sunrise", "");
        String ssIso = wx.optString("sunset", "");
        int t1 = srIso.indexOf('T');
        if (t1 >= 0 && srIso.length() >= t1 + 6) this.sunriseStr = srIso.substring(t1 + 1, t1 + 6);
        int t2 = ssIso.indexOf('T');
        if (t2 >= 0 && ssIso.length() >= t2 + 6) this.sunsetStr = ssIso.substring(t2 + 1, t2 + 6);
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

    private void initDrops(int w, int h) {
        for (int i = 0; i < drops.length; i++) {
            drops[i][0] = w * 0.28f + rnd.nextFloat() * (w * 0.78f);
            drops[i][1] = rnd.nextFloat() * h;
            drops[i][2] = 10f + rnd.nextFloat() * 14f;
            drops[i][3] = 5.5f + rnd.nextFloat() * 5.0f;
        }
        dropsInited = true;
    }

    private float smoothstep(float e0, float e1, float x) {
        float denom = (e1 - e0);
        if (Math.abs(denom) < 0.0001f) denom = 1f;
        float t = Math.max(0f, Math.min(1f, (x - e0) / denom));
        return t * t * (3f - 2f * t);
    }

    private float[] computeSkyPhase() {
        Calendar cal = Calendar.getInstance();
        float hr = cal.get(Calendar.HOUR_OF_DAY)
                + cal.get(Calendar.MINUTE) / 60f
                + cal.get(Calendar.SECOND) / 3600f;
        float dawnProg = smoothstep(sunriseHour - 0.65f, sunriseHour + 0.55f, hr);
        float duskProg = smoothstep(sunsetHour - 0.55f, sunsetHour + 0.65f, hr);
        float nightMix = hr < 12f ? (1f - dawnProg) : duskProg;
        float twilight = hr < 12f
                ? (float) Math.sin(Math.PI * dawnProg)
                : (float) Math.sin(Math.PI * duskProg);
        return new float[]{nightMix, twilight};
    }

    private int[] computeThemeColors(float nightMix, float twilight) {
        // Returns { cardTintColor, glowColor }
        // Temperature curve: <10 ice blue, 10..22 cool->soft yellow, 22..32 pale/warm yellow, 32..40 deep amber, >40 red-orange
        int tempTint;
        if (tempVal < 10f) {
            tempTint = Color.rgb(56, 189, 248); // Ice blue
        } else if (tempVal < 20f) {
            float t = (tempVal - 10f) / 10f;
            tempTint = lerpColor(Color.rgb(56, 189, 248), Color.rgb(250, 224, 107), t);
        } else if (tempVal < 30f) {
            float t = (tempVal - 20f) / 10f;
            tempTint = lerpColor(Color.rgb(253, 224, 71), Color.rgb(250, 204, 21), t);
        } else if (tempVal <= 40f) {
            float t = (tempVal - 30f) / 10f;
            tempTint = lerpColor(Color.rgb(250, 204, 21), Color.rgb(249, 115, 22), t);
        } else {
            tempTint = Color.rgb(239, 68, 34); // Blazing red-orange >40
        }

        int card, glow;
        if ("rain".equals(icon)) {
            int tint = tempVal < 10f ? Color.rgb(56, 189, 248) : Color.rgb(59, 130, 246);
            card = tint;
            glow = Color.rgb(96, 165, 250);
        } else if ("storm".equals(icon)) {
            card = Color.rgb(67, 56, 202);
            glow = Color.rgb(129, 140, 248);
        } else if ("fog".equals(icon) || "cloudy".equals(icon)) {
            card = lerpColor(Color.rgb(148, 163, 184), tempTint, 0.45f);
            glow = tempTint;
        } else if ("partly_cloudy".equals(icon)) {
            int tint = tempVal < 10f ? tempTint : lerpColor(Color.rgb(253, 230, 138), tempTint, 0.65f);
            card = tint;
            glow = tint;
        } else {
            card = tempTint;
            glow = tempTint;
        }

        if (!"rain".equals(icon) && !"storm".equals(icon)) {
            int sunsetColor = Color.rgb(249, 115, 22);
            int nightCard = tempVal < 10f ? Color.rgb(30, 96, 168) : Color.rgb(30, 58, 138);
            int nightGlow = Color.rgb(186, 230, 253);
            if (twilight > 0.01f) {
                card = lerpColor(card, sunsetColor, twilight * 0.48f);
                glow = lerpColor(glow, sunsetColor, twilight * 0.65f);
            }
            if (nightMix > 0.01f) {
                card = lerpColor(card, nightCard, nightMix * 0.85f);
                glow = lerpColor(glow, nightGlow, nightMix * 0.88f);
            }
        }
        return new int[]{card, glow};
    }

    private int lerpColor(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.rgb(r, g, bl);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        long nowMs = SystemClock.uptimeMillis();
        float elapsedSec = (nowMs - startMs) / 1000f;

        rect.set(0, 0, w, h);
        clipPath.reset();
        clipPath.addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clipPath);

        float[] sky = computeSkyPhase();
        float nightMix = sky[0];
        float twilight = sky[1];

        if (retro) {
            drawRetroWeather(canvas, w, h, elapsedSec, nightMix);
            canvas.restore();
            return;
        }

        int[] theme = computeThemeColors(nightMix, twilight);
        int cardTint = theme[0];
        int glowColor = theme[1];

        // 1. Card base background + temperature/weather/time-of-day tint gradient
        if (!neumorph && !liquidGlass) {
            int baseAlpha = Math.max(40, Math.min(245, Math.round(bgOpacity * 255)));
            int bgR = Math.round(Color.red(baseBgColor) * 0.68f + Color.red(cardTint) * 0.32f);
            int bgG = Math.round(Color.green(baseBgColor) * 0.68f + Color.green(cardTint) * 0.32f);
            int bgB = Math.round(Color.blue(baseBgColor) * 0.68f + Color.blue(cardTint) * 0.32f);
            canvas.drawColor(Color.argb(baseAlpha, bgR, bgG, bgB));
        }

        if (!liquidGlass) {
            float tintStrength = neumorph ? 0.16f : ("clear".equals(icon) ? 0.42f : ("partly_cloudy".equals(icon) ? 0.28f : 0.24f));
            if (!neumorph && (tempVal < 10f || tempVal > 35f)) tintStrength += 0.10f;
            LinearGradient cardGrad = new LinearGradient(
                    0, 0, w, h,
                    Color.argb(Math.round((neumorph ? 0.01f : 0.08f + nightMix * 0.08f) * 255), Color.red(cardTint), Color.green(cardTint), Color.blue(cardTint)),
                    Color.argb(Math.round(tintStrength * 255), Color.red(cardTint), Color.green(cardTint), Color.blue(cardTint)),
                    Shader.TileMode.CLAMP
            );
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(cardGrad);
            canvas.drawRect(rect, paint);
            paint.setShader(null);
        }

        // 1b. Nighttime twinkling stars
        if (nightMix > 0.12f && !"storm".equals(icon)) {
            float starBase = smoothstep(0.12f, 0.85f, nightMix) * ("clear".equals(icon) ? 0.90f : 0.55f);
            for (int i = 0; i < 16; i++) {
                float sx = w * (0.42f + ((i * 73) % 54) / 100f);
                float sy = h * (0.10f + ((i * 41) % 58) / 100f);
                float sr = 0.9f + (i % 3) * 0.55f;
                float spd = 1.3f + (i % 4) * 0.55f;
                float tw = 0.45f + 0.55f * (float) Math.sin(elapsedSec * spd + i * 1.1f);
                paint.setColor(Color.argb(Math.round(255f * starBase * tw), 226, 232, 240));
                canvas.drawCircle(sx, sy, sr, paint);
            }
            paint.setColor(Color.WHITE);
        }

        // 2. Real-Time Sun <-> Moon Celestial Transition + Weather Artwork
        float baseR = Math.min(w, h) * 0.46f;
        boolean showBody = "clear".equals(icon) || "partly_cloudy".equals(icon) || (nightMix > 0.25f && "cloudy".equals(icon));
        if (showBody) {
            float sunAlpha = Math.max(0f, 1f - Math.min(1f, nightMix * 1.25f))
                    * ("clear".equals(icon) ? 1f : ("partly_cloudy".equals(icon) ? 0.88f : 0f));
            if (sunAlpha > 0.02f) {
                float sunCx = w * (0.84f + nightMix * 0.04f);
                float sunCy = h * (0.28f + nightMix * 0.58f);
                float sunR = baseR * (1f - nightMix * 0.24f);
                int sunRgb = lerpColor(glowColor, Color.rgb(249, 115, 22), Math.min(1f, twilight * 0.8f + nightMix * 0.6f));
                float pulse = 1.0f + 0.05f * (float) Math.sin(elapsedSec * 1.4f);
                float haloR = sunR * 2.1f * pulse;
                RadialGradient rg = new RadialGradient(
                        sunCx, sunCy, haloR,
                        new int[]{
                                Color.argb(Math.round(210 * sunAlpha), Color.red(sunRgb), Color.green(sunRgb), Color.blue(sunRgb)),
                                Color.argb(Math.round(75 * sunAlpha), Color.red(sunRgb), Color.green(sunRgb), Color.blue(sunRgb)),
                                Color.argb(0, Color.red(sunRgb), Color.green(sunRgb), Color.blue(sunRgb))
                        },
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP
                );
                paint.setShader(rg);
                canvas.drawCircle(sunCx, sunCy, haloR, paint);
                paint.setShader(null);

                paint.setColor(Color.argb(Math.round(235 * sunAlpha), Color.red(sunRgb), Color.green(sunRgb), Color.blue(sunRgb)));
                canvas.drawCircle(sunCx, sunCy, sunR * 0.62f, paint);
            }

            float moonRise = smoothstep(0.18f, 0.96f, nightMix);
            float moonAlpha = moonRise * ("clear".equals(icon) ? 1f : ("partly_cloudy".equals(icon) ? 0.90f : 0.55f));
            if (moonAlpha > 0.02f) {
                float moonCx = w * (0.89f - moonRise * 0.05f);
                float moonCy = h * (0.82f - moonRise * 0.54f);
                float moonR = baseR * (0.48f + 0.12f * moonRise);
                float haloR = moonR * 2.5f * (1f + 0.04f * (float) Math.sin(elapsedSec * 1.1f));
                RadialGradient mrg = new RadialGradient(
                        moonCx, moonCy, haloR,
                        new int[]{
                                Color.argb(Math.round(132 * moonAlpha), 224, 242, 254),
                                Color.argb(Math.round(56 * moonAlpha), Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
                                Color.argb(0, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor))
                        },
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP
                );
                paint.setShader(mrg);
                canvas.drawCircle(moonCx, moonCy, haloR, paint);
                paint.setShader(null);

                drawCrescentMoon(canvas, moonCx, moonCy, moonR, Math.round(255 * moonAlpha));
            }
        }

        // Large soft seamless clouds filling the right corner (moonlit slate at night)
        if (!"clear".equals(icon)) {
            float drift = (float) Math.sin(elapsedSec * 0.55f) * (w * 0.025f);
            boolean darkCloud = "rain".equals(icon) || "storm".equals(icon);
            int backTop = darkCloud ? Color.rgb(100, 116, 139) : lerpColor(Color.rgb(241, 245, 249), Color.rgb(148, 163, 184), nightMix * 0.70f);
            int backBot = darkCloud ? Color.rgb(71, 85, 105) : lerpColor(Color.rgb(203, 213, 225), Color.rgb(100, 116, 139), nightMix * 0.72f);
            int frontTop = darkCloud ? Color.rgb(71, 85, 105) : lerpColor(Color.rgb(255, 255, 255), Color.rgb(191, 219, 254), nightMix * 0.65f);
            int frontBot = darkCloud ? Color.rgb(51, 65, 85) : lerpColor(Color.rgb(219, 234, 254), Color.rgb(125, 146, 178), nightMix * 0.72f);

            drawSeamlessCloud(canvas, w * 0.72f + drift * 0.7f, h * 0.48f, Math.min(w, h) * 0.52f, backTop, backBot, 165);
            drawSeamlessCloud(canvas, w * 0.84f - drift, h * 0.66f, Math.min(w, h) * 0.58f, frontTop, frontBot, 225);
        }

        // Raindrops & Storm Lightning
        if ("rain".equals(icon) || "storm".equals(icon)) {
            if (!dropsInited) initDrops(w, h);
            boolean isStorm = "storm".equals(icon);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeWidth(isStorm ? 2.4f : 1.9f);
            strokePaint.setColor(Color.argb(isStorm ? 195 : 165, 186, 230, 253));

            float speedMul = isStorm ? 1.55f : 1.0f;
            for (int i = 0; i < drops.length; i++) {
                drops[i][0] -= drops[i][3] * 0.35f * speedMul;
                drops[i][1] += drops[i][3] * speedMul;
                if (drops[i][1] > h + 15f || drops[i][0] < w * 0.22f) {
                    drops[i][0] = w * 0.32f + rnd.nextFloat() * (w * 0.75f);
                    drops[i][1] = -12f;
                }
                float dx = drops[i][0];
                float dy = drops[i][1];
                float dl = drops[i][2];
                canvas.drawLine(dx, dy, dx - dl * 0.32f, dy + dl, strokePaint);
            }

            if (isStorm) {
                if (nextLightningMs == 0) nextLightningMs = nowMs + 2200;
                if (nowMs >= nextLightningMs) {
                    lightningStartMs = nowMs;
                    nextLightningMs = nowMs + 3000 + rnd.nextInt(3000);
                    boltSeedX = 0.62f + rnd.nextFloat() * 0.26f;
                }
                long lAge = nowMs - lightningStartMs;
                if (lightningStartMs > 0 && lAge >= 0 && lAge < 260) {
                    float flashAlpha = lAge < 90 ? 0.30f : (lAge < 160 ? 0.08f : 0.22f * (1f - (lAge - 160f) / 100f));
                    paint.setColor(Color.argb(Math.round(flashAlpha * 255), 224, 242, 254));
                    canvas.drawRect(rect, paint);

                    float bx = w * boltSeedX;
                    float by = h * 0.22f;
                    boltPath.reset();
                    boltPath.moveTo(bx, by);
                    boltPath.lineTo(bx - 16f, by + h * 0.24f);
                    boltPath.lineTo(bx + 4f, by + h * 0.26f);
                    boltPath.lineTo(bx - 20f, by + h * 0.56f);
                    strokePaint.setStrokeWidth(3.2f);
                    strokePaint.setColor(Color.argb(245, 254, 240, 138));
                    canvas.drawPath(boltPath, strokePaint);
                }
            }
        }

        // 3. Crisp Left-aligned Text (with dark scrim only on dark themes)
        if (!neumorph && !liquidGlass) {
            LinearGradient textScrim = new LinearGradient(
                    0, 0, w * 0.62f, 0,
                    Color.argb(120, 9, 14, 24),
                    Color.argb(0, 9, 14, 24),
                    Shader.TileMode.CLAMP
            );
            paint.setShader(textScrim);
            canvas.drawRect(0, 0, w * 0.62f, h, paint);
            paint.setShader(null);
        }

        float k = Math.max(0.55f, Math.min(w / 410f, h / 130f)) * fontScale;
        float padL = 18f * k;

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(typeface, Typeface.BOLD));

        float cityFs = 13f * k;
        paint.setTextSize(cityFs);
        paint.setColor(accentColor);
        canvas.drawText((city != null ? city : "TP.HCM").toUpperCase(), padL, h * 0.28f, paint);

        float tempFs = 38f * k;
        paint.setTextSize(tempFs);
        paint.setColor(textColor);
        canvas.drawText(tempStr + "°C", padL, h * 0.64f, paint);

        float metaFs = 12.5f * k;
        paint.setTypeface(typeface);
        paint.setTextSize(metaFs);
        paint.setAlpha(220);
        canvas.drawText(desc + " • " + minStr + "° / " + maxStr + "°", padL, h * 0.84f, paint);
        paint.setAlpha(255);

        // Outer subtle border (Backdrop provides shadows/border in neumorph/liquid mode)
        if (!neumorph && !liquidGlass) {
            strokePaint.setStrokeWidth(1.2f);
            strokePaint.setColor(Color.argb(38, 255, 255, 255));
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint);
        }
        canvas.restore();
    }

    private void drawSeamlessCloud(Canvas c, float cx, float cy, float size, int topColor, int botColor, int layerAlpha) {
        float r = size * 0.36f;
        float left = cx - r * 1.75f;
        float top = cy - r * 1.3f;
        float right = cx + r * 2.15f;
        float bottom = cy + r * 1.05f;
        c.saveLayerAlpha(left, top, right, bottom, layerAlpha, Canvas.ALL_SAVE_FLAG);
        LinearGradient cg = new LinearGradient(cx, top, cx, bottom, topColor, botColor, Shader.TileMode.CLAMP);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setShader(cg);
        c.drawCircle(cx - r * 0.85f, cy + r * 0.18f, r * 0.82f, paint);
        c.drawCircle(cx - r * 0.1f, cy - r * 0.22f, r * 1.05f, paint);
        c.drawCircle(cx + r * 0.85f, cy + r * 0.05f, r * 0.88f, paint);
        c.drawCircle(cx + r * 1.4f, cy + r * 0.32f, r * 0.65f, paint);
        cloudRect.set(cx - r * 1.65f, cy + r * 0.05f, cx + r * 2.05f, cy + r * 0.98f);
        c.drawRoundRect(cloudRect, r * 0.46f, r * 0.46f, paint);
        paint.setShader(null);
        c.restore();
    }

    private void drawCrescentMoon(Canvas c, float cx, float cy, float r, int alpha) {
        if (alpha <= 5 || r <= 1f) return;
        float dx = r * 0.42f;
        float dy = -r * 0.28f;
        float bx = cx + dx;
        float by = cy + dy;
        float rb = r * 0.86f;
        double d = Math.hypot(dx, dy);
        double phi = Math.atan2(dy, dx);
        double cosA = Math.max(-1.0, Math.min(1.0, (r * r + d * d - rb * rb) / (2.0 * r * d)));
        double alphaAng = Math.acos(cosA);

        double th1 = phi + alphaAng;
        double th2 = phi - alphaAng;
        float p1x = (float) (cx + r * Math.cos(th1));
        float p1y = (float) (cy + r * Math.sin(th1));
        float p2x = (float) (cx + r * Math.cos(th2));
        float p2y = (float) (cy + r * Math.sin(th2));

        float outerStartDeg = (float) Math.toDegrees(th1);
        float outerSweepDeg = 360f - 2f * (float) Math.toDegrees(alphaAng);

        float a1 = (float) Math.toDegrees(Math.atan2(p1y - by, p1x - bx));
        float a2 = (float) Math.toDegrees(Math.atan2(p2y - by, p2x - bx));
        float posSweep = ((a1 - a2) % 360f + 360f) % 360f;
        float midRad = (float) Math.toRadians(a2 + posSweep * 0.5f);
        double litDir = phi + Math.PI;
        boolean usePos = (Math.cos(midRad) * Math.cos(litDir) + Math.sin(midRad) * Math.sin(litDir)) > 0.0;
        float innerSweepDeg = usePos ? posSweep : (posSweep - 360f);

        moonOuterRect.set(cx - r, cy - r, cx + r, cy + r);
        moonInnerRect.set(bx - rb, by - rb, bx + rb, by + rb);
        moonPath.reset();
        moonPath.arcTo(moonOuterRect, outerStartDeg, outerSweepDeg, true);
        moonPath.arcTo(moonInnerRect, a2, innerSweepDeg, false);
        moonPath.close();

        int aTop = alpha;
        int aBot = Math.round(alpha * 0.94f);
        LinearGradient mg = new LinearGradient(
                cx - r, cy - r, cx + r, cy + r,
                Color.argb(aTop, 254, 249, 195),
                Color.argb(aBot, 203, 213, 225),
                Shader.TileMode.CLAMP
        );
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setShader(mg);
        c.drawPath(moonPath, paint);
        paint.setShader(null);
    }

    private void drawRetroWeather(Canvas c, int w, int h, float elapsedSec, float nightMix) {
        int ink = Color.rgb(36, 32, 25);
        float pad = 16f;

        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(ink);

        String hdr = ((city != null ? city : "HA NOI") + " • " + (desc != null ? desc : "")).toUpperCase();
        paint.setTextSize(12.5f);
        c.drawText(hdr, pad, 24f, paint);

        String signTemp = (tempVal >= 0f && !tempStr.startsWith("-") && !tempStr.startsWith("+")) ? ("+" + tempStr) : tempStr;
        paint.setTextSize(38f);
        c.drawText(signTemp + "°C", pad, 66f, paint);

        paint.setTextSize(11.5f);
        paint.setAlpha(210);
        c.drawText("MIN/MAX : " + minStr + "° / " + maxStr + "°", pad, 88f, paint);
        paint.setAlpha(255);

        String[] spr = RETRO_PARTLY;
        if (nightMix > 0.55f && ("clear".equals(icon) || "partly_cloudy".equals(icon))) spr = RETRO_MOON;
        else if ("clear".equals(icon)) spr = RETRO_CLEAR;
        else if ("cloudy".equals(icon) || "fog".equals(icon)) spr = RETRO_CLOUDY;
        else if ("rain".equals(icon)) spr = RETRO_RAIN;
        else if ("storm".equals(icon)) spr = RETRO_STORM;

        float px = Math.max(4f, Math.min(w, h) * 0.036f);
        float sw = spr[0].length() * px;
        float sx = w - sw - 20f;
        WidgetCards.drawPixelSprite(c, paint, spr, sx, 16f, px, ink);
        if ("rain".equals(icon) || "storm".equals(icon)) {
            int step = ((int) (elapsedSec * 4f)) % 3;
            paint.setColor(ink);
            for (int i = 0; i < 4; i++) {
                float rx = sx + 8f + i * (sw * 0.24f);
                float ry = 16f + spr.length * px + 3f + ((step + i) % 3) * px;
                c.drawRect(rx, ry, rx + Math.max(2f, px - 1f), ry + Math.max(2f, px - 1f), paint);
            }
        }

        float ruleY = h * 0.54f;
        WidgetCards.drawDottedRule(c, paint, pad, w - pad, ruleY, Color.argb(145, 36, 32, 25));

        float row1Y = ruleY + 22f;
        float row2Y = ruleY + 46f;
        float row3Y = ruleY + 72f;
        float labelX = pad;
        float barL = pad + 62f;
        float barR = w - pad - 60f;

        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        paint.setTextSize(12f);
        paint.setColor(ink);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("HUMID", labelX, row1Y, paint);
        WidgetCards.drawRetroSegBar(c, paint, rect, barL, row1Y - 11f, barR, row1Y + 2f, humidityVal, 8, ink);
        paint.setColor(ink);
        paint.setTextAlign(Paint.Align.RIGHT);
        c.drawText(humidityVal + "%", w - pad, row1Y, paint);

        paint.setColor(ink);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("WIND", labelX, row2Y, paint);
        WidgetCards.drawRetroSegBar(c, paint, rect, barL, row2Y - 11f, barR, row2Y + 2f, Math.round(Math.min(100f, windVal * 4f)), 8, ink);
        paint.setColor(ink);
        paint.setTextAlign(Paint.Align.RIGHT);
        c.drawText(String.format("%.1fM/S", windVal), w - pad, row2Y, paint);

        paint.setColor(ink);
        paint.setAlpha(215);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("SUNRISE : " + sunriseStr, labelX, row3Y, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        c.drawText("SUNSET : " + sunsetStr, w - pad, row3Y, paint);
        paint.setAlpha(255);
    }
}
