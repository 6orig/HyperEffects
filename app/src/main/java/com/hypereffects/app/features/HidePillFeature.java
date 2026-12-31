package com.hypereffects.app.features;

import android.content.Context;
import com.hypereffects.app.core.Store;
import com.hypereffects.app.root.RootShell;
import com.hypereffects.app.root.Sys;

/**
 * Hides the gesture pill while keeping gestures. The setting name is ROM-specific,
 * so it is probed first and the option is disabled with a reason when absent.
 */
public final class HidePillFeature implements Feature {

    private static final String[][] CANDIDATES = {
            {"global", "hide_gesture_line"},
            {"secure", "hide_gesture_line"},
    };
    private static final String PREF_ON = "hide_pill_on";
    private static final String PREF_NS = "hide_pill.ns";
    private static final String PREF_KEY = "hide_pill.key";

    public static boolean isOn(Context c) {
        return Store.getBool(c, PREF_ON, false);
    }

    @Override
    public String id() {
        return "hide_pill";
    }

    @Override
    public String title() {
        return "Hide gesture pill";
    }

    @Override
    public String description() {
        return "Hides the gesture handle at the bottom while keeping gestures active. "
                + "Needs a ROM that exposes a setting for it; otherwise it is disabled.";
    }

    @Override
    public String probe(Context c) {
        if (!RootShell.hasRoot()) return ROOT_DENIED;
        for (String[] cand : CANDIDATES) {
            String list = RootShell.out("settings list " + cand[0]);
            for (String line : list.split("\n")) {
                if (line.trim().startsWith(cand[1] + "=")) {
                    Store.putStr(c, PREF_NS, cand[0]);
                    Store.putStr(c, PREF_KEY, cand[1]);
                    return null;
                }
            }
        }
        return "This ROM exposes no gesture-pill setting (checked global and secure hide_gesture_line). Nothing was changed.";
    }

    @Override
    public boolean isEnabled(Context c) {
        return isOn(c);
    }

    @Override
    public String set(Context c, boolean on) {
        if (!on) return restore(c);
        String ns = Store.getStr(c, PREF_NS, null);
        if (ns == null) {
            String reason = probe(c);
            if (reason != null) return reason;
            ns = Store.getStr(c, PREF_NS, null);
        }
        String key = Store.getStr(c, PREF_KEY, "hide_gesture_line");
        Sys.saveOriginal(c, ns, key);
        if (!Sys.put(ns, key, "1")) return "ROM rejected the gesture-pill setting.";
        Store.putBool(c, PREF_ON, true);
        return null;
    }

    @Override
    public String restore(Context c) {
        String ns = Store.getStr(c, PREF_NS, null);
        String key = Store.getStr(c, PREF_KEY, "hide_gesture_line");
        boolean ok = ns == null || Sys.restore(c, ns, key);
        Store.putBool(c, PREF_ON, false);
        return ok ? null : "Could not restore the gesture-pill setting; try again.";
    }
}
