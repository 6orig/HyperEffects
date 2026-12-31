package com.hypereffects.app.features;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires at the 15 s deadline and reverts the DPI if it was not confirmed. */
public final class DpiRevertReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent intent) {
        if (!DpiFeature.isPending(c)) return;
        final Context app = c.getApplicationContext();
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                DpiFeature.revert(app);
            } finally {
                pr.finish();
            }
        }, "dpi-revert").start();
    }
}
