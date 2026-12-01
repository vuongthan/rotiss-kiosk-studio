package com.rotiss.kiosk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Interactive Rotatable Vinyl Disc YouTube Playlist / Up Next selector.
 * Supports smooth angular drag with momentum fling, direct wedge tap-to-play,
 * quick scrub bar for deep playlists (up to 50 tracks), and 30s auto-close.
 */
public class MediaQueueView extends View {
    public interface Listener {
        void onClose();
        void onRefresh();
        void onSelectItem(String videoId, int index, String title);
        void onUserInteraction();
    }

    private static final int MAX_ITEMS = 50;
    private static final float STEP_DEG = 20.5f;
    private static final float VISIBLE_HALF_ARC = 96f;

    private final Listener listener;
    private String listTitle = "Danh sách phát YouTube";
    private String currentVideoId = "";
    private boolean connected = false;
    private String source = "userscript";
    private boolean loading = false;
    private String statusBanner = "";

    private final String[] itemVideoIds = new String[MAX_ITEMS];
    private final String[] itemTitles = new String[MAX_ITEMS];
    private final String[] itemChannels = new String[MAX_ITEMS];
    private final String[] itemDurations = new String[MAX_ITEMS];
    private final boolean[] itemActive = new boolean[MAX_ITEMS];
    private int itemCount = 0;

    // Wheel rotation state (in track units: 0.0f .. itemCount-1)
    private float scrollOffset = 0f;
    private float targetSnapOffset = -1f;
    private float scrollVelocity = 0f; // tracks per ~16ms frame
    private boolean animating = false;

    // Disc geometry updated during onDraw
    private float wheelCx = 36f;
    private float wheelCy = 300f;
    private float innerR = 94f;
    private float outerR = 456f;
    private Shader discShader = null;
    private Shader sheenShader = null;
    private Shader labelShader = null;
    private float lastShaderR = -1f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint discPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path playTriPath = new Path();

    private final RectF panelRect = new RectF();
    private final RectF discOval = new RectF();
    private final RectF rect = new RectF();
    private final RectF btnRefreshRect = new RectF();
    private final RectF btnCloseRect = new RectF();
    private final RectF btnPlayFocusedRect = new RectF();
    private final RectF btnStepUpRect = new RectF();
    private final RectF btnStepDownRect = new RectF();
    private final RectF scrubTrackRect = new RectF();

    // Touch tracking
    private int dragMode = 0; // 0=none, 1=wheel, 2=scrub, 3=btn_close, 4=btn_refresh, 5=btn_play, 6=btn_up, 7=btn_down, 8=outside
    private float downX, downY, prevX, prevY;
    private float totalMoveDist = 0f;
    private long prevMoveMs = 0L;

    private final Runnable animRunnable = new Runnable() {
        @Override
        public void run() {
            if (!animating) return;
            boolean keepGoing = false;
            float maxOff = Math.max(0, itemCount - 1);

            if (targetSnapOffset >= 0f) {
                float diff = targetSnapOffset - scrollOffset;
                if (Math.abs(diff) < 0.012f) {
                    scrollOffset = targetSnapOffset;
                    targetSnapOffset = -1f;
                } else {
                    scrollOffset += diff * 0.30f;
                    keepGoing = true;
                }
            } else if (Math.abs(scrollVelocity) > 0.06f) {
                scrollOffset += scrollVelocity;
                scrollVelocity *= 0.89f;
                if (scrollOffset <= 0f) {
                    scrollOffset = 0f;
                    scrollVelocity = 0f;
                } else if (scrollOffset >= maxOff) {
                    scrollOffset = maxOff;
                    scrollVelocity = 0f;
                }
                keepGoing = true;
            } else if (itemCount > 0) {
                scrollVelocity = 0f;
                float nearest = Math.max(0f, Math.min(maxOff, Math.round(scrollOffset)));
                float diff = nearest - scrollOffset;
                if (Math.abs(diff) > 0.008f) {
                    scrollOffset += diff * 0.32f;
                    keepGoing = true;
                } else {
                    scrollOffset = nearest;
                }
            }

            invalidate();
            if (keepGoing) {
                postDelayed(this, 16L);
            } else {
                animating = false;
            }
        }
    };

    public MediaQueueView(Context ctx, Listener listener) {
        super(ctx);
        this.listener = listener;
        strokePaint.setStyle(Paint.Style.STROKE);
        setClickable(true);
    }

    @Override
    protected void onDetachedFromWindow() {
        animating = false;
        removeCallbacks(animRunnable);
        super.onDetachedFromWindow();
    }

    public void setLoading(boolean loading) {
        this.loading = loading;
        if (loading) statusBanner = "Đang đồng bộ danh sách phát từ PC...";
        invalidate();
    }

