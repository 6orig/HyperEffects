package com.hypereffects.app.features;

import android.content.Context;
import com.hypereffects.app.core.Env;
import com.hypereffects.app.core.Store;
import com.hypereffects.app.root.RootShell;
import com.hypereffects.app.root.Sys;

/**
 * Forces the gesture nav bar for third-party launchers (HyperOS/MIUI included).
 * Back and Recents stay gesture-based. Re-applied on boot and on launcher change.
 */
public final class GestureNavFeature implements Feature {

    private static final String NS = "global";
    private static final String KEY = "force_fsg_nav_bar";
    private static final String PREF_ON = "gesture_nav_on";
    private static final String OV_SAVED = "gesture_ov.saved";
    private static final String OV_PKG = "gesture_ov.pkg";
    private static final String OV_WAS_ON = "gesture_ov.was_on";

    public static boolean isOn(Context c) {
        return Store.getBool(c, PREF_ON, false);
    }

    /** Re-applies the flag after reboot or launcher change, if the feature is on. */
    public static void reapply(Context c) {
        if (isOn(c)) new GestureNavFeature().set(c, true);
    }

    @Override
    public String id() {
        return "gesture_nav";
    }

    @Override
    public String title() {
        return "Force gesture navigation";
    }

    @Override
    public String description() {
        return "Forces the gesture nav bar for third-party launchers, incl. HyperOS/MIUI. "
                + "Back and Recents stay gesture-based. Re-applied after reboot and launcher change.";
    }

    @Override
    public String probe(Context c) {
        if (Env.sdk() < 29) return "Needs Android 10 (API 29) or newer.";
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
        Sys.saveOriginal(c, NS, KEY);
        if (!Sys.put(NS, KEY, "1")) return "ROM rejected: settings put global force_fsg_nav_bar 1";
        applyOverlay(c);
        Store.putBool(c, PREF_ON, true);
        FocusWatcherService.ensure(c);
        return null;
    }

    @Override
    public String restore(Context c) {
        boolean ok = Sys.restore(c, NS, KEY);
        restoreOverlay(c);
        Store.putBool(c, PREF_ON, false);
        return ok ? null : "Could not restore force_fsg_nav_bar; try again.";
    }

    /** Best-effort: enables the gestural navbar RRO when this ROM ships one. */
    private static void applyOverlay(Context c) {
        String line = findGesturalOverlay();
        if (line == null) return;
        boolean wasOn = line.startsWith("[x]");
        String pkg = line.substring(3).trim();
        if (!Store.getBool(c, OV_SAVED, false)) {
            Store.putBool(c, OV_WAS_ON, wasOn);
            Store.putStr(c, OV_PKG, pkg);
            Store.putBool(c, OV_SAVED, true);
        }
        RootShell.run("cmd overlay enable --user 0 " + pkg);
    }

    private static void restoreOverlay(Context c) {
        if (!Store.getBool(c, OV_SAVED, false)) return;
        String pkg = Store.getStr(c, OV_PKG, "");
        boolean wasOn = Store.getBool(c, OV_WAS_ON, false);
        if (!pkg.isEmpty()) RootShell.run("cmd overlay " + (wasOn ? "enable" : "disable") + " --user 0 " + pkg);
        Store.remove(c, OV_SAVED, OV_PKG, OV_WAS_ON);
    }

    /** Returns the `cmd overlay list` line for the gestural navbar overlay, or null. */
    static String findGesturalOverlay() {
        for (String raw : RootShell.out("cmd overlay list").split("\n")) {
            String line = raw.trim();
            String l = line.toLowerCase(java.util.Locale.ROOT);
            if (l.contains("navbar") && l.contains("gestur") && line.length() > 4) return line;
        }
        return null;
    }
}
