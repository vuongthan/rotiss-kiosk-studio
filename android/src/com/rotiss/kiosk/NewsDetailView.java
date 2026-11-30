package com.rotiss.kiosk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Lightweight single-View Canvas News Bento overlay (Latest + Hot).
 * Tapping any article forwards its URL to Windows PC default browser via /api/open_url.
 */
public class NewsDetailView extends View {
    public interface Listener {
        void onClose();
        void onRefresh();
        void onOpenArticle(String url, String title);
        void onSelectTopic(String topic);
        void onUserInteraction();
    }

    private static final int MAX_ITEMS = 5;
    private static final int MAX_TOPICS = 6; // Slot 0 = "Tất cả", 1..5 = #tags

    private final Listener listener;
    private String provider = "VnExpress";
    private String source = "pc";
    private String statusBanner = "";
    private boolean loading = false;

    private final String[] latestTitle = new String[MAX_ITEMS];
    private final String[] latestSummary = new String[MAX_ITEMS];
    private final String[] latestLink = new String[MAX_ITEMS];
    private final String[] latestTime = new String[MAX_ITEMS];
    private int latestCount = 0;

    private final String[] hotTitle = new String[MAX_ITEMS];
    private final String[] hotSummary = new String[MAX_ITEMS];
    private final String[] hotLink = new String[MAX_ITEMS];
    private final String[] hotTime = new String[MAX_ITEMS];
    private int hotCount = 0;

    private final String[] topics = new String[MAX_TOPICS];
    private final String[] topicValues = new String[MAX_TOPICS];
    private final RectF[] topicRects = new RectF[MAX_TOPICS];
    private float topicBarTop = 0f;
    private float topicBarBottom = 0f;
    private int topicCount = 0;
    private String activeTopic = "";

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF panelRect = new RectF();
    private final RectF rect = new RectF();
    private final RectF btnRefreshRect = new RectF();
    private final RectF btnCloseRect = new RectF();
    private final RectF[] latestRects = new RectF[MAX_ITEMS];
    private final RectF[] hotRects = new RectF[MAX_ITEMS];

    private int pressedKind = 0; // 1=close, 2=refresh, 3=latest, 4=hot, 5=topic
    private int pressedIdx = -1;
    private int highlightKind = 0;
    private int highlightIdx = -1;

