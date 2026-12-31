package com.hypereffects.app.features;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.IBinder;
import com.hypereffects.app.root.RootShell;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Follows the focused package (root `dumpsys window`, every 2 s) to:
 *  - apply per-app refresh rates, and
 *  - re-apply gesture navigation when the home launcher gets focus (launcher change / reboot).
 * Runs only while one of those features needs it.
 */
public final class FocusWatcherService extends Service {

    private static final String CHANNEL = "focus_watcher";
    private static final Pattern FOCUS = Pattern.compile("\\s([A-Za-z][\\w.]*)/");
    private static volatile boolean running = false;

    public static boolean needed(Context c) {
        boolean gesture = GestureNavFeature.isOn(c);
        boolean refresh = RefreshRateFeature.isOn(c) && !RefreshRateFeature.apps(c).isEmpty();
        return gesture || refresh;
    }

    public static void ensure(Context c) {
        if (!needed(c)) return;
        Intent i = new Intent(c.getApplicationContext(), FocusWatcherService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.getApplicationContext().startForegroundService(i);
            else c.getApplicationContext().startService(i);
        } catch (IllegalStateException ignored) {
            // Background start not allowed right now; the next UI action will retry.
        }
    }

    public static String homePackage(Context c) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo ri = c.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return ri == null ? null : ri.activityInfo.packageName;
    }

    static String focusedPackage() {
        Matcher m = FOCUS.matcher(RootShell.out("dumpsys window | grep -m1 mCurrentFocus"));
        return m.find() ? m.group(1) : null;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "HyperEffects background",
                NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_manage)
                .setContentTitle("HyperEffects is applying system tweaks")
                .setOngoing(true)
                .build();
        startForeground(1, n);
        if (!running) {
            running = true;
            new Thread(this::loop, "focus-watcher").start();
        }
        return START_STICKY;
    }

    private void loop() {
        final Context app = getApplicationContext();
        String lastPkg = null;
        try {
            while (needed(app)) {
                if (RootShell.hasRoot()) {
                    String pkg = focusedPackage();
                    if (pkg != null && !pkg.equals(lastPkg)) {
                        lastPkg = pkg;
                        if (GestureNavFeature.isOn(app) && pkg.equals(homePackage(app))) {
                            GestureNavFeature.reapply(app);
                        }
                        if (RefreshRateFeature.isOn(app)) RefreshRateFeature.applyFor(app, pkg);
                    }
                }
                Thread.sleep(2000);
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } finally {
            running = false;
            stopForeground(true);
            stopSelf();
        }
    }
}
