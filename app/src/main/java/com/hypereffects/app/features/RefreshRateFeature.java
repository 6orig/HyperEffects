package com.hypereffects.app.features;

import android.content.Context;
import com.hypereffects.app.core.Store;
import com.hypereffects.app.root.RootShell;
import com.hypereffects.app.root.Sys;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Global refresh rate plus per-app rates (applied by FocusWatcherService). Only rates the panel reports. */
public final class RefreshRateFeature implements Feature {

    static final int[] RATES = {60, 90, 120, 144};
    private static final String[] NS = {"system", "global"};
    private static final String[] KEYS = {"peak_refresh_rate", "min_refresh_rate"};
    private static final Pattern FPS = Pattern.compile("fps=([0-9]+(?:\\.[0-9]+)?)");
    private static final String PREF_ON = "refresh_on";
    private static final String PREF_SUPPORTED = "refresh.supported";
    private static final String PREF_RATE = "refresh.rate";
    private static final String PREF_APPS = "refresh.apps";

    public static boolean isOn(Context c) {
        return Store.getBool(c, PREF_ON, false);
    }

    @Override
    public String id() {
        return "refresh_rate";
    }

    @Override
    public String title() {
        return "Per-app refresh rate";
    }

    @Override
    public String description() {
        return "Sets the refresh rate globally and per app (60/90/120/144 Hz, only what this panel supports). "
                + "Per-app rates follow the focused app.";
    }

    @Override
    public String probe(Context c) {
        if (!RootShell.hasRoot()) return ROOT_DENIED;
        TreeSet<Integer> found = new TreeSet<>();
        Matcher m = FPS.matcher(RootShell.out("dumpsys display"));
        while (m.find()) {
            long r = Math.round(Double.parseDouble(m.group(1)));
            for (int s : RATES) if (r == s) found.add(s);
        }
        List<String> parts = new ArrayList<>();
        for (int s : found) parts.add(String.valueOf(s));
        Store.putStr(c, PREF_SUPPORTED, String.join(",", parts));
        if (found.isEmpty()) return "Could not read refresh modes from dumpsys display on this ROM.";
        if (found.size() < 2) return "Panel reports only " + found.first() + " Hz; nothing to switch.";
        return null;
    }

    @Override
    public boolean isEnabled(Context c) {
        return isOn(c);
    }

    @Override
    public String set(Context c, boolean on) {
        if (!on) return restore(c);
        if (!applyRate(c, currentRate(c))) return "ROM rejected the refresh-rate settings.";
        Store.putBool(c, PREF_ON, true);
        FocusWatcherService.ensure(c);
        return null;
    }

    @Override
    public String restore(Context c) {
        boolean ok = true;
        for (String ns : NS) for (String k : KEYS) ok &= Sys.restore(c, ns, k);
        Store.putBool(c, PREF_ON, false);
        return ok ? null : "Could not restore refresh-rate settings; try again.";
    }

    public static List<Integer> supported(Context c) {
        List<Integer> out = new ArrayList<>();
        for (String p : Store.getStr(c, PREF_SUPPORTED, "").split(",")) {
            if (!p.trim().isEmpty()) out.add(Integer.parseInt(p.trim()));
        }
        return out;
    }

    /** Stored global rate, or the highest supported rate. */
    public static int currentRate(Context c) {
        String s = Store.getStr(c, PREF_RATE, "");
        if (!s.isEmpty()) return Integer.parseInt(s);
        List<Integer> sup = supported(c);
        return sup.isEmpty() ? 60 : Collections.max(sup);
    }

    public static String setRate(Context c, int rate) {
        Store.putStr(c, PREF_RATE, String.valueOf(rate));
        if (!isOn(c)) return null;
        return applyRate(c, rate) ? null : "ROM rejected the refresh-rate settings.";
    }

    static boolean applyRate(Context c, int rate) {
        boolean ok = true;
        for (String ns : NS) {
            for (String k : KEYS) {
                Sys.saveOriginal(c, ns, k);
                ok &= Sys.put(ns, k, String.valueOf(rate));
            }
        }
        return ok;
    }

    /** Called by the watcher when the focused package changes. */
    static void applyFor(Context c, String pkg) {
        Integer r = apps(c).get(pkg);
        applyRate(c, r != null ? r : currentRate(c));
    }

    public static Map<String, Integer> apps(Context c) {
        Map<String, Integer> map = new LinkedHashMap<>();
        String s = Store.getStr(c, PREF_APPS, "");
        for (String entry : s.split(";")) {
            int eq = entry.indexOf('=');
            if (eq > 0) map.put(entry.substring(0, eq), Integer.parseInt(entry.substring(eq + 1)));
        }
        return map;
    }

    private static void saveApps(Context c, Map<String, Integer> map) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : map.entrySet()) parts.add(e.getKey() + "=" + e.getValue());
        Store.putStr(c, PREF_APPS, String.join(";", parts));
    }

    public static void addApp(Context c, String pkg, int rate) {
        Map<String, Integer> map = apps(c);
        map.put(pkg, rate);
        saveApps(c, map);
        if (isOn(c)) FocusWatcherService.ensure(c);
    }

    public static void removeApp(Context c, String pkg) {
        Map<String, Integer> map = apps(c);
        map.remove(pkg);
        saveApps(c, map);
        if (isOn(c)) applyRate(c, currentRate(c));
    }

    public static void clearApps(Context c) {
        Store.remove(c, PREF_APPS);
    }
}
