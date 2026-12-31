package com.hypereffects.app.core;

import android.content.Context;
import android.content.SharedPreferences;

/** Thin SharedPreferences wrapper. Holds feature state and saved originals. */
public final class Store {

    private static final String PREFS = "hypereffects";

    private Store() {}

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean has(Context c, String k) {
        return p(c).contains(k);
    }

    public static String getStr(Context c, String k, String def) {
        return p(c).getString(k, def);
    }

    public static void putStr(Context c, String k, String v) {
        p(c).edit().putString(k, v).apply();
    }

    public static boolean getBool(Context c, String k, boolean def) {
        return p(c).getBoolean(k, def);
    }

    public static void putBool(Context c, String k, boolean v) {
        p(c).edit().putBoolean(k, v).apply();
    }

    public static void remove(Context c, String... keys) {
        SharedPreferences.Editor e = p(c).edit();
        for (String k : keys) e.remove(k);
        e.apply();
    }
}
