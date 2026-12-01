package com.rotiss.kiosk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.InputStream;

/**
 * Loads and caches the Liquid Glass 2 pre-rendered PNG assets once, and hands out
 * cheap NineSliceDrawable wrappers around the shared bitmaps.
 */
public class GlassAssets {
    public static final int PANEL_INSET = 64;   // matches gen_lg2.py panel inset
    public static final int BTN_INSET = 60;     // matches gen_lg2.py button inset

    private static Bitmap panel, btn, btnActive;
    private static boolean tried = false;

    public static synchronized void ensure(Context ctx) {
        if (tried) return;
        tried = true;
        panel = load(ctx, "lg2_panel.png");
        btn = load(ctx, "lg2_btn.png");
        btnActive = load(ctx, "lg2_btn_active.png");
    }

    private static Bitmap load(Context ctx, String name) {
        try {
            InputStream is = ctx.getAssets().open(name);
            Bitmap b = BitmapFactory.decodeStream(is);
            is.close();
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean available() {
        return panel != null;
    }

    public static NineSliceDrawable panel() {
        return panel != null ? new NineSliceDrawable(panel, PANEL_INSET) : null;
    }

    public static NineSliceDrawable button(boolean active) {
        Bitmap b = active ? btnActive : btn;
        return b != null ? new NineSliceDrawable(b, BTN_INSET) : null;
    }
}
