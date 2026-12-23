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

- **36 animations:** Liquid Glass, Material You, Black Hole, Liquid Metal, Ripple Bloom, Lightning, Aurora, Nebula, Inferno, Particle Vortex, Galaxy, Rising Tide, Hyper Ring, Reactor, Comet Ring, Warp Drive, Hyper Tunnel, Plasma Orb, Hologram, Circuit, Hex Shield, DNA, Sound Ring, Neon Waves, Jellyfish, Butterflies, Blossom, Fireflies, Soap Bubbles, Frost, Data Rain, Pulse, Orbit, Fireworks, Power Stream and Minimal.
- **See-through background:** your screen or wallpaper shows behind the animation, blurred. Android does the blur where the phone supports it, otherwise root does. Without either it's only darkened. Tinted and black backgrounds are also there.
- **Motion blur** on moving light, on the charging screen's text and on the app's own pages. Each has its own setting.
- **Look:** speed, particles, size, position, colour, colour strength and background can be changed.
- **Your own files:** videos, pictures, GIFs, Lottie animations and any sound the phone can play.
- **Sounds** for plugging in, unplugging and a full battery, with 12 built in.
- **When it plays:** battery range, quiet hours, calls, silent mode, battery saver and more. Full screen or a small floating pill.
- **Battery alerts** for a charge limit, heat and slow charging, plus a charging history.
- **Fix problems:** checks with one-tap fixes, a simulated plug-in, a hook finder for phones with unusual SystemUI code, and a report to share.

## How the stock sound is muted

Android plays its charging sound from the system process. HyperEffects hooks that call and sets the player's volume to zero, so nothing is deleted. Turn the module off and the sound is back.

## Building

Every push builds the APK on GitHub. To build locally: `./gradlew assembleRelease`.

The APK is signed with the key in `app/signing`, which is public. To use your own, set the secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

The **Device test** workflow installs each build on an Android 14 emulator, plugs in a simulated charger and checks what appears.
