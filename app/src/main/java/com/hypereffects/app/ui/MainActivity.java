package com.hypereffects.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.hypereffects.app.core.Env;
import com.hypereffects.app.core.Store;
import com.hypereffects.app.core.Style;
import com.hypereffects.app.features.AnimationFeature;
import com.hypereffects.app.features.DpiFeature;
import com.hypereffects.app.features.Feature;
import com.hypereffects.app.features.Features;
import com.hypereffects.app.features.RefreshRateFeature;
import com.hypereffects.app.root.RootShell;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Single screen: header, System Tweaks section, DPI changer, restore defaults. */
public final class MainActivity extends Activity {

    private static final int RED = 0xFFB3261E;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Context app;
    private Style st;
    private boolean rootOk;
    private final Map<String, String> reasons = new HashMap<>();
    private String physDpi;
    private AlertDialog dpiDlg;
    private Runnable dpiTick;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = getApplicationContext();
        st = Style.current(app);
        TextView placeholder = new TextView(this);
        placeholder.setText("Checking root…");
        placeholder.setPadding(48, 48, 48, 48);
        setContentView(placeholder);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    /** Re-checks root and probes every feature off the main thread, then redraws. */
    private void refresh() {
        new Thread(() -> {
            RootShell.resetCache();
            boolean r = RootShell.hasRoot();
            Map<String, String> rs = new HashMap<>();
            String dpi = null;
            if (r) {
                for (Feature f : Features.toggles()) {
                    String e = f.probe(app);
                    if (e != null) rs.put(f.id(), e);
                }
                dpi = DpiFeature.physicalDensity();
            }
            final String dpiFinal = dpi;
            ui.post(() -> {
                rootOk = r;
                reasons.clear();
                reasons.putAll(rs);
                physDpi = dpiFinal;
                render();
            });
        }, "ui-refresh").start();
    }

    private void render() {
        st = Style.current(app);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(st.bg);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = st.px(16);
        col.setPadding(pad, pad, pad, pad);
        sv.addView(col);

        col.addView(text("HyperEffects", 26, st.text, true));
        col.addView(text(Env.rom() + " · " + Env.androidVersion(), 14, st.sub, false));
        col.addView(themeRow());
        col.addView(text(rootOk ? "Root: granted" : Feature.ROOT_DENIED, 14, rootOk ? st.accent : RED, true));

        LinearLayout sec = card();
        sec.addView(text("System Tweaks", 20, st.text, true));
        if (!rootOk) {
            sec.addView(text("Section disabled: root (su) is required. Grant root, then reopen the app.", 14, RED, false));
        }
        for (Feature f : Features.toggles()) featureRow(sec, f);
        col.addView(sec);

        LinearLayout dpiCard = card();
        dpiCard.addView(text("DPI changer", 20, st.text, true));
        dpiCard.addView(text("Applies wm density. Reverts after 15 s unless you confirm.", 13, st.sub, false));
        String dpiReason = !rootOk ? Feature.ROOT_DENIED
                : (physDpi == null ? "Could not read density (wm density)." : null);
        if (dpiReason != null) {
            dpiCard.addView(text("Unavailable: " + dpiReason, 13, RED, false));
        } else {
            dpiCard.addView(text("Current: " + physDpi + " dpi", 14, st.text, false));
        }
        EditText dpiIn = edit("New DPI (120–960)", true);
        if (physDpi != null) dpiIn.setText(physDpi);
        dpiCard.addView(dpiIn);
        Button applyDpi = button("Apply with 15 s revert", v -> applyDpi(dpiIn.getText().toString().trim()));
        applyDpi.setEnabled(dpiReason == null);
        dpiCard.addView(applyDpi);
        col.addView(dpiCard);

        LinearLayout reset = card();
        reset.addView(text("Restore defaults", 20, st.text, true));
        reset.addView(text("Puts back every value HyperEffects changed, clears per-app rates and reverts DPI.", 13, st.sub, false));
        Button restore = button("Restore defaults", v -> confirmRestore());
        restore.setEnabled(rootOk);
        reset.addView(restore);
        col.addView(reset);

        setContentView(sv);
    }

