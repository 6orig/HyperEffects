package com.hypereffects.app.root;

import android.content.Context;
import com.hypereffects.app.core.Store;

/** `settings` helpers that save the original value before the first change and restore it later. */
public final class Sys {

    public static final String NULL = "null";

    private Sys() {}

    public static String get(String ns, String key) {
        String v = RootShell.out("settings get " + ns + " " + key);
        return v.isEmpty() ? NULL : v;
    }

    /** Writes a value (or deletes it when value is "null") and verifies it. */
    public static boolean put(String ns, String key, String value) {
        boolean del = NULL.equals(value);
        String cmd = del ? "settings delete " + ns + " " + key : "settings put " + ns + " " + key + " " + value;
        if (!RootShell.run(cmd).ok()) return false;
        String now = get(ns, key);
        return del ? NULL.equals(now) : value.equals(now);
    }

    public static void saveOriginal(Context c, String ns, String key) {
        String k = origKey(ns, key);
        if (!Store.has(c, k)) Store.putStr(c, k, get(ns, key));
    }

    /** Restores the saved original. Returns true when there was nothing to restore or the write worked. */
    public static boolean restore(Context c, String ns, String key) {
        String k = origKey(ns, key);
        if (!Store.has(c, k)) return true;
        boolean ok = put(ns, key, Store.getStr(c, k, NULL));
        if (ok) Store.remove(c, k);
        return ok;
    }

    private static String origKey(String ns, String key) {
        return "orig." + ns + "." + key;
    }
}
