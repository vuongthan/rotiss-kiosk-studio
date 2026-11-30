package com.rotiss.kiosk;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String DEFAULT_LAYOUT = "{"
            + "\"version\":1,\"canvas\":{\"width\":1024,\"height\":600},"
            + "\"background\":{\"mode\":\"ocean\",\"color\":\"#09111e\",\"color2\":\"#13294b\",\"dim\":0.25,\"pixelShift\":true},"
            + "\"widgets\":["
            + "{\"id\":\"w_clock\",\"type\":\"clock\",\"style\":\"flip\",\"x\":24,\"y\":24,\"w\":410,\"h\":195,\"bgColor\":\"#0f172a\",\"bgOpacity\":0.78,\"textColor\":\"#f8fafc\",\"accentColor\":\"#38bdf8\",\"borderRadius\":18,\"fontFamily\":\"sans\",\"fontScale\":1.0,\"props\":{\"showSeconds\":true,\"use24h\":true,\"showLunar\":true}},"
            + "{\"id\":\"w_weather\",\"type\":\"weather\",\"style\":\"card\",\"x\":24,\"y\":235,\"w\":410,\"h\":130,\"bgColor\":\"#0f172a\",\"bgOpacity\":0.72,\"textColor\":\"#e2e8f0\",\"accentColor\":\"#38bdf8\",\"borderRadius\":18,\"fontFamily\":\"sans\",\"fontScale\":1.0,\"props\":{\"city\":\"Ho Chi Minh\"}},"
            + "{\"id\":\"w_media\",\"type\":\"media\",\"style\":\"win_smtc\",\"x\":24,\"y\":381,\"w\":410,\"h\":195,\"bgColor\":\"#0f172a\",\"bgOpacity\":0.80,\"textColor\":\"#f8fafc\",\"accentColor\":\"#38bdf8\",\"borderRadius\":18,\"fontFamily\":\"sans\",\"fontScale\":1.0,\"props\":{\"showVolume\":true}},"
            + "{\"id\":\"w_calendar\",\"type\":\"calendar\",\"style\":\"month_lunar\",\"x\":452,\"y\":24,\"w\":548,\"h\":395,\"bgColor\":\"#0f172a\",\"bgOpacity\":0.76,\"textColor\":\"#f1f5f9\",\"accentColor\":\"#38bdf8\",\"borderRadius\":18,\"fontFamily\":\"sans\",\"fontScale\":1.0,\"props\":{\"showLunar\":true}},"
            + "{\"id\":\"w_todo\",\"type\":\"todo\",\"style\":\"list\",\"x\":452,\"y\":435,\"w\":548,\"h\":141,\"bgColor\":\"#0f172a\",\"bgOpacity\":0.76,\"textColor\":\"#f1f5f9\",\"accentColor\":\"#38bdf8\",\"borderRadius\":18,\"fontFamily\":\"sans\",\"fontScale\":1.0,\"props\":{\"title\":\"NHẮC VIỆC HÔM NAY\"}}"
            + "],\"todos\":[{\"id\":\"t1\",\"time\":\"09:00\",\"text\":\"Bấm Connect & UPDATE UI từ trình duyệt PC\",\"done\":false}]"
            + "}";

    private BackgroundView bgView;
    private FrameLayout widgetsLayer;
    private final List<WeatherWidgetView> weatherViews = new ArrayList<WeatherWidgetView>();
    private final List<WidgetCards.MediaCardView> mediaViews = new ArrayList<WidgetCards.MediaCardView>();
    private final List<Integer> mediaAccents = new ArrayList<Integer>();
    private final List<LunarMonthView> calendarViews = new ArrayList<LunarMonthView>();

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private boolean isForeground = false;
    private boolean pixelShiftEnabled = true;
    private int shiftStep = 0;

    private AudioManager audioManager;
    private int baseVolMusic = 7;
    private long ignoreVolUntil = 0;

    private String lastMediaKey = "";
    private String lastThumbHash = "";
    private Bitmap cachedThumb = null;
    private Bitmap glassOverlayBmp = null;
    private String weatherCity = "Ho Chi Minh";
    private volatile boolean weatherFetching = false;

    private final int[][] shiftOffsets = {
            {0, 0}, {4, 2}, {6, 0}, {4, -3}, {0, -5}, {-4, -3}, {-6, 0}, {-4, 3}
    };

    private final BroadcastReceiver updateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (KioskHttpService.ACTION_LAYOUT_UPDATED.equals(intent.getAction())) {
                applyLayoutFromPrefs();
                fetchWeatherAsync();
                fetchMediaAsync();
            } else if ("android.media.VOLUME_CHANGED_ACTION".equals(intent.getAction())) {
                handleVolumeBroadcast(intent);
            }
        }
    };

    private final Runnable pixelShiftTask = new Runnable() {
        @Override
        public void run() {
            if (pixelShiftEnabled && widgetsLayer != null) {
                shiftStep = (shiftStep + 1) % shiftOffsets.length;
                widgetsLayer.setTranslationX(shiftOffsets[shiftStep][0]);
                widgetsLayer.setTranslationY(shiftOffsets[shiftStep][1]);
            } else if (widgetsLayer != null) {
                widgetsLayer.setTranslationX(0);
                widgetsLayer.setTranslationY(0);
            }
            uiHandler.postDelayed(this, 120000); // Shift gently every 2 minutes
        }
    };

    private final Runnable mediaPollTask = new Runnable() {
        @Override
        public void run() {
            if (isForeground) {
                fetchMediaAsync();
            }
            uiHandler.postDelayed(this, 1500);
        }
    };

    private final Runnable weatherPollTask = new Runnable() {
        @Override
        public void run() {
            if (isForeground) {
                fetchWeatherAsync();
            }
            uiHandler.postDelayed(this, 600000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);

        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audioManager != null) {
            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            baseVolMusic = Math.max(2, max / 2);
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        bgView = new BackgroundView(this);
        root.addView(bgView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        widgetsLayer = new FrameLayout(this);
        widgetsLayer.setClipChildren(false);
        widgetsLayer.setClipToPadding(false);
        root.addView(widgetsLayer, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        startService(new Intent(this, KioskHttpService.class));
        applyLayoutFromPrefs();
        bootstrapFromPcAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isForeground = true;
        bgView.resumeAnim();
        IntentFilter filter = new IntentFilter();
        filter.addAction(KioskHttpService.ACTION_LAYOUT_UPDATED);
        filter.addAction("android.media.VOLUME_CHANGED_ACTION");
        registerReceiver(updateReceiver, filter);

        resetAndroidVolumeMidpoint();

        uiHandler.removeCallbacks(mediaPollTask);
        uiHandler.post(mediaPollTask);
        uiHandler.removeCallbacks(weatherPollTask);
        uiHandler.post(weatherPollTask);
        uiHandler.removeCallbacks(pixelShiftTask);
        uiHandler.postDelayed(pixelShiftTask, 120000);
    }

    @Override
    protected void onPause() {
        isForeground = false;
        bgView.stopAnim();
        try {
            unregisterReceiver(updateReceiver);
        } catch (Exception ignored) {}
        uiHandler.removeCallbacks(mediaPollTask);
        uiHandler.removeCallbacks(weatherPollTask);
        uiHandler.removeCallbacks(pixelShiftTask);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        // Kiosk mode: ignore Back key on launcher
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            sendMediaCommandAsync("vol_up");
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            sendMediaCommandAsync("vol_down");
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void resetAndroidVolumeMidpoint() {
        if (audioManager == null) return;
        ignoreVolUntil = SystemClock.uptimeMillis() + 500;
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, baseVolMusic, 0);
        } catch (Exception ignored) {}
    }

    private void handleVolumeBroadcast(Intent intent) {
        if (!isForeground || audioManager == null) return;
        if (SystemClock.uptimeMillis() < ignoreVolUntil) return;
        String pcUrl = getPcUrl();
        if (pcUrl.length() == 0) return;

        int stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1);
        if (stream != AudioManager.STREAM_MUSIC && stream != AudioManager.STREAM_RING) return;
        if (stream != AudioManager.STREAM_MUSIC) return;

        int newVol = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", baseVolMusic);
        if (newVol > baseVolMusic) {
            ignoreVolUntil = SystemClock.uptimeMillis() + 400;
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, baseVolMusic, 0);
            sendMediaCommandAsync("vol_up");
        } else if (newVol < baseVolMusic) {
            ignoreVolUntil = SystemClock.uptimeMillis() + 400;
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, baseVolMusic, 0);
            sendMediaCommandAsync("vol_down");
        }
    }

    private String getPcUrl() {
        SharedPreferences sp = getSharedPreferences(KioskHttpService.PREFS, MODE_PRIVATE);
        return sp.getString("pcUrl", "");
    }

    private void applyLayoutFromPrefs() {
        SharedPreferences sp = getSharedPreferences(KioskHttpService.PREFS, MODE_PRIVATE);
        String raw = sp.getString("layoutJson", DEFAULT_LAYOUT);
        String bgImgPath = sp.getString("bgImagePath", "");

        try {
            JSONObject layout = new JSONObject(raw);
            JSONObject bg = layout.optJSONObject("background");
            if (bg != null) {
                pixelShiftEnabled = bg.optBoolean("pixelShift", true);
                bgView.configure(
                        bg.optString("mode", "ocean"),
                        bg.optString("color", "#09111e"),
                        bg.optString("color2", "#13294b"),
                        (float) bg.optDouble("dim", 0.25),
                        bgImgPath
                );
            }

            DisplayMetrics dm = getResources().getDisplayMetrics();
            float sx = dm.widthPixels / 1024f;
            float sy = dm.heightPixels / 600f;
            boolean isNeumorph = "neumorph".equals(layout.optString("themeStyle", ""))
                    || "soft-neumorph".equals(layout.optString("themeId", ""));
            boolean isRetro = "retro".equals(layout.optString("themeStyle", ""))
                    || "retro-paper".equals(layout.optString("themeId", ""));
            boolean isLiquid = "liquid".equals(layout.optString("themeStyle", ""))
                    || "liquid-glass".equals(layout.optString("themeId", ""));
            int neuPad = Math.round(14f * sx);

            widgetsLayer.removeAllViews();
            weatherViews.clear();
            mediaViews.clear();
            mediaAccents.clear();
            calendarViews.clear();
            lastMediaKey = "";

            if (isLiquid) {
                if (glassOverlayBmp == null || glassOverlayBmp.isRecycled()) {
                    try {
                        java.io.InputStream gis = getAssets().open("liquid_glass_overlay.png");
                        glassOverlayBmp = BitmapFactory.decodeStream(gis);
                        gis.close();
                    } catch (Exception ignored) {}
                }
                if (glassOverlayBmp != null && !glassOverlayBmp.isRecycled()) {
                    android.widget.ImageView glassIv = new android.widget.ImageView(this);
                    glassIv.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
                    glassIv.setImageBitmap(glassOverlayBmp);
                    widgetsLayer.addView(glassIv, new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                }
            }

            JSONArray todos = layout.optJSONArray("todos");
            JSONArray widgets = layout.optJSONArray("widgets");
            if (widgets == null) return;

            for (int i = 0; i < widgets.length(); i++) {
                JSONObject w = widgets.optJSONObject(i);
                if (w == null) continue;
                String type = w.optString("type", "");
                String style = w.optString("style", "");
                int x = Math.round(w.optInt("x", 0) * sx);
                int y = Math.round(w.optInt("y", 0) * sy);
                int width = Math.round(w.optInt("w", 300) * sx);
                int height = Math.round(w.optInt("h", 150) * sy);

                int bgColor = BackgroundView.parseColorSafe(w.optString("bgColor", "#0f172a"), Color.parseColor("#0f172a"));
                float bgOpacity = (float) w.optDouble("bgOpacity", 0.78);
                int textColor = BackgroundView.parseColorSafe(w.optString("textColor", "#f8fafc"), Color.WHITE);
                int accentColor = BackgroundView.parseColorSafe(w.optString("accentColor", "#38bdf8"), Color.parseColor("#38bdf8"));
                float radius = (float) w.optDouble("borderRadius", 16.0) * sx;
                String fontFam = w.optString("fontFamily", "sans");
                float fontScale = (float) w.optDouble("fontScale", 1.0);
                JSONObject props = w.optJSONObject("props");

                View widgetView = null;
                if ("clock".equals(type)) {
                    ClockWidgetView cv = new ClockWidgetView(this);
                    boolean showSec = props == null || props.optBoolean("showSeconds", true);
                    boolean use24h = props == null || props.optBoolean("use24h", true);
                    boolean showLunar = props == null || props.optBoolean("showLunar", true);
                    float flipOp = (props != null && props.has("flipOpacity"))
                            ? (float) props.optDouble("flipOpacity", bgOpacity)
                            : bgOpacity;
                    cv.setNeumorph(isNeumorph);
                    cv.setRetro(isRetro);
                    cv.setLiquidGlass(isLiquid);
                    cv.configure(style, bgColor, bgOpacity, flipOp, textColor, accentColor, fontFam, fontScale, showSec, use24h, showLunar);
                    cv.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override
                        public boolean onLongClick(View v) {
                            showKioskMenu();
                            return true;
                        }
                    });
                    widgetView = cv;
                } else if ("calendar".equals(type)) {
                    LunarMonthView lmv = new LunarMonthView(this);
                    boolean showLunar = props == null || props.optBoolean("showLunar", true);
                    lmv.setNeumorph(isNeumorph);
                    lmv.setRetro(isRetro);
                    lmv.setLiquidGlass(isLiquid);
                    lmv.configure(style, textColor, accentColor, fontFam, fontScale, showLunar);
                    lmv.setTodos(todos);
                    lmv.setOnNewEventListener(new Runnable() {
                        @Override
                        public void run() {
                            showQuickAddTodoDialog();
                        }
                    });
                    calendarViews.add(lmv);
                    widgetView = lmv;
                } else if ("weather".equals(type)) {
                    WeatherWidgetView wv = new WeatherWidgetView(this);
                    weatherCity = props != null ? props.optString("city", "Ho Chi Minh") : "Ho Chi Minh";
                    wv.setNeumorph(isNeumorph);
                    wv.setRetro(isRetro);
                    wv.setLiquidGlass(isLiquid);
                    wv.configure(bgColor, bgOpacity, textColor, accentColor, radius, fontFam, fontScale, weatherCity);
                    try {
                        String cachedWx = getSharedPreferences(KioskHttpService.PREFS, MODE_PRIVATE).getString("weatherCacheJson", "");
                        if (cachedWx.length() > 0) wv.updateData(new JSONObject(cachedWx));
                    } catch (Exception ignored) {}
                    weatherViews.add(wv);
                    widgetView = wv;
                } else if ("todo".equals(type)) {
                    WidgetCards.TodoCardView tv = new WidgetCards.TodoCardView(this);
                    String title = props != null ? props.optString("title", "NHẮC VIỆC HÔM NAY") : "NHẮC VIỆC HÔM NAY";
                    tv.configure(title, todos, textColor, accentColor, fontFam, fontScale, width, height);
                    widgetView = tv;
                } else if ("media".equals(type)) {
                    WidgetCards.MediaCardView mv = new WidgetCards.MediaCardView(this, new WidgetCards.MediaActionListener() {
                        @Override
                        public void onAction(String action) {
                            sendMediaCommandAsync(action);
                        }
                    });
                    mv.setNeumorph(isNeumorph);
                    mv.setRetro(isRetro);
                    mv.setLiquidGlass(isLiquid);
                    mv.configure(textColor, accentColor, fontFam, fontScale, width, height);
                    mediaViews.add(mv);
                    mediaAccents.add(accentColor);
                    widgetView = mv;
                }

                if (widgetView != null) {
                    if (isLiquid) {
                        // Photorealistic Liquid Glass backdrop & refractive squircles are pre-rendered in BackgroundView PNG
                        widgetView.setBackground(null);
                    } else if (isNeumorph) {
                        WidgetCards.NeumorphBackdropView backdrop = new WidgetCards.NeumorphBackdropView(this, radius, neuPad);
                        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(width + neuPad * 2, height + neuPad * 2);
                        blp.leftMargin = x - neuPad;
                        blp.topMargin = y - neuPad;
                        widgetsLayer.addView(backdrop, blp);
                        widgetView.setBackground(null);
                    } else if (isRetro) {
                        WidgetCards.RetroBackdropView rBackdrop = new WidgetCards.RetroBackdropView(this);
                        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(width, height);
                        rlp.leftMargin = x;
                        rlp.topMargin = y;
                        widgetsLayer.addView(rBackdrop, rlp);
                        widgetView.setBackground(null);
                    } else if (!(widgetView instanceof WeatherWidgetView)) {
                        widgetView.setBackground(WidgetCards.makeCardBg(bgColor, bgOpacity, radius));
                    }
                    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, height);
                    lp.leftMargin = x;
                    lp.topMargin = y;
                    widgetsLayer.addView(widgetView, lp);
                }
            }
        } catch (Exception ignored) {}
    }

    private void showKioskMenu() {
        String[] items = {"Mở Cài đặt Android", "Cân chỉnh nút cảm ứng", "Làm mới từ PC"};
        new AlertDialog.Builder(this)
                .setTitle("Rotiss Kiosk Menu")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            startActivity(new Intent(Settings.ACTION_SETTINGS));
                        } else if (which == 1) {
                            Intent i = new Intent();
                            i.setClassName("com.android.factorymode", "com.android.factorymode.TouchKeyLearningActivity");
                            try { startActivity(i); } catch (Exception ignored) {}
                        } else {
                            bootstrapFromPcAsync();
                        }
                    }
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void showQuickAddTodoDialog() {
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setHint("Nhập nhắc việc / ghi chú...");
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("Thêm việc mới")
                .setView(input)
                .setPositiveButton("Lưu", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String text = input.getText().toString().trim();
                        if (text.length() == 0) return;
                        try {
                            SharedPreferences sp = getSharedPreferences(KioskHttpService.PREFS, MODE_PRIVATE);
                            String json = sp.getString("layoutJson", "");
                            if (json.length() == 0) return;
                            JSONObject layout = new JSONObject(json);
                            JSONArray todos = layout.optJSONArray("todos");
                            if (todos == null) todos = new JSONArray();
                            JSONObject item = new JSONObject();
                            item.put("id", "t_" + System.currentTimeMillis());
                            item.put("time", "");
                            item.put("text", text);
                            item.put("done", false);
                            JSONArray updated = new JSONArray();
                            updated.put(item);
                            for (int i = 0; i < todos.length(); i++) {
                                updated.put(todos.get(i));
                            }
                            layout.put("todos", updated);
                            sp.edit().putString("layoutJson", layout.toString()).apply();
                            applyLayoutFromPrefs();
                        } catch (Exception ignored) {}
                    }
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private void bootstrapFromPcAsync() {
        final String pcUrl = getPcUrl();
        if (pcUrl.length() == 0) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String res = httpGet(pcUrl + "/api/kiosk/bootstrap");
                    if (res != null) {
                        JSONObject j = new JSONObject(res);
                        JSONObject layout = j.optJSONObject("layout");
                        if (layout != null) {
                            getSharedPreferences(KioskHttpService.PREFS, MODE_PRIVATE)
                                    .edit().putString("layoutJson", layout.toString()).commit();
                            uiHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    applyLayoutFromPrefs();
                                }
                            });
                        }
                    }
                } catch (Exception ignored) {}
            }
        }).start();
    }

    private void fetchWeatherAsync() {
        if (weatherViews.isEmpty() || weatherFetching) return;
        weatherFetching = true;
        final String pcUrl = getPcUrl();
        final String targetCity = weatherCity;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject wx = null;
                    // 1. Check PC connection first with quick timeout so UI never stalls
                    if (pcUrl.length() > 0) {
                        try {
                            String url = pcUrl + "/api/weather?city=" + java.net.URLEncoder.encode(targetCity, "UTF-8");
                            String res = httpGet(url, 1200, 2500);
                            if (res != null) {
                                JSONObject candidate = new JSONObject(res);
                                if (candidate.optBoolean("ok", false)) wx = candidate;
                            }
                        } catch (Exception ignored) {}
                    }
                    // 2. Fallback: PC offline -> fetch ultra-light ~600B plain-HTTP forecast directly
                    if (wx == null) {
                        wx = fetchWeatherDirectOnline(targetCity);
                    }
                    if (wx == null || !wx.optBoolean("ok", false)) return;

                    saveWeatherCache(targetCity, wx);
                    final JSONObject finalWx = wx;
                    uiHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            for (int i = 0; i < weatherViews.size(); i++) {
                                weatherViews.get(i).updateData(finalWx);
                            }
                        }
                    });
                } catch (Exception ignored) {
                } finally {
                    weatherFetching = false;
                }
            }
        }).start();
    }

    private void saveWeatherCache(String queryCity, JSONObject wx) {
        try {
            SharedPreferences.Editor ed = getSharedPreferences(KioskHttpService.PREFS, MODE_PRIVATE).edit();
            ed.putString("weatherCacheJson", wx.toString());
            if (wx.has("lat") && wx.has("lon")) {
                ed.putString("weatherCacheCity", queryCity);
                ed.putString("weatherResolvedCity", wx.optString("city", queryCity));
                ed.putFloat("weatherCacheLat", (float) wx.optDouble("lat", 10.8231));
                ed.putFloat("weatherCacheLon", (float) wx.optDouble("lon", 106.6297));
            }
            ed.commit();
        } catch (Exception ignored) {}
    }

    private JSONObject fetchWeatherDirectOnline(String city) {
        try {
            SharedPreferences prefs = getSharedPreferences(KioskHttpService.PREFS, MODE_PRIVATE);
            String cachedCity = prefs.getString("weatherCacheCity", "");
            String resolvedCity = prefs.getString("weatherResolvedCity", city);
            double lat = 10.8231, lon = 106.6297;
            boolean hasCoords = city.equalsIgnoreCase(cachedCity) && prefs.contains("weatherCacheLat") && prefs.contains("weatherCacheLon");
            if (hasCoords) {
                lat = prefs.getFloat("weatherCacheLat", 10.8231f);
                lon = prefs.getFloat("weatherCacheLon", 106.6297f);
            } else {
                String q = java.net.URLEncoder.encode(city != null && city.length() > 0 ? city : "Ho Chi Minh", "UTF-8");
                String geoRes = httpGet("http://geocoding-api.open-meteo.com/v1/search?name=" + q + "&count=1&language=vi&format=json", 2500, 3500);
                resolvedCity = city;
                if (geoRes != null) {
                    JSONArray results = new JSONObject(geoRes).optJSONArray("results");
                    if (results != null && results.length() > 0) {
                        JSONObject r0 = results.getJSONObject(0);
                        lat = r0.optDouble("latitude", lat);
                        lon = r0.optDouble("longitude", lon);
                        resolvedCity = r0.optString("name", city);
                    }
                }
            }

            String wurl = "http://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                    + "&current_weather=true&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset&timezone=auto&forecast_days=1";
            String wRes = httpGet(wurl, 2500, 4000);
            if (wRes == null) return null;
            JSONObject wdata = new JSONObject(wRes);
            JSONObject cw = wdata.optJSONObject("current_weather");
            JSONObject daily = wdata.optJSONObject("daily");
            if (cw == null) return null;

            double temp = Math.round(cw.optDouble("temperature", 25.0) * 10.0) / 10.0;
            double tmax = temp, tmin = temp;
            String srRaw = "", ssRaw = "";
            if (daily != null) {
                JSONArray maxArr = daily.optJSONArray("temperature_2m_max");
                JSONArray minArr = daily.optJSONArray("temperature_2m_min");
                JSONArray srArr = daily.optJSONArray("sunrise");
                JSONArray ssArr = daily.optJSONArray("sunset");
                if (maxArr != null && maxArr.length() > 0) tmax = Math.round(maxArr.optDouble(0, temp) * 10.0) / 10.0;
                if (minArr != null && minArr.length() > 0) tmin = Math.round(minArr.optDouble(0, temp) * 10.0) / 10.0;
                if (srArr != null && srArr.length() > 0) srRaw = srArr.optString(0, "");
                if (ssArr != null && ssArr.length() > 0) ssRaw = ssArr.optString(0, "");
            }
            int code = cw.optInt("weathercode", 1);
            String[] mapped = mapWmoVi(code);
            JSONObject wx = new JSONObject();
            wx.put("ok", true);
            wx.put("source", "direct");
            wx.put("city", resolvedCity);
            wx.put("lat", Math.round(lat * 10000.0) / 10000.0);
            wx.put("lon", Math.round(lon * 10000.0) / 10000.0);
            wx.put("temp", temp);
            wx.put("tempMax", tmax);
            wx.put("tempMin", tmin);
            wx.put("wind", Math.round(cw.optDouble("windspeed", 0.0) * 10.0) / 10.0);
            wx.put("code", code);
            wx.put("desc", mapped[0]);
            wx.put("icon", mapped[1]);
            wx.put("sunrise", srRaw);
            wx.put("sunset", ssRaw);
            wx.put("sunriseHour", parseIsoHour(srRaw, 6.0));
            wx.put("sunsetHour", parseIsoHour(ssRaw, 18.0));
            return wx;
        } catch (Exception ignored) {
            return null;
        }
    }

    private double parseIsoHour(String iso, double fallback) {
        try {
            int tIdx = iso.indexOf('T');
            if (tIdx >= 0 && iso.length() >= tIdx + 6) {
                int hh = Integer.parseInt(iso.substring(tIdx + 1, tIdx + 3));
                int mm = Integer.parseInt(iso.substring(tIdx + 4, tIdx + 6));
                return Math.round((hh + mm / 60.0) * 1000.0) / 1000.0;
            }
        } catch (Exception ignored) {}
        return fallback;
    }

    private String[] mapWmoVi(int code) {
        switch (code) {
            case 0: return new String[]{"Trời quang", "clear"};
            case 1: return new String[]{"Ít mây", "partly_cloudy"};
            case 2: return new String[]{"Có mây", "partly_cloudy"};
            case 3: return new String[]{"Nhiều mây", "cloudy"};
            case 45:
            case 48: return new String[]{"Sương mù", "fog"};
            case 51: return new String[]{"Mưa phùn nhẹ", "rain"};
            case 53: return new String[]{"Mưa phùn", "rain"};
            case 55: return new String[]{"Mưa phùn dày", "rain"};
            case 61: return new String[]{"Mưa nhẹ", "rain"};
            case 63: return new String[]{"Mưa vừa", "rain"};
            case 65: return new String[]{"Mưa to", "rain"};
            case 80: return new String[]{"Mưa rào nhẹ", "rain"};
            case 81: return new String[]{"Mưa rào", "rain"};
            case 82: return new String[]{"Mưa rào lớn", "rain"};
            case 95: return new String[]{"Dông bão", "storm"};
            case 96: return new String[]{"Dông kèm mưa đá", "storm"};
            case 99: return new String[]{"Dông mạnh", "storm"};
            default: return new String[]{"Thời tiết ổn định", "cloudy"};
        }
    }

    private void fetchMediaAsync() {
        final String pcUrl = getPcUrl();
        if (pcUrl.length() == 0 || mediaViews.isEmpty()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String res = httpGet(pcUrl + "/api/media");
                    if (res == null) return;
                    final JSONObject media = new JSONObject(res);
                    String key = media.optString("app") + "|" + media.optString("title") + "|"
                            + media.optString("artist") + "|" + media.optString("status") + "|"
                            + media.optInt("volume") + "|" + media.optBoolean("muted") + "|"
                            + media.optString("thumbHash");
                    if (key.equals(lastMediaKey)) return;
                    lastMediaKey = key;

                    String th = media.optString("thumbHash", "");
                    if (th.length() == 0) {
                        lastThumbHash = "";
                        cachedThumb = null;
                    } else if (!th.equals(lastThumbHash)) {
                        lastThumbHash = th;
                        cachedThumb = downloadBitmap(pcUrl + "/api/media/thumb?h=" + th);
                    }

                    final Bitmap bmp = cachedThumb;
                    uiHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            for (WidgetCards.MediaCardView mv : mediaViews) {
                                mv.updateData(media, bmp);
                            }
                        }
                    });
                } catch (Exception ignored) {}
            }
        }).start();
    }

    private void sendMediaCommandAsync(final String action) {
        final String pcUrl = getPcUrl();
        if (pcUrl.length() == 0) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("action", action);
                    String res = httpPost(pcUrl + "/api/media/control", body.toString());
                    if (res != null) {
                        JSONObject j = new JSONObject(res);
                        final JSONObject media = j.optJSONObject("media");
                        if (media != null) {
                            lastMediaKey = "";
                            uiHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    for (WidgetCards.MediaCardView mv : mediaViews) {
                                        mv.updateData(media, cachedThumb);
                                    }
                                }
                            });
                        }
                    }
                } catch (Exception ignored) {}
            }
        }).start();
    }

    private String httpGet(String urlStr) throws Exception {
        return httpGet(urlStr, 2500, 4000);
    }

    private String httpGet(String urlStr, int connectMs, int readMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(connectMs);
        conn.setReadTimeout(readMs);
        if (conn.getResponseCode() != 200) {
            conn.disconnect();
            return null;
        }
        BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        conn.disconnect();
        return sb.toString();
    }

    private String httpPost(String urlStr, String jsonBody) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(2500);
        conn.setReadTimeout(4000);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        OutputStream os = conn.getOutputStream();
        os.write(jsonBody.getBytes("UTF-8"));
        os.flush();
        os.close();
        if (conn.getResponseCode() != 200) {
            conn.disconnect();
            return null;
        }
        BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        conn.disconnect();
        return sb.toString();
    }

    private Bitmap downloadBitmap(String urlStr) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(4000);
            if (conn.getResponseCode() == 200) {
                InputStream is = conn.getInputStream();
                Bitmap bmp = BitmapFactory.decodeStream(is);
                is.close();
                conn.disconnect();
                return bmp;
            }
            conn.disconnect();
        } catch (Exception ignored) {}
        return null;
    }
}
