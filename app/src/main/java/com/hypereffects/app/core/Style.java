package com.hypereffects.app.core;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;

/** Four theme palettes: Material You (default), Liquid Glass, One UI, HyperOS (MiuiX). */
public final class Style {

    public static final String[] KEYS = {"material", "glass", "oneui", "hyperos"};
    public static final String[] NAMES = {"Material You (default)", "Liquid Glass", "One UI", "HyperOS (MiuiX)"};

    public final String key;
    public final int bg, card, accent, text, sub, stroke;
    public final float radiusDp, density;
    public final boolean glass;

    private Style(String key, int bg, int card, int accent, int text, int sub, int stroke,
                  float radiusDp, boolean glass, float density) {
        this.key = key;
        this.bg = bg;
        this.card = card;
        this.accent = accent;
        this.text = text;
        this.sub = sub;
        this.stroke = stroke;
        this.radiusDp = radiusDp;
        this.glass = glass;
        this.density = density;
    }

    /** Saved choice, or the ROM-based default. */
    public static Style current(Context c) {
        String k = Store.getStr(c, "ui_style", null);
        if (k == null) k = Env.styleFamily();
        return of(c, k);
    }

    public static Style of(Context c, String key) {
        float d = c.getResources().getDisplayMetrics().density;
        switch (key) {
            case "glass":
                return new Style(key, 0xFFDCE6F2, 0x59FFFFFF, 0xFF2F6FD6, 0xFF1B2430, 0xFF4A5566,
                        0x99FFFFFF, 24f, true, d);
            case "oneui":
                return new Style(key, 0xFFF3F4F8, 0xFFFFFFFF, 0xFF3E6AE1, 0xFF14161A, 0xFF5E6470,
                        0, 28f, false, d);
            case "hyperos":
                return new Style(key, 0xFFF5F5F7, 0xFFFFFFFF, 0xFFFF6900, 0xFF1A1A1A, 0xFF6B6B6B,
                        0, 16f, false, d);
            default:
                return materialYou(c, d);
        }
    }

    private static Style materialYou(Context c, float d) {
        int accent = 0xFF6750A4, bg = 0xFFFEF7FF, card = 0xFFF3EDF7;
        if (Build.VERSION.SDK_INT >= 31) {
            accent = c.getColor(android.R.color.system_accent1_600);
            bg = c.getColor(android.R.color.system_neutral1_50);
            card = c.getColor(android.R.color.system_neutral1_100);
        }
        return new Style("material", bg, card, accent, 0xFF1C1B1F, 0xFF49454F, 0, 20f, false, d);
    }

    public GradientDrawable cardBg() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(card);
        g.setCornerRadius(px(radiusDp));
        if (glass) g.setStroke(px(1), stroke);
        return g;
    }

    public int px(float dp) {
        return Math.round(dp * density);
    }
}
