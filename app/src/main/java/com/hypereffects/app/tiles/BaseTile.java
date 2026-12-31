package com.hypereffects.app.tiles;

import android.content.Context;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;
import com.hypereffects.app.core.Store;
import com.hypereffects.app.features.Feature;
import com.hypereffects.app.features.Features;
import com.hypereffects.app.root.RootShell;

/** Quick Settings tile that toggles one feature. Root is required for every change. */
public abstract class BaseTile extends TileService {

    private final Handler ui = new Handler(Looper.getMainLooper());

    protected abstract String featureId();

    @Override
    public void onStartListening() {
        refreshTile();
    }

    @Override
    public void onClick() {
        final Context app = getApplicationContext();
        final Feature f = Features.byId(featureId());
        new Thread(() -> {
            RootShell.resetCache();
            if (!RootShell.hasRoot()) {
                toast(Feature.ROOT_DENIED);
                ui.post(this::refreshTile);
                return;
            }
            boolean on = !f.isEnabled(app);
            String err = f.set(app, on);
            toast(err != null ? err : f.title() + (on ? " on" : " off"));
            ui.post(this::refreshTile);
        }, "tile-" + featureId()).start();
    }

    private void refreshTile() {
        Tile t = getQsTile();
        if (t == null) return;
        Feature f = Features.byId(featureId());
        t.setLabel(f.title());
        t.setState(f.isEnabled(this) ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.updateTile();
    }

    private void toast(String msg) {
        ui.post(() -> Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_LONG).show());
    }
}
