package com.rotiss.kiosk;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Lightweight 9-slice bitmap background: 4 corners stay fixed, edges/center stretch.
 * Used for the Liquid Glass 2 theme so each panel/button is a single pre-rendered PNG
 * (frosted translucency + gloss + rim baked in) drawn with a handful of bitmap blits —
 * no runtime blur, gradients or shadow passes.
 */
public class NineSliceDrawable extends Drawable {
    private final Bitmap bmp;
    private final int inset; // source corner size in px
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();
    private final Rect dst = new Rect();

    public NineSliceDrawable(Bitmap bmp, int inset) {
        this.bmp = bmp;
        this.inset = inset;
    }

    @Override
    public void draw(Canvas c) {
        if (bmp == null) return;
        Rect b = getBounds();
        int bw = b.width(), bh = b.height();
        if (bw <= 0 || bh <= 0) return;
        int sw = bmp.getWidth(), sh = bmp.getHeight();
        int cx = Math.min(inset, bw / 2);
        int cy = Math.min(inset, bh / 2);
        int[] sxs = {0, inset, sw - inset, sw};
        int[] sys = {0, inset, sh - inset, sh};
        int[] dxs = {b.left, b.left + cx, b.right - cx, b.right};
        int[] dys = {b.top, b.top + cy, b.bottom - cy, b.bottom};
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                src.set(sxs[col], sys[row], sxs[col + 1], sys[row + 1]);
                dst.set(dxs[col], dys[row], dxs[col + 1], dys[row + 1]);
                if (dst.width() <= 0 || dst.height() <= 0) continue;
                if (src.width() <= 0 || src.height() <= 0) continue;
                c.drawBitmap(bmp, src, dst, paint);
            }
        }
    }

    @Override public void setAlpha(int a) { paint.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
