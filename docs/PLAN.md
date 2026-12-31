# HyperEffects – System Tweaks plan

## Scope
A "System Tweaks" section with six features. Every system change goes through `su`. No Shizuku or ADB fallback.

| # | Feature | Mechanism (all root, no system partition writes) |
|---|---------|---------------------------------------------------|
| 1 | Force gesture navigation (incl. HyperOS/MIUI) | `settings put global force_fsg_nav_bar 1` + enable gestural navbar RRO overlay if present (`cmd overlay`). Re-applied on boot, on launcher change (package event or focus change to the home app). |
| 2 | Hide gesture pill | Writes ROM-specific `hide_gesture_line` setting. Probed first; if the ROM has no such key the switch is disabled with a reason. |
| 3 | Per-app refresh rate (60/90/120/144, only supported) | Rates parsed from `dumpsys display`. Global `peak/min_refresh_rate`; per-app rates applied by a watcher that follows the focused package. |
| 4 | Animation speed | `window_animation_scale`, `transition_animation_scale`, `animator_duration_scale` (global). |
| 5 | DPI changer | `wm density N`; auto-reverts after 15 s unless confirmed. Revert is done by a `AlarmManager` broadcast too, so it still happens if the UI process dies. |
| 6 | Quick Settings tiles | One `TileService` per feature 1–4, each toggling its feature. |

## Rules implemented
- Root only (`su -c`). If root is denied, the whole section is disabled and a message is shown. Root is re-checked on every resume, so granting it later works.
- Originals are saved to app storage before the first change (`orig.<ns>.<key>`). "Restore defaults" puts them back and clears per-app rates.
- ROM and Android version are detected (`getprop` for HyperOS/MIUI/One UI, `Build` for the rest). Unsupported options show a reason and stay disabled.
- Themes: Material You (default, uses system accent on Android 12+), Liquid Glass, One UI, HyperOS (MiuiX). Auto-picked from manufacturer, user-changeable.

## Files
- `app/src/main/AndroidManifest.xml` – components, permissions, tile services
- `app/src/main/res/values/` – theme, strings
- `app/src/main/java/com/hypereffects/app/root/RootShell.java` – `su` runner, root check
- `root/Sys.java` – `settings get/put/delete` helpers with save/restore of originals
- `core/Env.java` – ROM / Android detection
- `core/Store.java` – SharedPreferences wrapper
- `core/Style.java` – four theme palettes
- `features/Feature.java` – feature interface
- `features/GestureNavFeature.java`, `HidePillFeature.java`, `RefreshRateFeature.java`, `AnimationFeature.java`, `DpiFeature.java`, `DpiRevertReceiver.java`, `FocusWatcherService.java`, `Features.java`
- `tiles/BaseTile.java` + 4 tile services
- `boot/BootReceiver.java` – re-apply after boot / package replace
- `ui/MainActivity.java` – the UI
- `scripts/build_apk.sh` – Gradle-free build (aapt2 → javac → d8 → zipalign → apksigner)

## Known limits (be honest with testers)
- Hide-pill key is ROM-specific. Many ROMs will show it as unsupported.
- Per-app refresh rate uses root polling of `dumpsys window` every 2 s while per-app rules exist. That costs some battery.
- `force_fsg_nav_bar` alone is not enough on every HyperOS build; the overlay step is best-effort.
- Nothing here was run on a real phone. Test on a rooted device with a rollback plan (see README).

## How to test (summary)
1. Build the APK (`scripts/build_apk.sh`) and install it.
2. Grant root when Magisk/KernelSU asks. Check the header says "Root: granted".
3. Toggle each feature, check the value with `adb shell settings get global ...` (only for verification), then toggle off and confirm the original is back.
4. DPI: apply a value, do NOT confirm, wait 15 s, confirm it reverted.
5. Reboot with a feature on and confirm it is re-applied.
