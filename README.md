<img src="docs/icon.png" width="96" alt="">

# HyperEffects

Charging animations and sounds for Android, with LSPosed and root. Plug in the phone and your animation plays full screen with your sound, while the phone's own charging sound is muted.

Android 9 or newer. The interface is Material You and follows your wallpaper colours.

## Install

1. Open [Actions → Build APK](../../actions/workflows/build.yml), pick the newest green run and download **HyperEffects.apk**.
2. Install it.
3. In LSPosed, turn on HyperEffects and tick both **System framework** and **SystemUI**.
4. Reboot, open HyperEffects and grant root when asked.
5. If anything on the Fix problems page isn't green, tap its button.

Without LSPosed, a background service detects the charger instead. The phone's own charging sound can then only be muted with root, and its own animation can't be hidden.

## What it does

- **98 animations with three designs each, 294 in all.** Tap 1, 2 or 3 on a card to switch: Liquid Glass, for example, also comes as a glass battery and a glass heart. Filter them by Nature, Space, Neon, Tech, Cute, Party, Calm or Fills up, or let the design change at every charge.
- **An editor** to make your own. Start from a blank page, a surprise or any of the 294. Up to 24 layers, each with a shape, paint, colours, copies, movement, timing and a link to the battery level. There are over 150 controls, ready-made looks and moves, undo, and a live preview you can drag, pinch and turn. Animations can be shared as text or a file.
- **Smooth:** runs at the screen's highest refresh rate, lowers detail when a phone can't keep up, and carries on without a jump after a hitch.
- **See-through background:** your screen or wallpaper shows behind the animation, blurred. Android does the blur where the phone supports it, otherwise root does. Without either it's only darkened. Tinted and black backgrounds are also there.
- **Motion blur** on moving light, on the charging screen's text and on the app's own pages. Each has its own setting.
- **The island:** a small live charging display that floats over other apps. Drag it, or set X and Y from -500 to 500. It has 276 settings and 24 ready-made looks: shape, background, outline, level bar, icon, words, movement, effects, when it shows, and what a tap, double tap or hold does. Save your own looks and share them as text.
- **Tap it and it opens:** the island expands into a panel with 129 more settings. Choose how it opens (spring, pop, unfold, slide, fade, grow, flip, spin, stretch, zoom), which way it grows, its size, colours, outline and glow. Inside are up to four graphs of power, current, voltage, temperature or battery level, in ten styles, with live values, averages, peaks, grids and axes. Up to four pages, changed by swiping, tapping, buttons or on their own, with readings you can tap and buttons that do things.
- **Resize and move:** a size slider on Home, from 20% to 160%, and X and Y from -500 to 500 under Look, for presets and for your own videos.
- **Look:** speed, particles, size, position, colour, 66 colour sets, number font, clock style and background can be changed.
- **Different animations** for wireless charging, a low battery and the night.
- **Your own files:** videos, pictures, GIFs, Lottie animations and any sound the phone can play.
- **Sounds** for plugging in, unplugging and a full battery, with 155 built in, sorted by instrument.
- **When it plays:** battery range, quiet hours, calls, silent mode, battery saver and more. Full screen, or the island while you use the phone.
- **Battery alerts** for a charge limit, heat and slow charging, plus a charging history.
- **Fix problems:** checks with one-tap fixes, a simulated plug-in, a hook finder for phones with unusual SystemUI code, and a report to share.

## How the stock sound is muted

Android plays its charging sound from the system process. HyperEffects hooks that call and sets the player's volume to zero, so nothing is deleted. Turn the module off and the sound is back.

## Building

Every push builds the APK on GitHub. To build locally: `./gradlew assembleRelease`.

The APK is signed with the key in `app/signing`, which is public. To use your own, set the secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

The **Device test** workflow installs each build on an Android 14 emulator, plugs in a simulated charger and checks what appears.