    public void setStatusBanner(String msg) {
        this.statusBanner = msg != null ? msg : "";
        invalidate();
    }

    public void setQueueData(JSONObject data) {
        this.loading = false;
        if (data == null) {
            statusBanner = "Không đọc được dữ liệu YouTube Queue từ PC";
            invalidate();
            return;
        }
        connected = data.optBoolean("connected", false);
        source = data.optString("source", "userscript");
        currentVideoId = data.optString("currentVideoId", "");
        String lt = data.optString("listTitle", "");
        listTitle = lt.length() > 0 ? lt : "Danh sách phát YouTube";

        JSONArray arr = data.optJSONArray("items");
        int prevCount = itemCount;
        int activeIdx = -1;
        itemCount = 0;
        if (arr != null) {
            int n = Math.min(MAX_ITEMS, arr.length());
            for (int i = 0; i < n; i++) {
                JSONObject it = arr.optJSONObject(i);
                if (it == null) continue;
                String title = it.optString("title", "").trim();
                if (title.length() == 0) continue;
                itemVideoIds[itemCount] = it.optString("videoId", "");
                itemTitles[itemCount] = title;
                itemChannels[itemCount] = it.optString("channel", "");
                itemDurations[itemCount] = it.optString("duration", "");
                boolean isAct = it.optBoolean("active", false)
                        || (currentVideoId.length() > 0 && currentVideoId.equals(itemVideoIds[itemCount]));
                itemActive[itemCount] = isAct;
                if (isAct && activeIdx < 0) activeIdx = itemCount;
                itemCount++;
            }
        }

        if (itemCount > 0) {
            if (prevCount == 0 && activeIdx >= 0) {
                scrollOffset = activeIdx;
            } else {
                scrollOffset = Math.max(0f, Math.min(itemCount - 1, scrollOffset));
            }
        } else {
            scrollOffset = 0f;
        }

        if (!connected && "history".equals(source)) {
            statusBanner = "Dùng lịch sử SMTC • Bật Userscript trên Firefox để đồng bộ cả Playlist.";
        } else if (!connected && itemCount == 0) {
            statusBanner = "Chưa thấy tab YouTube nào đang gửi queue.";
        } else if (connected && itemCount > 0) {
            statusBanner = "Xoay đĩa để chọn bài sâu hơn • Chạm thẳng bài để phát";
        } else {
            statusBanner = "";
        }
        invalidate();
    }

    private void startAnim() {
        if (!animating) {
            animating = true;
            removeCallbacks(animRunnable);
            postDelayed(animRunnable, 16L);
        }
    }

    private void stopAnim() {
        animating = false;
        removeCallbacks(animRunnable);
    }

    private int getCenterIndex() {
        if (itemCount <= 0) return -1;
        int idx = Math.round(scrollOffset);
        if (idx < 0) return 0;
        if (idx >= itemCount) return itemCount - 1;
        return idx;
    }