    public NewsDetailView(Context ctx, Listener listener) {
        super(ctx);
        this.listener = listener;
        strokePaint.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < MAX_ITEMS; i++) {
            latestRects[i] = new RectF();
            hotRects[i] = new RectF();
        }
        for (int i = 0; i < MAX_TOPICS; i++) {
            topicRects[i] = new RectF();
        }
        setClickable(true);
    }

    public void setLoading(boolean loading) {
        this.loading = loading;
        if (loading) statusBanner = "Đang tải tin mới...";
        invalidate();
    }

    public void setStatusBanner(String msg) {
        this.statusBanner = msg != null ? msg : "";
        invalidate();
    }

    public void setNewsData(JSONObject data) {
        if (data == null) return;
        this.loading = false;
        this.provider = data.optString("provider", "VnExpress");
        this.source = data.optString("source", "pc");
        if (data.has("topic")) this.activeTopic = data.optString("topic", "");
        if (this.statusBanner.startsWith("Đang tải")) this.statusBanner = "";

        JSONArray lArr = data.optJSONArray("latest");
        latestCount = 0;
        if (lArr != null) {
            int n = Math.min(MAX_ITEMS, lArr.length());
            for (int i = 0; i < n; i++) {
                JSONObject o = lArr.optJSONObject(i);
                if (o == null) continue;
                latestTitle[latestCount] = o.optString("title", "");
                latestSummary[latestCount] = o.optString("summary", "");
                latestLink[latestCount] = o.optString("link", "");
                latestTime[latestCount] = o.optString("time", "");
                latestCount++;
            }
        }

        JSONArray hArr = data.optJSONArray("hot");
        hotCount = 0;
        if (hArr != null) {
            int n = Math.min(MAX_ITEMS, hArr.length());
            for (int i = 0; i < n; i++) {
                JSONObject o = hArr.optJSONObject(i);
                if (o == null) continue;
                hotTitle[hotCount] = o.optString("title", "");
                hotSummary[hotCount] = o.optString("summary", "");
                hotLink[hotCount] = o.optString("link", "");
                hotTime[hotCount] = o.optString("time", "");
                hotCount++;
            }
        }

        JSONArray tArr = data.optJSONArray("topics");
        topicCount = 0;
        topics[topicCount] = "Tất cả";
        topicValues[topicCount] = "";
        topicCount++;
        if (tArr != null) {
            int n = Math.min(MAX_TOPICS - 1, tArr.length());
            for (int i = 0; i < n; i++) {
                String t = tArr.optString(i, "");
                if (t.length() > 0) {
                    topics[topicCount] = "#" + t;
                    topicValues[topicCount] = t;
                    topicCount++;
                }
            }
        }
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int act = event.getActionMasked();
        float x = event.getX();
        float y = event.getY();
        if (act == MotionEvent.ACTION_DOWN) {
            if (listener != null) listener.onUserInteraction();
            pressedKind = 0;
            pressedIdx = -1;
            if (hit(btnCloseRect, x, y, 16f)) {
                pressedKind = 1;
            } else if (hit(btnRefreshRect, x, y, 14f)) {
                pressedKind = 2;
            } else if (x < panelRect.left - 4f || x > panelRect.right + 4f || y < panelRect.top - 4f || y > panelRect.bottom + 4f) {
                pressedKind = 1;
            } else if (topicCount > 0 && y >= topicBarTop - 22f && y <= topicBarBottom + 24f) {
                // Generous 84px-tall vertical touch zone + seamless horizontal midpoint split
                int bestIdx = -1;
                float bestDist = Float.MAX_VALUE;
                for (int i = 0; i < topicCount; i++) {
                    if (topicRects[i].isEmpty()) continue;
                    float dist = Math.abs(x - topicRects[i].centerX());
                    if (dist < bestDist) { bestDist = dist; bestIdx = i; }
                }
                if (bestIdx >= 0) {
                    pressedKind = 5; pressedIdx = bestIdx;
                    invalidate();
                }
            } else {
                for (int i = 0; i < latestCount; i++) {
                    if (hit(latestRects[i], x, y, 4f)) {
                        pressedKind = 3; pressedIdx = i; break;
                    }
                }
                if (pressedKind == 0) {
                    for (int i = 0; i < hotCount; i++) {
                        if (hit(hotRects[i], x, y, 4f)) {
                            pressedKind = 4; pressedIdx = i; break;
                        }
                    }
                }
            }
            return true;
        } else if (act == MotionEvent.ACTION_CANCEL) {
            pressedKind = 0;
            pressedIdx = -1;
            invalidate();
            return true;
        } else if (act == MotionEvent.ACTION_UP) {
            int k = pressedKind;
            int idx = pressedIdx;
            pressedKind = 0;
            pressedIdx = -1;
            if (k != 0 && listener != null) {
                playSoundEffect(SoundEffectConstants.CLICK);
                if (k == 1) {
                    listener.onClose();
                } else if (k == 2) {
                    setLoading(true);
                    listener.onRefresh();
                } else if (k == 5 && idx >= 0 && idx < topicCount) {
                    String val = topicValues[idx];
                    activeTopic = (val.length() > 0 && val.equalsIgnoreCase(activeTopic)) ? "" : val;
                    highlightKind = 0; highlightIdx = -1;
                    setLoading(true);
                    listener.onSelectTopic(activeTopic);
                } else if (k == 3 && idx >= 0 && idx < latestCount) {
                    highlightKind = 3; highlightIdx = idx;
                    statusBanner = "Đang mở trên trình duyệt PC...";
                    invalidate();
                    listener.onOpenArticle(latestLink[idx], latestTitle[idx]);
                } else if (k == 4 && idx >= 0 && idx < hotCount) {
                    highlightKind = 4; highlightIdx = idx;
                    statusBanner = "Đang mở trên trình duyệt PC...";
                    invalidate();
                    listener.onOpenArticle(hotLink[idx], hotTitle[idx]);
                }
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

        canvas.drawColor(Color.argb(228, 10, 13, 19));

        float marginX = Math.max(16f, w * 0.022f);
        float marginY = Math.max(14f, h * 0.032f);
        panelRect.set(marginX, marginY, w - marginX, h - marginY);

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(Color.rgb(22, 25, 32));
        canvas.drawRoundRect(panelRect, 22f, 22f, fillPaint);

        strokePaint.setStrokeWidth(1.4f);
        strokePaint.setColor(Color.argb(46, 255, 255, 255));
        canvas.drawRoundRect(panelRect, 22f, 22f, strokePaint);

        float pad = 18f;
        float innerL = panelRect.left + pad;
        float innerT = panelRect.top + 14f;
        float innerR = panelRect.right - pad;
        float innerB = panelRect.bottom - 14f;

        // 1. Header Bar
        float headH = 38f;
        drawHeader(canvas, innerL, innerT, innerR, headH);

        // 2. Dedicated Large #Tag Filter Bar
        float topicH = 38f;
        topicBarTop = innerT + headH + 8f;
        topicBarBottom = topicBarTop + topicH;
        drawTopicBar(canvas, innerL, topicBarTop, innerR, topicH);

        float colTop = topicBarBottom + 10f;
        float colH = innerB - colTop;
        float colGap = 14f;
        float colW = (innerR - innerL - colGap) / 2f;

        drawNewsColumn(canvas, innerL, colTop, colW, colH,
                "MỚI NHẤT", Color.rgb(56, 189, 248), false,
                latestTitle, latestSummary, latestTime, latestCount, latestRects);

        drawNewsColumn(canvas, innerL + colW + colGap, colTop, colW, colH,
                "ĐANG HOT • NỔI BẬT", Color.rgb(249, 115, 22), true,
                hotTitle, hotSummary, hotTime, hotCount, hotRects);
    }

    private void drawHeader(Canvas canvas, float l, float t, float r, float h) {
        // Accent badge dot
        fillPaint.setColor(Color.rgb(249, 115, 22));
        canvas.drawCircle(l + 9f, t + 13f, 6f, fillPaint);

        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.WHITE);
        paint.setTextSize(17.5f);
        canvas.drawText("Tin Tức Việt Nam", l + 24f, t + 18f, paint);

        String sub = provider + "  •  " + ("direct".equals(source) ? "Online dự phòng" : "Đồng bộ PC LAN")
                + (activeTopic.length() > 0 ? ("  •  Chủ đề: #" + activeTopic) : "")
                + "  •  Chạm tin để mở trên PC  •  Tự đóng 30s";
        if (statusBanner.length() > 0) {
            sub = statusBanner + "  •  Tự đóng 30s";
        }
        paint.setTypeface(Typeface.SANS_SERIF);
        paint.setColor(statusBanner.startsWith("✓") ? Color.rgb(110, 231, 183)
                : (statusBanner.startsWith("⚠") ? Color.rgb(253, 230, 138) : Color.argb(170, 255, 255, 255)));
        paint.setTextSize(11.5f);
        canvas.drawText(sub, l + 24f, t + 34f, paint);

        // Close & Refresh buttons
        float btnH = 34f;
        float by = t + (h - btnH) / 2f;
        btnCloseRect.set(r - 86f, by, r, by + btnH);
        btnRefreshRect.set(btnCloseRect.left - 48f, by, btnCloseRect.left - 10f, by + btnH);
        drawPillButton(canvas, btnRefreshRect, "↻", false);
        drawPillButton(canvas, btnCloseRect, "✕ Đóng", true);
    }

    private void drawTopicBar(Canvas canvas, float l, float t, float r, float h) {
        for (int i = 0; i < MAX_TOPICS; i++) topicRects[i].setEmpty();
        if (topicCount <= 0) return;
        float gap = 8f;
        float pillW = (r - l - gap * (topicCount - 1)) / topicCount;
        paint.setTextSize(12.5f);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseY = t + h / 2f - (fm.ascent + fm.descent) / 2f;
        for (int i = 0; i < topicCount; i++) {
            float pl = l + i * (pillW + gap);
            topicRects[i].set(pl, t, pl + pillW, t + h);
            boolean isActive = topicValues[i].equalsIgnoreCase(activeTopic);
            boolean isDown = (pressedKind == 5 && pressedIdx == i);
            fillPaint.setColor(isActive ? Color.rgb(56, 189, 248) : (isDown ? Color.rgb(56, 68, 88) : Color.rgb(34, 40, 52)));
            canvas.drawRoundRect(topicRects[i], h / 2f, h / 2f, fillPaint);
            strokePaint.setStrokeWidth((isActive || isDown) ? 1.8f : 1.0f);
            strokePaint.setColor((isActive || isDown) ? Color.WHITE : Color.argb(72, 56, 189, 248));
            canvas.drawRoundRect(topicRects[i], h / 2f, h / 2f, strokePaint);
            paint.setColor(isActive ? Color.rgb(15, 23, 42) : Color.rgb(203, 213, 225));
            canvas.drawText(topics[i], topicRects[i].centerX(), baseY, paint);
        }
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

    private void drawNewsColumn(Canvas canvas, float l, float t, float w, float h,
                                String heading, int accentRgb, boolean ranked,
                                String[] titles, String[] summaries, String[] times,
                                int count, RectF[] hitRects) {
        // Column container
        rect.set(l, t, l + w, t + h);
        fillPaint.setColor(Color.rgb(29, 33, 42));
        canvas.drawRoundRect(rect, 16f, 16f, fillPaint);
        strokePaint.setStrokeWidth(1.1f);
        strokePaint.setColor(Color.argb(34, 255, 255, 255));
        canvas.drawRoundRect(rect, 16f, 16f, strokePaint);

        // Column header
        fillPaint.setColor(accentRgb);
        canvas.drawRect(l + 14f, t + 14f, l + 18f, t + 28f, fillPaint);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.WHITE);
        paint.setTextSize(13.5f);
        canvas.drawText(heading, l + 26f, t + 26f, paint);

        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setTypeface(Typeface.SANS_SERIF);
        paint.setColor(Color.argb(145, 255, 255, 255));
        paint.setTextSize(11f);
        canvas.drawText(count > 0 ? (count + " tin • Mở PC ↗") : (loading ? "Đang tải..." : "Chưa có tin"), l + w - 14f, t + 25f, paint);

        if (count == 0) {
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(Color.argb(145, 255, 255, 255));
            paint.setTextSize(13f);
            canvas.drawText(loading ? "Đang lấy bản tin mới nhất..." : "Chạm ↻ để tải lại tin tức", l + w / 2f, t + h * 0.52f, paint);
            return;
        }

        float listTop = t + 38f;
        float listPad = 10f;
        float cardGap = 8f;
        float cardH = (h - 38f - listPad - cardGap * (MAX_ITEMS - 1)) / MAX_ITEMS;

        for (int i = 0; i < count; i++) {
            float ct = listTop + i * (cardH + cardGap);
            RectF cr = hitRects[i];
            cr.set(l + listPad, ct, l + w - listPad, ct + cardH);

            boolean isSelected = (highlightKind == (ranked ? 4 : 3) && highlightIdx == i);
            fillPaint.setColor(isSelected ? Color.argb(46, 56, 189, 248) : Color.rgb(38, 43, 54));
            canvas.drawRoundRect(cr, 12f, 12f, fillPaint);
            strokePaint.setStrokeWidth(isSelected ? 1.5f : 1.0f);
            strokePaint.setColor(isSelected ? Color.rgb(56, 189, 248) : Color.argb(28, 255, 255, 255));
            canvas.drawRoundRect(cr, 12f, 12f, strokePaint);

            float textLeft = cr.left + 12f;
            if (ranked) {
                float badgeSz = 22f;
                rect.set(cr.left + 10f, cr.top + 10f, cr.left + 10f + badgeSz, cr.top + 10f + badgeSz);
                fillPaint.setColor(i < 3 ? accentRgb : Color.argb(45, 255, 255, 255));
                canvas.drawRoundRect(rect, 7f, 7f, fillPaint);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
                paint.setColor(Color.WHITE);
                paint.setTextSize(11.5f);
                canvas.drawText(String.valueOf(i + 1), rect.centerX(), rect.centerY() + 4f, paint);
                textLeft = rect.right + 10f;
            }

            float rightReserve = (times[i] != null && times[i].length() > 0) ? 46f : 22f;
            float maxTextW = cr.right - textLeft - rightReserve;

            // Time on top-right
            if (times[i] != null && times[i].length() > 0) {
                paint.setTextAlign(Paint.Align.RIGHT);
                paint.setTypeface(Typeface.SANS_SERIF);
                paint.setColor(Color.argb(145, 255, 255, 255));
                paint.setTextSize(10.5f);
                canvas.drawText(times[i], cr.right - 10f, cr.top + 20f, paint);
            }

            // Title (up to 2 lines cleanly wrapped)
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setColor(Color.WHITE);
            paint.setTextSize(13f);
            float nextY = drawWrappedLines(canvas, titles[i], textLeft, cr.top + 21f, maxTextW, 16f, 2);

            // Brief Summary (1-2 lines below title)
            String sum = summaries[i];
            if (sum != null && sum.length() > 0 && nextY < cr.bottom - 6f) {
                paint.setTypeface(Typeface.SANS_SERIF);
                paint.setColor(Color.argb(170, 226, 232, 240));
                paint.setTextSize(11f);
                int maxSumLines = (cr.bottom - nextY) > 22f ? 2 : 1;
                drawWrappedLines(canvas, sum, textLeft, nextY + 1f, cr.right - textLeft - 12f, 14f, maxSumLines);
            }
        }
    }

    private float drawWrappedLines(Canvas canvas, String txt, float x, float baselineY, float maxW, float lineStep, int maxLines) {
        if (txt == null || txt.length() == 0 || maxW <= 20f) return baselineY;
        int start = 0;
        int len = txt.length();
        float curY = baselineY;
        for (int line = 0; line < maxLines && start < len; line++) {
            int count = paint.breakText(txt, start, len, true, maxW, null);
            if (count <= 0) break;
            int end = start + count;
            if (end < len && line < maxLines - 1) {
                int sp = txt.lastIndexOf(' ', end);
                if (sp > start + 4) end = sp;
            }
            String segment = txt.substring(start, end).trim();
            if (line == maxLines - 1 && end < len && segment.length() > 2) {
                segment = segment.substring(0, segment.length() - 1).trim() + "…";
            }
            canvas.drawText(segment, x, curY, paint);
            curY += lineStep;
            start = end;
            while (start < len && txt.charAt(start) == ' ') start++;
        }
        return curY;
    }
}
