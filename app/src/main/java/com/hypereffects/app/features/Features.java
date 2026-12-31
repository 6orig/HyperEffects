package com.hypereffects.app.features;

import android.content.Context;
import java.util.Arrays;
import java.util.List;

/** Registry of the four toggle features plus DPI. */
public final class Features {

    private Features() {}

    public static List<Feature> toggles() {
        return Arrays.asList(new GestureNavFeature(), new HidePillFeature(),
                new RefreshRateFeature(), new AnimationFeature());
    }

    public static Feature byId(String id) {
        for (Feature f : toggles()) if (f.id().equals(id)) return f;
        throw new IllegalArgumentException("Unknown feature " + id);
    }

    /** Re-applies every enabled feature (boot / app updated). */
    public static void reapplyOnBoot(Context c) {
        for (Feature f : toggles()) {
            if (f.isEnabled(c)) f.set(c, true);
        }
        FocusWatcherService.ensure(c);
    }

    /** Restore defaults: all toggles, per-app rates and the DPI change. Returns null or the errors. */
    public static String restoreAll(Context c) {
        StringBuilder errs = new StringBuilder();
        for (Feature f : toggles()) {
            String e = f.restore(c);
            if (e != null) errs.append(e).append('\n');
        }
        RefreshRateFeature.clearApps(c);
        String d = DpiFeature.restoreDefault(c);
        if (d != null) errs.append(d).append('\n');
        return errs.length() == 0 ? null : errs.toString().trim();
    }
}