    private void triggerPlayIndex(int idx) {
        if (idx < 0 || idx >= itemCount) return;
        for (int i = 0; i < itemCount; i++) {
            itemActive[i] = (i == idx);
        }
        targetSnapOffset = idx;
        scrollVelocity = 0f;
        startAnim();
        statusBanner = connected
                ? "Đang chuyển sang: " + itemTitles[idx]
                : "Đang mở trên trình duyệt PC...";
        invalidate();
        if (listener != null) {
            listener.onSelectItem(itemVideoIds[idx], idx, itemTitles[idx]);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int act = event.getActionMasked();
        float x = event.getX();
        float y = event.getY();

        if (act == MotionEvent.ACTION_DOWN) {
            if (listener != null) listener.onUserInteraction();
            stopAnim();
            targetSnapOffset = -1f;
            scrollVelocity = 0f;
            downX = prevX = x;
            downY = prevY = y;
            totalMoveDist = 0f;
            prevMoveMs = System.currentTimeMillis();
            dragMode = 0;

            if (hit(btnCloseRect, x, y, 14f)) {
                dragMode = 3;
            } else if (hit(btnRefreshRect, x, y, 14f)) {
                dragMode = 4;
            } else if (x < panelRect.left - 4f || x > panelRect.right + 4f
                    || y < panelRect.top - 4f || y > panelRect.bottom + 4f) {
                dragMode = 8;
            } else if (itemCount > 0 && hit(btnPlayFocusedRect, x, y, 8f)) {
                dragMode = 5;
            } else if (itemCount > 1 && hit(btnStepUpRect, x, y, 10f)) {
                dragMode = 6;
            } else if (itemCount > 1 && hit(btnStepDownRect, x, y, 10f)) {
                dragMode = 7;
            } else if (itemCount > 1 && hit(scrubTrackRect, x, y, 16f)) {
                dragMode = 2;
                applyScrubAt(x);
            } else if (itemCount > 0 && x <= wheelCx + outerR + 24f) {
                dragMode = 1;
            }
            invalidate();
            return true;
        } else if (act == MotionEvent.ACTION_MOVE) {
            if (listener != null) listener.onUserInteraction();
            float dx = x - prevX;
            float dy = y - prevY;
            totalMoveDist += (float) Math.hypot(dx, dy);
            long now = System.currentTimeMillis();
            long dt = Math.max(8L, now - prevMoveMs);

            if (dragMode == 1 && itemCount > 1) {
                // Smooth polar cross-product rotation around disc center (no +/-180 deg discontinuity)
                float rx = x - wheelCx;
                float ry = y - wheelCy;
                float rSq = Math.max(150f * 150f, rx * rx + ry * ry);
                float dRad = (rx * dy - ry * dx) / rSq;
                float dDeg = (float) Math.toDegrees(dRad);
                dDeg = Math.max(-24f, Math.min(24f, dDeg));
                float dTracks = -dDeg / STEP_DEG;

                float maxOff = itemCount - 1;
                scrollOffset = Math.max(0f, Math.min(maxOff, scrollOffset + dTracks));
                float instantVel = dTracks * (16f / dt);
                scrollVelocity = scrollVelocity * 0.55f + instantVel * 0.45f;
                invalidate();
            } else if (dragMode == 2 && itemCount > 1) {
                applyScrubAt(x);
            }

            prevX = x;
            prevY = y;
            prevMoveMs = now;
            return true;
        } else if (act == MotionEvent.ACTION_CANCEL) {
            dragMode = 0;
            scrollVelocity = 0f;
            if (itemCount > 0) startAnim();
            invalidate();
            return true;
        } else if (act == MotionEvent.ACTION_UP) {
            int mode = dragMode;
            dragMode = 0;
            boolean isTap = totalMoveDist < 16f;

            if (mode == 3 || mode == 8) {
                playSoundEffect(SoundEffectConstants.CLICK);
                if (listener != null) listener.onClose();
            } else if (mode == 4) {
                playSoundEffect(SoundEffectConstants.CLICK);
                setLoading(true);
                if (listener != null) listener.onRefresh();
            } else if (mode == 5 && isTap) {
                int cIdx = getCenterIndex();
                if (cIdx >= 0) {
                    playSoundEffect(SoundEffectConstants.CLICK);
                    triggerPlayIndex(cIdx);
                }
            } else if (mode == 6 && isTap && itemCount > 1) {
                playSoundEffect(SoundEffectConstants.CLICK);
                targetSnapOffset = Math.max(0f, getCenterIndex() - 1);
                scrollVelocity = 0f;
                startAnim();
            } else if (mode == 7 && isTap && itemCount > 1) {
                playSoundEffect(SoundEffectConstants.CLICK);
                targetSnapOffset = Math.min(itemCount - 1, getCenterIndex() + 1);
                scrollVelocity = 0f;
                startAnim();
            } else if (mode == 1) {
                if (isTap && itemCount > 0) {
                    float rx = x - wheelCx;
                    float ry = y - wheelCy;
                    float dist = (float) Math.hypot(rx, ry);
                    if (dist >= innerR * 0.85f && dist <= outerR + 18f) {
                        float tapDeg = (float) Math.toDegrees(Math.atan2(ry, rx));
                        int hitIdx = Math.round(scrollOffset + tapDeg / STEP_DEG);
                        if (hitIdx >= 0 && hitIdx < itemCount) {
                            playSoundEffect(SoundEffectConstants.CLICK);
                            triggerPlayIndex(hitIdx);
                            return true;
                        }
                    }
                }
                if (itemCount > 0) startAnim();
            } else if (mode == 2 && itemCount > 0) {
                scrollVelocity = 0f;
                startAnim();
            }
            invalidate();
            return true;
        }
        return true;
    }

    private void applyScrubAt(float x) {
        if (itemCount <= 1 || scrubTrackRect.width() <= 1f) return;
        float t = (x - scrubTrackRect.left) / scrubTrackRect.width();
        t = Math.max(0f, Math.min(1f, t));
        scrollOffset = t * (itemCount - 1);
        scrollVelocity = 0f;
        invalidate();
    }

    private boolean hit(RectF r, float x, float y, float pad) {
        return !r.isEmpty() && x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        canvas.drawColor(Color.argb(232, 10, 13, 19));

        float marginX = Math.max(18f, w * 0.018f);
        float marginY = Math.max(14f, h * 0.024f);
        panelRect.set(marginX, marginY, w - marginX, h - marginY);

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(Color.rgb(20, 23, 31));
        canvas.drawRoundRect(panelRect, 22f, 22f, fillPaint);

        strokePaint.setStrokeWidth(1.5f);
        strokePaint.setColor(Color.argb(65, 255, 255, 255));
        canvas.drawRoundRect(panelRect, 22f, 22f, strokePaint);

        // Disc geometry anchored cleanly on the left side of landscape panel
        wheelCx = panelRect.left + 16f;
        wheelCy = panelRect.centerY();
        innerR = Math.min(96f, h * 0.16f);
        outerR = Math.min(460f, panelRect.width() * 0.47f);
        discOval.set(wheelCx - outerR, wheelCy - outerR, wheelCx + outerR, wheelCy + outerR);

        if (discShader == null || Math.abs(lastShaderR - outerR) > 1f) {
            lastShaderR = outerR;
            discShader = new RadialGradient(
                    wheelCx, wheelCy, outerR,
                    new int[]{Color.rgb(26, 29, 38), Color.rgb(13, 15, 21), Color.rgb(8, 9, 13)},
                    new float[]{0.20f, 0.62f, 1.0f},
                    Shader.TileMode.CLAMP
            );
            sheenShader = new SweepGradient(
                    wheelCx, wheelCy,
                    new int[]{
                            Color.argb(6, 255, 255, 255),
                            Color.argb(38, 226, 232, 240),
                            Color.argb(4, 255, 255, 255),
                            Color.argb(6, 255, 255, 255),
                            Color.argb(36, 226, 232, 240),
                            Color.argb(6, 255, 255, 255)
                    },
                    new float[]{0.00f, 0.14f, 0.30f, 0.50f, 0.65f, 1.00f}
            );
            labelShader = new RadialGradient(
                    wheelCx, wheelCy, innerR,
                    new int[]{Color.rgb(228, 72, 54), Color.rgb(185, 28, 28), Color.rgb(127, 29, 29)},
                    new float[]{0.0f, 0.72f, 1.0f},
                    Shader.TileMode.CLAMP
            );
        }

        // Top-right action buttons (always present regardless of queue state)
        float rightEdge = panelRect.right - 22f;
        float topY = panelRect.top + 18f;
        float btnH = 40f;
        btnCloseRect.set(rightEdge - 102f, topY, rightEdge, topY + btnH);
        fillPaint.setColor(dragMode == 3 ? Color.rgb(58, 65, 80) : Color.rgb(42, 47, 58));
        canvas.drawRoundRect(btnCloseRect, 12f, 12f, fillPaint);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.rgb(241, 245, 249));
        paint.setTextSize(15f);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("✕ Đóng", btnCloseRect.centerX(), btnCloseRect.centerY() + 5.5f, paint);

        btnRefreshRect.set(btnCloseRect.left - 12f - 46f, topY, btnCloseRect.left - 12f, topY + btnH);
        fillPaint.setColor(dragMode == 4 ? Color.rgb(45, 58, 76) : Color.rgb(34, 42, 54));
        canvas.drawRoundRect(btnRefreshRect, 12f, 12f, fillPaint);
        paint.setColor(Color.rgb(56, 189, 248));
        paint.setTextSize(20f);
        canvas.drawText("↻", btnRefreshRect.centerX(), btnRefreshRect.centerY() + 7f, paint);

        if (itemCount == 0) {
            btnPlayFocusedRect.setEmpty();
            btnStepUpRect.setEmpty();
            btnStepDownRect.setEmpty();
            scrubTrackRect.setEmpty();
            drawEmptyState(canvas, topY, btnH);
            return;
        }

        // 1. Draw Realistic Rotatable Vinyl Record ("Đĩa Than") clipped cleanly inside panelRect
        canvas.save();
        canvas.clipRect(panelRect.left + 2f, panelRect.top + 2f, panelRect.right - 2f, panelRect.bottom - 2f);

        // Deep obsidian black vinyl platter
        discPaint.setStyle(Paint.Style.FILL);
        discPaint.setShader(discShader);
        canvas.drawCircle(wheelCx, wheelCy, outerR, discPaint);

        // Anisotropic diagonal studio light gleam across the record
        discPaint.setShader(sheenShader);
        canvas.drawCircle(wheelCx, wheelCy, outerR - 4f, discPaint);
        discPaint.setShader(null);

        // Outer vinyl bevel & specular edge highlight
        strokePaint.setStrokeWidth(5f);
        strokePaint.setColor(Color.rgb(34, 38, 49));
        canvas.drawCircle(wheelCx, wheelCy, outerR - 2.5f, strokePaint);
        strokePaint.setStrokeWidth(1.5f);
        strokePaint.setColor(Color.argb(120, 203, 213, 225));
        canvas.drawCircle(wheelCx, wheelCy, outerR - 1f, strokePaint);

        // Fine concentric micro-grooves + silent band gaps + glossy inner run-out dead-wax band
        float grooveStart = innerR + 22f;
        float grooveEnd = outerR - 14f;
        int grooveCount = 26;
        for (int g = 0; g < grooveCount; g++) {
            float gr = grooveStart + (grooveEnd - grooveStart) * (g / (float) (grooveCount - 1));
            boolean majorBand = (g % 5 == 0);
            strokePaint.setStrokeWidth(majorBand ? 1.6f : 1.0f);
            strokePaint.setColor(Color.argb(majorBand ? 32 : 15, 226, 232, 240));
            canvas.drawCircle(wheelCx, wheelCy, gr, strokePaint);
        }
        // Subtle dead-wax ring border near label
        strokePaint.setStrokeWidth(1.5f);
        strokePaint.setColor(Color.argb(38, 255, 255, 255));
        canvas.drawCircle(wheelCx, wheelCy, innerR + 14f, strokePaint);

        // Centered Turntable Selection Beam (-STEP_DEG/2 .. +STEP_DEG/2 at 0 deg)
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(Color.argb(36, 245, 158, 11));
        canvas.drawArc(discOval, -STEP_DEG * 0.5f, STEP_DEG, true, fillPaint);

        // Gold hairline needle/selector guide boundaries on the 0 deg slot
        double topBeamRad = Math.toRadians(-STEP_DEG * 0.5f);
        double botBeamRad = Math.toRadians(STEP_DEG * 0.5f);
        strokePaint.setStrokeWidth(1.4f);
        strokePaint.setColor(Color.argb(115, 251, 191, 36));
        canvas.drawLine(
                wheelCx + (float) (innerR * Math.cos(topBeamRad)),
                wheelCy + (float) (innerR * Math.sin(topBeamRad)),
                wheelCx + (float) (outerR * Math.cos(topBeamRad)),
                wheelCy + (float) (outerR * Math.sin(topBeamRad)),
                strokePaint
        );
        canvas.drawLine(
                wheelCx + (float) (innerR * Math.cos(botBeamRad)),
                wheelCy + (float) (innerR * Math.sin(botBeamRad)),
                wheelCx + (float) (outerR * Math.cos(botBeamRad)),
                wheelCy + (float) (outerR * Math.sin(botBeamRad)),
                strokePaint
        );

        // Radial track slices along the rotating wheel
        int centerIdx = getCenterIndex();
        float radialStart = innerR + 28f;
        float durX = outerR - 24f;
        float titleMaxW = Math.max(90f, durX - radialStart - 54f);

        for (int i = 0; i < itemCount; i++) {
            float deg = (i - scrollOffset) * STEP_DEG;
            if (deg < -VISIBLE_HALF_ARC || deg > VISIBLE_HALF_ARC) continue;

            float absDeg = Math.abs(deg);
            float fade = Math.max(0.28f, 1.0f - (absDeg / VISIBLE_HALF_ARC) * 0.62f);
            boolean isCentered = (i == centerIdx && absDeg < STEP_DEG * 0.52f);
            boolean isPlaying = itemActive[i];

            // Soft divider line above each slice
            double sepRad = Math.toRadians(deg - STEP_DEG * 0.5f);
            strokePaint.setStrokeWidth(1f);
            strokePaint.setColor(Color.argb(Math.round(34 * fade), 255, 255, 255));
            canvas.drawLine(
                    wheelCx + (float) (innerR * Math.cos(sepRad)),
                    wheelCy + (float) (innerR * Math.sin(sepRad)),
                    wheelCx + (float) (outerR * Math.cos(sepRad)),
                    wheelCy + (float) (outerR * Math.sin(sepRad)),
                    strokePaint
            );

            canvas.save();
            canvas.translate(wheelCx, wheelCy);
            canvas.rotate(deg);

            // Active playing triangle indicator inside wedge
            float txStart = radialStart;
            if (isPlaying) {
                fillPaint.setStyle(Paint.Style.FILL);
                fillPaint.setColor(Color.rgb(251, 191, 36));
                playTriPath.reset();
                playTriPath.moveTo(txStart - 16f, -7f);
                playTriPath.lineTo(txStart - 16f, 7f);
                playTriPath.lineTo(txStart - 4f, 0f);
                playTriPath.close();
                canvas.drawPath(playTriPath, fillPaint);
                txStart += 6f;
            }

            // Track index + title along radius
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF,
                    (isCentered || isPlaying) ? Typeface.BOLD : Typeface.NORMAL));
            int alpha = Math.min(255, Math.round((isCentered || isPlaying ? 255 : 225) * fade));
            paint.setColor(isPlaying ? Color.rgb(254, 240, 138) : Color.argb(alpha, 248, 250, 252));
            paint.setTextSize(isCentered ? 16.5f : 14.5f);

