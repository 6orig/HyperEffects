package com.hypereffects.app.features;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import com.hypereffects.app.core.Store;
import com.hypereffects.app.root.RootShell;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DPI changer via `wm density`. A change reverts after REVERT_SECONDS unless confirmed.
 * The revert is also scheduled with AlarmManager so it happens even if the UI process dies.
 */
public final class DpiFeature {

    public static final int REVERT_SECONDS = 15;
    public static final int MIN_DPI = 120;
    public static final int MAX_DPI = 960;

    private static final Pattern PHYS = Pattern.compile("Physical density: (\\d+)");
    private static final Pattern OVERRIDE = Pattern.compile("Override density: (\\d+)");
    private static final String PREF_PENDING = "dpi.pending";
    private static final String PREF_DEADLINE = "dpi.deadline";
    private static final String PREF_SAVED = "dpi.saved";
    private static final String PREF_ORIG_OVERRIDE = "dpi.orig_override";
    private static final int ALARM_REQ = 4711;

    private DpiFeature() {}

    public static String physicalDensity() {
        Matcher m = PHYS.matcher(RootShell.out("wm density"));
        return m.find() ? m.group(1) : null;
    }

    public static boolean isPending(Context c) {
        return Store.getBool(c, PREF_PENDING, false);
    }

    public static long deadline(Context c) {
        return Long.parseLong(Store.getStr(c, PREF_DEADLINE, "0"));
    }

    /** Applies a DPI and schedules the auto-revert. Returns null on success. */
    public static String apply(Context c, int dpi) {
        if (dpi < MIN_DPI || dpi > MAX_DPI) return "DPI must be between " + MIN_DPI + " and " + MAX_DPI + ".";
        if (!Store.getBool(c, PREF_SAVED, false)) {
            Matcher m = OVERRIDE.matcher(RootShell.out("wm density"));
            Store.putStr(c, PREF_ORIG_OVERRIDE, m.find() ? m.group(1) : "none");
            Store.putBool(c, PREF_SAVED, true);
        }
        if (!RootShell.run("wm density " + dpi).ok()) return "wm density failed on this device.";
        long at = System.currentTimeMillis() + REVERT_SECONDS * 1000L;
        Store.putStr(c, PREF_DEADLINE, String.valueOf(at));
        Store.putBool(c, PREF_PENDING, true);
        alarmManager(c).set(AlarmManager.RTC_WAKEUP, at, revertIntent(c));
        return null;
    }

    /** User kept the new DPI. */
    public static void confirm(Context c) {
        alarmManager(c).cancel(revertIntent(c));
        Store.putBool(c, PREF_PENDING, false);
    }

    /** Reverts only when a change is pending. Returns null on success. */
    public static String revert(Context c) {
        if (!isPending(c)) return null;
        RootShell.Result r = resetDensity(c);
        alarmManager(c).cancel(revertIntent(c));
        Store.putBool(c, PREF_PENDING, false);
        return r.ok() ? null : "Revert failed: run 'wm density reset' in a root shell.";
    }

    /** Restore defaults: put the original override back (or reset) and forget saved state. */
    public static String restoreDefault(Context c) {
        if (!Store.getBool(c, PREF_SAVED, false)) return null;
        RootShell.Result r = resetDensity(c);
        alarmManager(c).cancel(revertIntent(c));
        Store.remove(c, PREF_PENDING, PREF_DEADLINE, PREF_SAVED, PREF_ORIG_OVERRIDE);
        return r.ok() ? null : "DPI restore failed: run 'wm density reset' in a root shell.";
    }

    private static RootShell.Result resetDensity(Context c) {
        String ov = Store.getStr(c, PREF_ORIG_OVERRIDE, "none");
        return "none".equals(ov) ? RootShell.run("wm density reset") : RootShell.run("wm density " + ov);
    }

    private static AlarmManager alarmManager(Context c) {
        return (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
    }

    private static PendingIntent revertIntent(Context c) {
        Intent i = new Intent(c.getApplicationContext(), DpiRevertReceiver.class);
        return PendingIntent.getBroadcast(c.getApplicationContext(), ALARM_REQ, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
