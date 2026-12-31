package com.hypereffects.app.boot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import com.hypereffects.app.features.FocusWatcherService;
import com.hypereffects.app.features.Features;
import com.hypereffects.app.features.GestureNavFeature;
import com.hypereffects.app.root.RootShell;

/** Re-applies enabled tweaks after boot / app update, and gesture nav when the launcher is replaced. */
public final class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        final Context app = c.getApplicationContext();
        boolean boot = action.equals(Intent.ACTION_BOOT_COMPLETED)
                || action.equals(Intent.ACTION_MY_PACKAGE_REPLACED);
        boolean launcherEvent = (action.equals(Intent.ACTION_PACKAGE_REPLACED)
                || action.equals(Intent.ACTION_PACKAGE_ADDED)) && isHomePackage(app, intent);
        if (!boot && !launcherEvent) return;

        final PendingResult pr = goAsync();
        final boolean full = boot;
        new Thread(() -> {
            try {
                if (!RootShell.hasRoot()) return;
                if (full) Features.reapplyOnBoot(app);
                else GestureNavFeature.reapply(app);
                FocusWatcherService.ensure(app);
            } finally {
                pr.finish();
            }
        }, "tweaks-reapply").start();
    }

    private static boolean isHomePackage(Context c, Intent intent) {
        if (intent.getData() == null) return false;
        String pkg = intent.getData().getSchemeSpecificPart();
        return pkg != null && pkg.equals(FocusWatcherService.homePackage(c));
    }
}