    private void featureRow(LinearLayout card, Feature f) {
        String reason = rootOk ? reasons.get(f.id()) : Feature.ROOT_DENIED;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0, st.px(8), 0, st.px(8));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(text(f.title(), 17, st.text, true));
        texts.addView(text(f.description(), 13, st.sub, false));
        if (reason != null) texts.addView(text("Unavailable: " + reason, 13, RED, false));
        row.addView(texts);

        Switch sw = new Switch(this);
        sw.setChecked(f.isEnabled(app));
        sw.setEnabled(reason == null);
        sw.setOnClickListener(v -> act(f, sw.isChecked()));
        row.addView(sw);
        card.addView(row);

        if (reason == null) {
            if (f.id().equals("refresh_rate")) refreshExtras(card);
            if (f.id().equals("animation")) animationExtras(card);
        }
    }

    private void refreshExtras(LinearLayout card) {
        List<Integer> sup = RefreshRateFeature.supported(app);
        if (sup.isEmpty()) return;
        List<String> labels = new ArrayList<>();
        for (int r : sup) labels.add(r + " Hz");

        card.addView(text("Global rate", 14, st.sub, true));
        Spinner global = spinner(labels);
        global.setSelection(Math.max(0, sup.indexOf(RefreshRateFeature.currentRate(app))), false);
        global.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                int rate = sup.get(pos);
                if (rate == RefreshRateFeature.currentRate(app)) return;
                bg(() -> {
                    String err = RefreshRateFeature.setRate(app, rate);
                    ui.post(() -> {
                        if (err != null) toast(err);
                        refresh();
                    });
                });
            }

            @Override
            public void onNothingSelected(AdapterView<?> p) {
            }
        });
        card.addView(global);

        card.addView(text("Per-app rates (applied while the app is focused)", 14, st.sub, true));
        EditText pkg = edit("Package name, e.g. com.example.game", false);
        Spinner appRate = spinner(labels);
        card.addView(pkg);
        card.addView(appRate);
        card.addView(button("Add app rate", v -> {
            String name = pkg.getText().toString().trim();
            if (!name.matches("[A-Za-z][\\w]*(\\.[A-Za-z_][\\w]*)+")) {
                toast("Enter a valid package name");
                return;
            }
            RefreshRateFeature.addApp(app, name, sup.get(appRate.getSelectedItemPosition()));
            refresh();
        }));
        for (Map.Entry<String, Integer> e : RefreshRateFeature.apps(app).entrySet()) {
            String key = e.getKey();
            card.addView(text(key + " → " + e.getValue() + " Hz", 14, st.text, false));
            card.addView(button("Remove " + key, v -> bg(() -> {
                RefreshRateFeature.removeApp(app, key);
                ui.post(this::refresh);
            })));
        }
    }

    private void animationExtras(LinearLayout card) {
        card.addView(text("Scale", 14, st.sub, true));
        List<String> values = Arrays.asList(AnimationFeature.VALUES);
        Spinner sp = spinner(Arrays.asList(AnimationFeature.LABELS));
        sp.setSelection(Math.max(0, values.indexOf(AnimationFeature.scale(app))), false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                String value = AnimationFeature.VALUES[pos];
                if (value.equals(AnimationFeature.scale(app))) return;
                bg(() -> {
                    String err = AnimationFeature.setScale(app, value);
                    ui.post(() -> {
                        if (err != null) toast(err);
                        refresh();
                    });
                });
            }

            @Override
            public void onNothingSelected(AdapterView<?> p) {
            }
        });
        card.addView(sp);
    }

    private View themeRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, st.px(8), 0, 0);
        row.addView(text("Theme", 14, st.sub, true));
        Spinner sp = spinner(Arrays.asList(Style.NAMES));
        List<String> keys = Arrays.asList(Style.KEYS);
        String current = Style.current(app).key;
        sp.setSelection(Math.max(0, keys.indexOf(current)), false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                String key = Style.KEYS[pos];
                if (key.equals(Style.current(app).key)) return;
                Store.putStr(app, "ui_style", key);
                recreate();
            }

            @Override
            public void onNothingSelected(AdapterView<?> p) {
            }
        });
        row.addView(sp);
        return row;
    }

    private void act(Feature f, boolean on) {
        bg(() -> {
            String err = f.set(app, on);
            ui.post(() -> {
                toast(err != null ? err : f.title() + (on ? " enabled" : " disabled"));
                refresh();
            });
        });
    }

    private void applyDpi(String s) {
        final int v;
        try {
            v = Integer.parseInt(s);
        } catch (NumberFormatException e) {
            toast("Enter a number between " + DpiFeature.MIN_DPI + " and " + DpiFeature.MAX_DPI);
            return;
        }
        bg(() -> {
            String err = DpiFeature.apply(app, v);
            ui.post(() -> {
                if (err != null) toast(err);
                else showDpiDialog(v);
            });
        });
    }

    /** Countdown dialog. Keep = confirm. Timeout or Revert = put the old DPI back. */
    private void showDpiDialog(int dpi) {
        if (dpiDlg != null) dpiDlg.dismiss();
        stopTick();
        final long deadline = DpiFeature.deadline(app);
        dpiDlg = new AlertDialog.Builder(this)
                .setTitle("Keep " + dpi + " dpi?")
                .setMessage("Reverts automatically in " + DpiFeature.REVERT_SECONDS + " s unless you confirm.")
                .setCancelable(false)
                .setPositiveButton("Keep", (d, w) -> {
                    stopTick();
                    bg(() -> {
                        DpiFeature.confirm(app);
                        ui.post(() -> {
                            toast("DPI kept at " + dpi);
                            refresh();
                        });
                    });
                })
                .setNegativeButton("Revert now", (d, w) -> {
                    stopTick();
                    bg(() -> {
                        String err = DpiFeature.revert(app);
                        ui.post(() -> {
                            toast(err != null ? err : "DPI reverted");
                            refresh();
                        });
                    });
                })
                .show();
        dpiTick = new Runnable() {
            @Override
            public void run() {
                if (dpiDlg == null || !dpiDlg.isShowing()) return;
                long left = (deadline - System.currentTimeMillis() + 999) / 1000;
                if (left <= 0) {
                    dpiDlg.dismiss();
                    bg(() -> {
                        DpiFeature.revert(app);
                        ui.post(() -> {
                            toast("DPI not confirmed, reverted");
                            refresh();
                        });
                    });
                    return;
                }
                dpiDlg.setMessage("Reverts automatically in " + left + " s unless you confirm.");
                ui.postDelayed(this, 1000);
            }
        };
        ui.post(dpiTick);
    }

    private void stopTick() {
        if (dpiTick != null) ui.removeCallbacks(dpiTick);
    }

    private void confirmRestore() {
        new AlertDialog.Builder(this)
                .setTitle("Restore defaults?")
                .setMessage("Puts back every value HyperEffects changed, clears per-app rates and reverts DPI.")
                .setPositiveButton("Restore", (d, w) -> bg(() -> {
                    String err = Features.restoreAll(app);
                    ui.post(() -> {
                        toast(err == null ? "Defaults restored" : err);
                        refresh();
                    });
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- small view helpers ----

    private void bg(Runnable r) {
        new Thread(r, "ui-action").start();
    }

    private void toast(String msg) {
        Toast.makeText(app, msg, Toast.LENGTH_LONG).show();
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(st.cardBg());
        int p = st.px(14);
        c.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, st.px(12), 0, 0);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, st.px(4), 0, st.px(4));
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private EditText edit(String hint, boolean number) {
        EditText e = new EditText(this);
        e.setHint(hint);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        else e.setInputType(InputType.TYPE_CLASS_TEXT);
        return e;
    }

    private Spinner spinner(List<String> items) {
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        return sp;
    }
}
