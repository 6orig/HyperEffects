package com.hypereffects.app.core;

import android.os.Build;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Locale;

/** ROM and Android version detection. Uses getprop (no root needed). */
public final class Env {

    private static String romCache;

    private Env() {}

    public static int sdk() {
        return Build.VERSION.SDK_INT;
    }

    public static String androidVersion() {
        return "Android " + Build.VERSION.RELEASE + " (API " + sdk() + ")";
    }

    public static synchronized String rom() {
        if (romCache != null) return romCache;
        String hyper = prop("ro.mi.os.version.name");
        String miui = prop("ro.miui.ui.version.name");
        String oneui = prop("ro.build.version.oneui");
        if (!hyper.isEmpty()) romCache = "HyperOS " + hyper;
        else if (!miui.isEmpty()) romCache = "MIUI " + miui;
        else if (!oneui.isEmpty()) romCache = "One UI";
        else romCache = "Android (" + Build.MANUFACTURER + ")";
        return romCache;
    }

    /** Style family used as the default theme. Build fields only, no shell. */
    public static String styleFamily() {
        String m = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase(Locale.ROOT);
        if (m.equals("xiaomi") || m.equals("redmi") || m.equals("poco")) return "hyperos";
        if (m.equals("samsung")) return "oneui";
        return "material";
    }

    static String prop(String key) {
        try {
            Process p = new ProcessBuilder("getprop", key).redirectErrorStream(true).start();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line = br.readLine();
                p.waitFor();
                return line == null ? "" : line.trim();
            }
        } catch (Exception e) {
            return "";
        }
    }
}
