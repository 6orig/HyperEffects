package com.hypereffects.app.features;

import android.content.Context;

/** One System Tweaks toggle. probe/set/restore run off the main thread. */
public interface Feature {

    String ROOT_DENIED = "Root (su) access denied. Grant root to HyperEffects in Magisk/KernelSU, then reopen the app.";

    String id();

    String title();

    String description();

    /** null when supported, otherwise the reason the option is disabled. */
    String probe(Context c);

    boolean isEnabled(Context c);

    /** Saves originals before the first change. Returns null on success, else an error. */
    String set(Context c, boolean on);

    /** Puts back the saved originals. Returns null on success, else an error. */
    String restore(Context c);
}
