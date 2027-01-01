# Island: architecture blueprint and feature specification

Everything under "Built" is in `app/src/main/java/com/hypereffects/app/island`. "Planned" is design only.

## 1. Architecture

```
Android events            Island (controller, main thread)        Window
--------------            --------------------------------        ------
IslandSources  (battery,  IslandQueue  (priority, expiry, pin)    IslandView
  audio, network, torch)        |                                   (Canvas, springs,
IslandListener (notices,  ------+------> post / remove -----------> gestures)
  media, timers)                |
Weather (Open-Meteo)      settings -> IslandLook
```

| Host | Window type | Where it can draw | Needs |
|---|---|---|---|
| `IslandAccess` (preferred) | `TYPE_ACCESSIBILITY_OVERLAY` | Over the status bar and the cutout | Accessibility |
| `IslandService` (fallback) | `TYPE_APPLICATION_OVERLAY` | Below the status bar only | Display over other apps |

**The status bar limit.** Since Android 8 an application overlay is layered under the status bar, and touches there go to the status bar. No flag changes that, so a pill around the camera needs the accessibility window. That service asks for no window content.

**Window.** Only as large as the island plus room for overshoot, so the rest of the screen gets its touches normally. It grows before a morph and shrinks when the springs rest; it is never resized on every frame. Flags: `NOT_FOCUSABLE`, `NOT_TOUCH_MODAL`, `WATCH_OUTSIDE_TOUCH` (close on a tap elsewhere), `LAYOUT_IN_SCREEN`, `LAYOUT_NO_LIMITS`, cutout mode `ALWAYS`.

**Touch.** A touch in the clear margin is refused. Every accepted touch shakes the island about 2.6 dp for a third of a second, pulses blur and vibrates. `GestureDetector` handles tap, double-tap, hold and fling; buttons act on the first tap.

**Cutout masking.** The island is opaque black, so a camera inside it disappears. Notch styles sit at y = 0 with square top corners and put content either side of the notch. Position and size are adjustable because cutouts differ. Planned: read `DisplayCutout.boundingRects` and place itself automatically.

## 2. Animation rendering

One custom `View` and one `Canvas`, rather than Compose in the overlay: no lifecycle plumbing, no recomposition, and full control of when a frame is drawn.

* **States:** hidden, dot or pill (idle), compact (icon and value), expanded (details and buttons), plus up to two bubbles for other activities.
* **Springs:** width and height are each a damped oscillator, `a = k(target - x) - 2z*sqrt(k)*v`, stepped at 4 ms. Bounce sets z, speed sets k. A change of target keeps the velocity, so an interrupted morph stays continuous.
* **Gravity:** planned for dropping and merging bubbles (`v += g*dt`, then a metaball neck between shapes).
* **Motion blur:** `RenderEffect` blur per axis, proportional to spring velocity, plus a short pulse on touch (Android 12+).
* **Content:** fades and scales in on its own critically damped spring.
* **Colour:** black above, the activity's accent along the bottom. For music the accent is the most common saturated colour of the cover, ignoring black, white and grey.

## 3. Preset catalogue

* **Charging:** 14 motions x 8 colourways = 112 presets (`ChargeFx`). A motion is one function `Draw.() -> Unit`; adding one adds 8 presets.
* **Phone styles:** 26 shapes x 4 finishes = 104 (`IslandStyles`). The sizes are drawn to resemble each phone and are not measurements.

## 4. Features

### Built: events (each can be switched off)
* **Phone:** Incoming call, Call in progress, Phone unlocked, App installed, App removed.
* **Clock:** Alarm ringing, Timer, Stopwatch, Next alarm changed, Every hour, A new day, Time zone changed.
* **Power:** Battery too hot, Battery too cold, Battery very low, Battery low, Charger connected, Fast charging, Slow charging, Charger removed, Battery full, Reached 80%, Reached 50%, Battery saver on, Battery saver off.
* **Notifications:** Notification, Message, Email, Reminder or event, Directions, Download or upload.
* **Media:** Music, Volume.
* **Devices:** Headphones connected, Bluetooth audio connected, Headphones removed, Torch on, Torch off.
* **Sound:** Ringer on, Vibrate, Silent, Do not disturb on, Do not disturb off.
* **Network:** Wi-Fi connected, Using mobile data, No internet, VPN connected, Airplane mode on, Airplane mode off.
* **Weather:** Rain is coming.

50 kinds of event.

### Built: interaction and personalisation
1. Tap action. 2. Double-tap action. 3. Press-and-hold action. Each can open or close, open the app, cycle, dismiss, open settings or do nothing. 4. Swipe sideways to dismiss. 5. Swipe down to open. 6. Swipe up to close. 7. Tap outside to close. 8. Shake on touch. 9. Vibrate on touch. 10. Motion blur. 11. Bounce. 12. Speed. 13. Size. 14. Width. 15. Height. 16. Horizontal position. 17. Vertical position. 18. Opacity. 19. Shape. 20. Finish. 21. Bottom colour. 22. Charging motion. 23. Charging colours. 24. How long short events stay. 25. Idle pill on or off. 26. Hide in landscape. 27. Rain town. 28. Priority order. 29. Return to the earlier activity. 30. Side bubbles. 31. Unread badge. 32. Timer pause, lap and stop through the clock app's own buttons. 33. Previous, play or pause, next. 34. Notification action buttons. 35. Volume buttons. 36. Torch off button. 37. Live preview in the app.

### Planned
Automatic cutout placement, drag to move, pinch to resize, per-app filters, reply from the island, quiet hours for the island, song scrubbing, charging curve graph, custom island editor, gravity merging of bubbles.

## 5. Multi-event queue
Ongoing things (music, timer, call) stay until their source ends them. Short things show over them for a few seconds, then the earlier one returns. Order: a pinned (cycled) item, then urgent ones (priority 90 and up), then short before ongoing, then priority, then newest.

## 6. Performance
* Events are pushed by broadcasts and callbacks. Only weather polls, every 30 minutes.
* No frames are drawn at rest. A running timer redraws 4 times a second; animations run only while something moves.
* The window is small, so little is composited. Blur is removed as soon as motion stops.
* Cover art is scaled to 96 px once. Paints and paths are reused.
* Planned: drop to 60 Hz for looping effects and pause while the screen is off.

## Limits
* Android gives no general feed of another app's state. Timers are read from the clock app's notification, so a clock app that posts none can't be tracked, and buttons are whatever that notification offers.
* Rain times are forecasts in 15 minute steps; in many regions they are interpolated from hourly data.