            String label = (i + 1) + ". " + itemTitles[i];
            canvas.drawText(clipText(label, paint, durX - txStart - 52f), txStart, 5.5f, paint);

            // Duration near outer rim
            String dur = itemDurations[i];
            if (dur.length() > 0) {
                paint.setTextAlign(Paint.Align.RIGHT);
                paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
                paint.setTextSize(12.5f);
                paint.setColor(Color.argb(Math.round(alpha * 0.82f), 203, 213, 225));
                canvas.drawText(dur, durX, 4.5f, paint);
            }

            canvas.restore();
        }

        // Classic Vintage Crimson-Gold Vinyl LP Center Label + Brushed Steel Spindle
        discPaint.setStyle(Paint.Style.FILL);
        discPaint.setShader(labelShader);
        canvas.drawCircle(wheelCx, wheelCy, innerR, discPaint);
        discPaint.setShader(null);

        // Outer gold trim & inner pinstripe on center LP label
        strokePaint.setStrokeWidth(2.5f);
        strokePaint.setColor(Color.argb(210, 251, 191, 36));
        canvas.drawCircle(wheelCx, wheelCy, innerR - 4f, strokePaint);
        strokePaint.setStrokeWidth(1.2f);
        strokePaint.setColor(Color.argb(120, 254, 240, 138));
        canvas.drawCircle(wheelCx, wheelCy, innerR - 11f, strokePaint);

        // Brushed-steel turntable spindle hole & collar right at center
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(Color.rgb(226, 232, 240));
        canvas.drawCircle(wheelCx, wheelCy, 15f, fillPaint);
        fillPaint.setColor(Color.rgb(15, 18, 25));
        canvas.drawCircle(wheelCx, wheelCy, 7f, fillPaint);

        // Focused track counter inside visible half of crimson LP label
        if (centerIdx >= 0) {
            float hubTextX = wheelCx + innerR * 0.50f;
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setColor(Color.rgb(254, 249, 195));
            paint.setTextSize(18f);
            canvas.drawText((centerIdx + 1) + "/" + itemCount, hubTextX, wheelCy + 2f, paint);

            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setColor(Color.argb(215, 253, 224, 71));
            paint.setTextSize(9.5f);
            canvas.drawText("LP 33⅓", hubTextX, wheelCy + 19f, paint);
        }

        // Sleek subtle silver tonearm stylus pointer near top rim
        strokePaint.setStrokeWidth(5f);
        strokePaint.setColor(Color.argb(175, 203, 213, 225));
        float armPivotX = wheelCx + outerR - 18f;
        float armPivotY = panelRect.top + 14f;
        float headX = wheelCx + outerR - 44f;
        float headY = wheelCy - 22f;
        canvas.drawLine(armPivotX, armPivotY, headX + 8f, headY - 12f, strokePaint);
        fillPaint.setColor(Color.rgb(226, 232, 240));
        canvas.drawCircle(armPivotX, armPivotY, 10f, fillPaint);
        rect.set(headX - 8f, headY - 14f, headX + 12f, headY + 4f);
        fillPaint.setColor(Color.rgb(251, 191, 36));
        canvas.drawRoundRect(rect, 4f, 4f, fillPaint);

        canvas.restore();

        // 2. Right Control & Focused Track Info Panel
        float rxLeft = wheelCx + outerR + 24f;
        float rxRight = rightEdge;
        float rxW = rxRight - rxLeft;

        // Top-left of right pane: YouTube pill + Sync status + Playlist title
        rect.set(rxLeft, topY + 4f, rxLeft + 32f, topY + 32f);
        fillPaint.setColor(Color.rgb(220, 38, 38));
        canvas.drawRoundRect(rect, 9f, 9f, fillPaint);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(14f);
        canvas.drawText("▶", rect.centerX() + 1f, rect.centerY() + 5f, paint);

        String badgeTxt = connected ? ("● Sync " + itemCount + " bài") : "○ Lịch sử PC";
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setTextSize(12.5f);
        float bw = paint.measureText(badgeTxt) + 20f;
        float bx = rect.right + 10f;
        rect.set(bx, topY + 6f, Math.min(btnRefreshRect.left - 10f, bx + bw), topY + 30f);
        fillPaint.setColor(connected ? Color.argb(45, 34, 197, 94) : Color.argb(45, 245, 158, 11));
        canvas.drawRoundRect(rect, 12f, 12f, fillPaint);
        paint.setColor(connected ? Color.rgb(74, 222, 128) : Color.rgb(251, 191, 36));
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(badgeTxt, rect.centerX(), rect.centerY() + 4.5f, paint);

        // Playlist Name
        float listY = topY + btnH + 22f;
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.rgb(226, 232, 240));
        paint.setTextSize(15f);
        canvas.drawText(clipText(listTitle, paint, rxW), rxLeft, listY, paint);

        // Focused Track Card
        float cardTop = listY + 16f;
        float cardBottom = panelRect.bottom - 122f;
        rect.set(rxLeft, cardTop, rxRight, cardBottom);
        fillPaint.setColor(Color.rgb(29, 34, 46));
        canvas.drawRoundRect(rect, 18f, 18f, fillPaint);
        strokePaint.setStrokeWidth(1.5f);
        strokePaint.setColor(Color.argb(85, 245, 158, 11));
        canvas.drawRoundRect(rect, 18f, 18f, strokePaint);

        if (centerIdx >= 0 && centerIdx < itemCount) {
            boolean isCurPlaying = itemActive[centerIdx];
            float cPad = 18f;
            float cx1 = rect.left + cPad;
            float cxMaxW = rect.width() - cPad * 2f;
            float cy1 = rect.top + 28f;

            // Index & status tag
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setTextSize(13f);
            paint.setColor(isCurPlaying ? Color.rgb(74, 222, 128) : Color.rgb(252, 211, 77));
            String tag = isCurPlaying
                    ? ("● ĐANG PHÁT • BÀI " + (centerIdx + 1) + "/" + itemCount)
                    : ("BÀI " + (centerIdx + 1) + "/" + itemCount);
            if (itemDurations[centerIdx].length() > 0) {
                tag += " • " + itemDurations[centerIdx];
            }
            canvas.drawText(tag, cx1, cy1, paint);

            // Multi-line full title (up to 3 lines, breaking cleanly at word boundaries)
            paint.setColor(Color.WHITE);
            paint.setTextSize(20f);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            String remaining = itemTitles[centerIdx];
            float titleLineY = cy1 + 34f;
            for (int ln = 0; ln < 3 && remaining.length() > 0; ln++) {
                if (ln == 2) {
                    canvas.drawText(clipText(remaining, paint, cxMaxW), cx1, titleLineY, paint);
                    break;
                }
                int cut = wrapBreak(remaining, paint, cxMaxW);
                String chunk = remaining.substring(0, cut).trim();
                canvas.drawText(chunk, cx1, titleLineY, paint);
                remaining = remaining.substring(cut).trim();
                titleLineY += 27f;
            }

            // Channel
            if (itemChannels[centerIdx].length() > 0) {
                paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
                paint.setTextSize(14f);
                paint.setColor(Color.rgb(148, 163, 184));
                canvas.drawText(clipText("Kênh: " + itemChannels[centerIdx], paint, cxMaxW), cx1, rect.bottom - 76f, paint);
            }

            // Play Centered Track Button
            btnPlayFocusedRect.set(cx1, rect.bottom - 62f, rect.right - cPad, rect.bottom - 14f);
            fillPaint.setColor(dragMode == 5
                    ? Color.rgb(245, 158, 11)
                    : (isCurPlaying ? Color.rgb(34, 150, 95) : Color.rgb(217, 119, 6)));
            canvas.drawRoundRect(btnPlayFocusedRect, 14f, 14f, fillPaint);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setColor(Color.WHITE);
            paint.setTextSize(16f);
            canvas.drawText(isCurPlaying ? "▶ PHÁT LẠI BÀI NÀY" : "▶ PHÁT BÀI NÀY",
                    btnPlayFocusedRect.centerX(), btnPlayFocusedRect.centerY() + 5.5f, paint);
        }

        // Quick Step & Scrub Bar below preview card (for jumping deep into 30-50 track playlists)
        float barTop = cardBottom + 14f;
        float barH = 42f;
        float stepW = 54f;
        btnStepUpRect.set(rxLeft, barTop, rxLeft + stepW, barTop + barH);
        btnStepDownRect.set(rxRight - stepW, barTop, rxRight, barTop + barH);

        fillPaint.setColor(dragMode == 6 ? Color.rgb(55, 65, 85) : Color.rgb(34, 40, 54));
        canvas.drawRoundRect(btnStepUpRect, 12f, 12f, fillPaint);
        fillPaint.setColor(dragMode == 7 ? Color.rgb(55, 65, 85) : Color.rgb(34, 40, 54));
        canvas.drawRoundRect(btnStepDownRect, 12f, 12f, fillPaint);

        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.rgb(226, 232, 240));
        paint.setTextSize(16f);
        canvas.drawText("▲", btnStepUpRect.centerX(), btnStepUpRect.centerY() + 5.5f, paint);
        canvas.drawText("▼", btnStepDownRect.centerX(), btnStepDownRect.centerY() + 5.5f, paint);

        // Scrub bar track between ▲ and ▼
        scrubTrackRect.set(btnStepUpRect.right + 14f, barTop, btnStepDownRect.left - 14f, barTop + barH);
        float trackY = scrubTrackRect.centerY();
        rect.set(scrubTrackRect.left, trackY - 4f, scrubTrackRect.right, trackY + 4f);
        fillPaint.setColor(Color.rgb(42, 49, 66));
        canvas.drawRoundRect(rect, 4f, 4f, fillPaint);

        float ratio = itemCount > 1 ? Math.max(0f, Math.min(1f, scrollOffset / (itemCount - 1))) : 0f;
        float knobX = scrubTrackRect.left + ratio * scrubTrackRect.width();
        rect.set(scrubTrackRect.left, trackY - 4f, knobX, trackY + 4f);
        fillPaint.setColor(Color.rgb(245, 158, 11));
        canvas.drawRoundRect(rect, 4f, 4f, fillPaint);

        fillPaint.setColor(Color.WHITE);
        canvas.drawCircle(knobX, trackY, 11f, fillPaint);
        strokePaint.setStrokeWidth(3f);
        strokePaint.setColor(Color.rgb(217, 119, 6));
        canvas.drawCircle(knobX, trackY, 11f, strokePaint);

        // Status / auto-close hint at bottom right
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        paint.setTextSize(12.5f);
        paint.setColor(loading ? Color.rgb(56, 189, 248) : Color.rgb(148, 163, 184));
        String foot = statusBanner.length() > 0 ? statusBanner : "Tự đóng sau 30s không thao tác";
        canvas.drawText(clipText(foot, paint, rxW), rxLeft, panelRect.bottom - 24f, paint);
    }

    private void drawEmptyState(Canvas canvas, float topY, float btnH) {
        float innerLeft = panelRect.left + 22f;
        float innerRight = panelRect.right - 22f;

        rect.set(innerLeft, topY + 4f, innerLeft + 34f, topY + 34f);
        fillPaint.setColor(Color.rgb(220, 38, 38));
        canvas.drawRoundRect(rect, 9f, 9f, fillPaint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(15f);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("▶", rect.centerX() + 1f, rect.centerY() + 5f, paint);

        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(Color.WHITE);
        paint.setTextSize(19f);
        canvas.drawText("Danh sách phát YouTube", rect.right + 12f, topY + 25f, paint);

        float boxTop = topY + btnH + 20f;
        rect.set(innerLeft, boxTop, innerRight, panelRect.bottom - 22f);
        fillPaint.setColor(Color.rgb(29, 34, 44));
        canvas.drawRoundRect(rect, 18f, 18f, fillPaint);
        strokePaint.setStrokeWidth(1.5f);
        strokePaint.setColor(Color.argb(40, 255, 255, 255));
        canvas.drawRoundRect(rect, 18f, 18f, strokePaint);

        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setColor(Color.rgb(226, 232, 240));
        paint.setTextSize(18f);
        canvas.drawText(loading ? "Đang đồng bộ danh sách phát từ PC..." : "Chưa có danh sách phát YouTube",
                rect.centerX(), rect.centerY() - 24f, paint);

        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        paint.setColor(Color.rgb(148, 163, 184));
        paint.setTextSize(14f);
        canvas.drawText("1. Cài Tampermonkey/Violentmonkey trên Firefox + mở http://localhost:8765/rotiss_youtube_sync.user.js",
                rect.centerX(), rect.centerY() + 10f, paint);
        canvas.drawText("2. Mở video hoặc Playlist trên YouTube → xoay đĩa để chọn sâu tới 50 bài",
                rect.centerX(), rect.centerY() + 38f, paint);
    }

    private int wrapBreak(String txt, Paint p, float maxW) {
        int cut = p.breakText(txt, true, maxW, null);
        if (cut >= txt.length() || cut <= 0) return cut;
        if (txt.charAt(cut) == ' ') return cut;
        int space = txt.lastIndexOf(' ', cut - 1);
        if (space >= cut * 0.4f) return space;
        return cut;
    }

    private String clipText(String txt, Paint p, float maxW) {
        if (txt == null || txt.length() == 0) return "";
        if (p.measureText(txt) <= maxW) return txt;
        int n = p.breakText(txt, true, Math.max(10f, maxW - p.measureText("…")), null);
        return txt.substring(0, Math.max(0, n)).trim() + "…";
    }
}
