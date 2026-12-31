package com.hypereffects.app.features;

import android.content.Context;
import com.hypereffects.app.core.Store;
import com.hypereffects.app.root.RootShell;
import com.hypereffects.app.root.Sys;

/** Window, transition and animator duration scales (global settings). Originals are restored when off. */
public final class AnimationFeature implements Feature {

    private static final String NS = "global";
    private static final String[] KEYS = {"window_animation_scale", "transition_animation_scale", "animator_duration_scale"};
    public static final String[] VALUES = {"0", "0.5", "1.0", "1.5", "2.0"};
    public static final String[] LABELS = {"Off (0x)", "Faster (0.5x)", "Default (1x)", "Slower (1.5x)", "Slowest (2x)"};
    private static final String PREF_ON = "anim_on";
    private static final String PREF_SCALE = "anim.scale";

    public static boolean isOn(Context c) {
        return Store.getBool(c, PREF_ON, false);
    }

    public static String scale(Context c) {
        return Store.getStr(c, PREF_SCALE, "1.0");
    }

    /** Stores the chosen scale and applies it immediately when the feature is on. */
    public static String setScale(Context c, String value) {
        Store.putStr(c, PREF_SCALE, value);
        if (!isOn(c)) return null;
        return apply(c, value) ? null : "ROM rejected the animation scale.";
    }

    @Override
    public String id() {
        return "animation";
    }

    @Override
    public String title() {
        return "Animation speed";
    }

    @Override
    public String description() {
        return "Controls window, transition and animator scales. 0x turns animations off; 2x is slowest.";
    }

    @Override
    public String probe(Context c) {
        if (!RootShell.hasRoot()) return ROOT_DENIED;
        return null;
    }

    @Override
    public boolean isEnabled(Context c) {
        return isOn(c);
    }

    @Override
    public String set(Context c, boolean on) {
        if (!on) return restore(c);
        if (!apply(c, scale(c))) return "ROM rejected the animation scale.";
        Store.putBool(c, PREF_ON, true);
        return null;
    }

    @Override
    public String restore(Context c) {
        boolean ok = true;
        for (String k : KEYS) ok &= Sys.restore(c, NS, k);
        Store.putBool(c, PREF_ON, false);
        return ok ? null : "Could not restore animation scales; try again.";
    }

    private static boolean apply(Context c, String value) {
        boolean ok = true;
        for (String k : KEYS) {
            Sys.saveOriginal(c, NS, k);
            ok &= Sys.put(NS, k, value);
        }
        return ok;
    }
}
