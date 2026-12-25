#!/usr/bin/env python3
"""Drives HyperEffects on an emulator and checks that plugging in the charger really works.

Usage: drive.py OUT_DIR [--lsposed]
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.hypereffects.app"
OUT = sys.argv[1]
LSPOSED = "--lsposed" in sys.argv
os.makedirs(OUT, exist_ok=True)
results = []
opened = False


def adb(*args, timeout=60, binary=False):
    try:
        p = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return b"" if binary else "TIMEOUT"
    return p.stdout if binary else (p.stdout + p.stderr).decode(errors="replace").strip()


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout)


def host():
    """What the machine running the emulator says, for when the emulator itself dies."""
    for cmd in ("free -m", "uptime", "ps aux --sort=-rss | head -5 | cut -c1-200", "sudo dmesg -T | tail -25", "ls -la /tmp/android-* 2>/dev/null | tail"):
        print("$", cmd, "\n", subprocess.run(cmd, shell=True, capture_output=True, text=True).stdout, flush=True)


def finish():
    with open(f"{OUT}/results.txt", "w") as f:
        for name, ok, detail in results:
            f.write(f"{'PASS' if ok else 'FAIL'} {name}{'' if ok else ': ' + detail}\n")
    sys.exit(0 if all(ok for _, ok, _ in results) else 1)


def shot(name):
    data = adb("exec-out", "screencap", "-p", binary=True)
    if not data and adb("get-state") != "device":
        check("the emulator kept running", False, f"gone at {name}")
        host()
        finish()
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(data)


def check(name, ok, detail=""):
    results.append((name, bool(ok), str(detail)[:400]))
    print(("PASS " if ok else "FAIL ") + name, str(detail)[:400], flush=True)


def nodes():
    for _ in range(5):
        sh("uiautomator dump /data/local/tmp/ui.xml")
        text = sh("cat /data/local/tmp/ui.xml")
        try:
            found = list(ET.fromstring(text[text.index("<"):]).iter("node"))
            stuck = [n for n in found if n.get("text", "").endswith("isn't responding")]
            if stuck and "HyperEffects" not in stuck[0].get("text"):
                # The slow emulator's own apps sometimes hang, and Android puts a dialog over ours.
                wait = next(n for n in found if n.get("text") == "Wait")
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", wait.get("bounds")))
                print("dismissing:", stuck[0].get("text"), flush=True)
                sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
                time.sleep(1.5)
                continue
            return found
        except (ET.ParseError, ValueError, StopIteration):
            time.sleep(1)
    return []


def find(label, exact=True):
    for n in nodes():
        for key in ("text", "content-desc"):
            v = n.get(key, "")
            if v == label or (not exact and label.lower() in v.lower()):
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
                return (x1 + x2) // 2, (y1 + y2) // 2
    return None


def tap(label, exact=True, scroll=0):
    for i in range(scroll + 1):
        at = find(label, exact)
        if at and at[1] < 1060:
            sh(f"input tap {at[0]} {at[1]}")
            time.sleep(1.2)
            return True
        if at and scroll == 0:
            sh(f"input tap {at[0]} {at[1]}")
            time.sleep(1.2)
            return True
        if i < scroll:
            sh("input swipe 270 800 270 400 400")
            time.sleep(.8)
    print("not found:", label)
    return False


def page(action):
    sh(f"am start -W -n {PKG}/.MainActivity -a {PKG}.open.{action}")
    time.sleep(2.5)


def log():
    return sh(f"cat /data/data/{PKG}/files/log.tsv")


def wait_log(text, seconds=8):
    end = time.time() + seconds
    while time.time() < end:
        if text in log():
            return True
        time.sleep(.5)
    return False


def focus():
    return sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity'")


def wait_focus(name, seconds=9):
    end = time.time() + seconds
    while time.time() < end:
        if name in focus():
            return True
        time.sleep(.3)
    return False


def plug():
    before = len(log().splitlines())
    sh("cmd battery unplug")
    time.sleep(3.5)
    sh("cmd battery set level 64")
    sh("cmd battery set ac 1")
    time.sleep(2.6)
    return "\n".join(log().splitlines()[before:])


adb("root")
time.sleep(3)
adb("wait-for-device")
sh("settings put global window_animation_scale 0")
sh("settings put global hide_error_dialogs 1")  # the slow emulator makes the launcher hang
sh("wm size 540x1200; wm density 210")  # software rendering is slow at full size
sh("cmd battery unplug; cmd battery set level 64")
sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW allow")
sh(f"dumpsys deviceidle whitelist +{PKG}")
adb("logcat", "-c")
sh(f"am start -W -n {PKG}/.MainActivity")
time.sleep(3)
sh(f"am force-stop {PKG}")
sh(f"sed -i 's|</map>|<int name=\"duration_sec\" value=\"12\" /></map>|; s|<map />|<map><int name=\"duration_sec\" value=\"12\" /></map>|' /data/data/{PKG}/shared_prefs/settings.xml")

sh(f"am start -W -n {PKG}/.MainActivity")
time.sleep(6)
shot("01-home")
check("app opens", PKG in focus(), focus())

for name, action in (("02-animation", "ANIMATION"), ("03-sound", "SOUND")):
    page(action)
    time.sleep(2.5)
    shot(name)
tap("Settings")
time.sleep(1)
shot("04-settings")
page("FIX")
time.sleep(4)
shot("05-fix")

# Every preset, full screen
token = re.search(r'name="token">([^<]+)<', sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml"))
token = token.group(1) if token else ""
check("private token exists", token)
presets = re.findall(r'Preset\("([a-z_]+)"', open("app/src/main/java/com/hypereffects/app/render/Presets.kt").read())
studio = re.findall(r"^([a-z0-9]+)\|", open("app/src/main/java/com/hypereffects/app/render/StudioGallery.kt").read(), re.M)
designs = [d for f in ("StudioVariants", "StudioVariants2") for d in re.findall(r"^([a-z0-9_]+_[23])\|", open(f"app/src/main/java/com/hypereffects/app/render/{f}.kt").read(), re.M)]
# All 294 would take the emulator too long, so every tenth of the other designs stands for the rest.
ran = presets + studio + designs[::10]


def brightness(name):
    """Mean brightness, 0 to 1, of the strip above the clock, where presets draw next to nothing."""
    p = subprocess.run(["convert", f"{OUT}/{name}.png", "-crop", "100%x5%+0+30", "+repage", "-colorspace", "gray", "-format", "%[fx:mean]", "info:"], capture_output=True, text=True)
    return float(p.stdout or 0)


def detail(name):
    """How much sharp detail there is in the lower half, where the app's rows show through."""
    p = subprocess.run(["convert", f"{OUT}/{name}.png", "-crop", "100%x18%+0+700", "+repage", "-colorspace", "gray", "-statistic", "StandardDeviation", "3x3", "-format", "%[fx:mean]", "info:"], capture_output=True, text=True)
    return float(p.stdout or 0)


def run_preset(p, name, wait=3.2):
    sh(f"am start -n {PKG}/.ChargeActivity --es token {token} --es animation preset:{p} --ez test true")
    global opened
    opened = wait_focus("ChargeActivity", 15)
    time.sleep(wait)
    shot(name)
    if opened:
        sh("input keyevent BACK")
        end = time.time() + 10
        while time.time() < end and "ChargeActivity" in focus():
            time.sleep(.3)


if not LSPOSED:
    check("there are 98 presets with 2 more designs each", len(presets) == 36 and len(studio) == 62 and len(designs) == 196, f"{len(presets)}, {len(studio)} and {len(designs)}")
    print("surface blur:", sh("getprop ro.surface_flinger.supports_background_blur"), sh("dumpsys window | grep -i blur"), flush=True)
    # The app is light and the animation dark, so a bright strip means the app shows through.
    run_preset("minimal", "see-through")
    seen, sharp, soft = brightness("see-through"), detail("05-fix"), detail("see-through")
    check("the screen behind shows through, blurred by Android", seen > .35 and soft < sharp * .5, f"brightness {seen:.2f}, detail {sharp:.4f} to {soft:.4f}")
    sh(f"am start -n {PKG}/.ChargeActivity --es token wrong --es animation preset:ripple")
    time.sleep(1.5)
    check("launch without our token is refused", "ChargeActivity" not in focus(), focus())

# Pick a real sound and a real video through Android's file picker
for f in ("my-sound.mp3", "my-video.mp4"):
    if os.path.exists(f):
        adb("push", f, f"/sdcard/Download/{f}")
sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download")
sh("content call --uri content://media --method scan_volume --arg external_primary", timeout=30)


def wait_find(label, seconds=20):
    end = time.time() + seconds
    while time.time() < end:
        if find(label):
            return True
        time.sleep(1)
    return False


def pick(button, name):
    tap(button)
    wait_find("Show roots")
    if not find(name):
        tap("Show roots")
        time.sleep(1)
        tap("Downloads")
    wait_find(name)
    shot(f"picker-{name}")
    tap(name)
    time.sleep(5)


def saturation():
    """How colourful the screen is, 0 to 1. The test video is colour bars, everything else is muted."""
    shot("_tmp")
    p = subprocess.run(["convert", f"{OUT}/_tmp.png", "-gravity", "north", "-crop", "100%x35%+0+0", "+repage", "-colorspace", "HSL", "-channel", "G", "-separate", "-format", "%[fx:mean]", "info:"], capture_output=True, text=True)
    return float(p.stdout or 0)


def watch(name, seconds=16):
    """Takes a series of screenshots, returns the most colourful one's score."""
    best, i, end = 0, 0, time.time() + seconds
    while time.time() < end:
        s = saturation()
        print(f"  {name} {i}: saturation {s:.2f}", flush=True)
        os.replace(f"{OUT}/_tmp.png", f"{OUT}/{name}-{i}.png")
        i += 1
        best = max(best, s)
        time.sleep(1)
    return best


page("SOUND")
pick("Choose sound", "my-sound.mp3")
shot("06-sound-chosen")
prefs = sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml")
check("picked sound is selected", re.search(r'name="sound_connect">file:', prefs), re.findall(r'"sound_connect">[^<]*', prefs))
page("ANIMATION")
pick("Use my own video or animation", "my-video.mp4")
shot("07-video-chosen")
prefs = sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml")
check("picked video is selected", re.search(r'name="animation">file:', prefs), re.findall(r'"animation">[^<]*', prefs))

# The charger, with the phone unlocked and in another app
sh("input keyevent HOME")
time.sleep(1)
new = plug()
check("charger opens the animation", wait_focus("ChargeActivity", 20), focus())
check("chosen sound plays", wait_log('sound "my-sound"') and "Couldn't play" not in log(), "\n".join(l for l in log().splitlines() if "\tsound\t" in l or "my-sound" in l))
if LSPOSED:
    # The service may start and stop while the app and the hooks are still finding each other.
    late = log().split("Added sound", 1)[-1]
    check("LSPosed status stays steady", "Service engine started" not in late, "\n".join(l for l in log().splitlines() if "\tengine\t" in l))
    check("LSPosed detected the charger", wait_log("via LSPosed"), "\n".join(l for l in log().splitlines() if "\tengine\t" in l))
    check("stock sound was muted", wait_log("Muted the stock charging sound"), "\n".join(l for l in log().splitlines() if "tock" in l))
else:
    check("service detected the charger", wait_log("via service"), "\n".join(l for l in log().splitlines() if "\tengine\t" in l))
colour = watch("08-own-video", 9)
check("own video is visible", colour > .6, f"saturation {colour:.2f}")
players = sh("dumpsys audio | grep -E 'usage=|u/pid' | tail -20")
sh("cmd battery unplug")
gone = False
for _ in range(20):
    if "ChargeActivity" not in focus():
        gone = True
        break
    time.sleep(.5)
check("unplugging closes the animation", gone, focus())

# The charger with the screen off and locked, still with the video so it is easy to recognise
sh("locksettings set-pin 1234")
sh("input keyevent KEYCODE_SLEEP")
time.sleep(4)
new = plug()
check("animation shows over the lock screen", wait_focus("ChargeActivity", 20), focus())
colour = watch("09-locked", 9)
check("animation is drawn over the lock screen", colour > .6, f"saturation {colour:.2f}")
check("screen woke up", "mWakefulness=Awake" in sh("dumpsys power | grep mWakefulness="), "")
time.sleep(8)
check("animation closes by itself", "ChargeActivity" not in focus(), focus())
sh("cmd battery unplug")
sh("locksettings clear --old 1234")
sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
time.sleep(2)

# Back to a preset for the island
page("ANIMATION")
tap("Liquid Glass", exact=False, scroll=5)
sh(f"am start -W -n {PKG}/.MainActivity")
time.sleep(1.5)
tap("Settings")
tap("Island", scroll=2)
sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW allow")
page("ISLAND")
shot("10-island-page")
check("the island page opens", find("Use the island") and find("settings", exact=False), [n.get("text") for n in nodes() if n.get("text")][:12])


def island():
    """Position and size of the island's window, or None."""
    text = sh("dumpsys window windows")
    if "HyperEffects island" not in text:
        return None
    part = text[text.index("HyperEffects island"):]
    m = re.search(r"frame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", part)
    return tuple(map(int, m.groups())) if m else (0, 0, 0, 0)


def wait_island(there, seconds=12):
    end = time.time() + seconds
    while time.time() < end:
        at = island()
        if bool(at) == there:
            return at or True
        time.sleep(.4)
    return None


tap("Place")
time.sleep(1)
shot("10-island-place")
tap("Bottom right")
at = wait_island(True)
check("choosing a place shows the island there", at and at[2] > 540 and at[3] > 1200, at)
shot("10-island-moved")
wait_island(False)
kept = sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml")
check("the place is kept as X and Y", "&quot;x&quot;:500" in kept and "&quot;y&quot;:500" in kept, [l for l in kept.splitlines() if "island" in l])
tap("Top")
time.sleep(1)
wait_island(False)
tap("Looks")
time.sleep(1)
tap("On screen")
check("the test button shows the island", wait_island(True), "")
shot("10-island-try")
sh("input keyevent HOME")
wait_island(False, 20)
time.sleep(1)
plug()
at = wait_island(True)
shot("10-island")
check("the island floats over other apps", at and at[1] < 60, f"{at} {sh('dumpsys window | grep -i -m3 statusBars')}")
if at:
    at = island() or at  # it has settled by now
    x, y = (at[0] + at[2]) // 2, (at[1] + at[3]) // 2
    sh(f"input tap {x} {y}")
    time.sleep(1.4)
    shot("10-island-card")
    big = island()
    check("a tap opens the panel", big and big[3] - big[1] > at[3] - at[1] + 60, f"{at} to {big}")
    if big:
        # Tap the top of the panel, which is the island itself, so it closes again.
        x, y = (big[0] + big[2]) // 2, big[1] + 40
        sh(f"input tap {x} {y}")
        time.sleep(1.4)
        shot("10-island-panel-closed")
        small = island()
        check("a second tap closes the panel", small and small[3] - small[1] < big[3] - big[1] - 40, f"{big} to {small}")
sh("cmd battery unplug")
check("unplugging closes the island", wait_island(False, 15), island())
plug()
at = wait_island(True)
if at:
    time.sleep(.6)
    at = island() or at
    x, y = (at[0] + at[2]) // 2, (at[1] + at[3]) // 2
    sh(f"input swipe {x} {y} {x} {y + 500} 900")
    time.sleep(1.2)
    to = island()
    shot("10-island-dragged")
    kept = [l for l in sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml").splitlines() if 'name="island"' in l]
    check("a finger drags the island and it stays there", to and to[1] - at[1] > 300, f"{at} to {to}, {kept}")
else:
    check("a finger drags the island and it stays there", False, "not shown")
sh("cmd battery unplug")
wait_island(False, 15)
time.sleep(1)

# Off means off
sh(f"am start -W -n {PKG}/.MainActivity")
time.sleep(1.5)
tap("Home")
sh("input swipe 270 400 270 1000 200")
time.sleep(1)
tap("Charging mode")
sh("input keyevent HOME")
new = plug()
check("nothing happens when charging mode is off", "ChargeActivity" not in focus() and "animation" not in new, new)
tail = log()
sh(f"am start -W -n {PKG}/.MainActivity")
time.sleep(1.5)
tap("Charging mode")
page("FIX")
time.sleep(5)
shot("11-fix")
if LSPOSED:
    uid = re.search(r"uid:(\d+)", sh(f"pm list packages -U {PKG}")).group(1)
    sh(f"magisk --sqlite \"REPLACE INTO policies (uid,policy,until,logging,notification) VALUES({uid},2,0,1,0)\"")
    tap("Ask for root")
    time.sleep(5)
    check("root is granted through Magisk", "Root access granted" in log(), "\n".join(l for l in log().splitlines() if "root" in l))
    shot("11-root")
    # Like a phone whose Android can't blur windows: root has to do it.
    page("SOUND")
    shot("sharp")
    sh("settings put global disable_window_blurs 1")
    time.sleep(1)
    run_preset("minimal", "root-blur", 5)
    run_preset("liquid_metal", "root-blur-metal", 5)
    off = "mBlurEnabled=false" in sh("dumpsys window | grep mBlurEnabled")
    sh("settings put global disable_window_blurs 0")
    sharp, soft = detail("sharp"), detail("root-blur")
    check("root blurs the background when Android can't", off and brightness("root-blur") > .35 and soft < sharp * .5, f"Android blur off: {off}, brightness {brightness('root-blur'):.2f}, detail {sharp:.4f} to {soft:.4f}; {[l for l in log().splitlines() if 'blur' in l][-2:]}")
    tap("Settings")
    tap("Hook finder", scroll=8)
    time.sleep(20)
    shot("12-finder")
    check("hook finder lists SystemUI methods", find("Found in SystemUI"), "")
crash = sh(f"logcat -d -b crash | grep -A12 'Process: {PKG}' | head -30")
check("the app never crashed", "Process:" not in crash, crash)
# X and Y of the full-screen animation
page("ANIMATION")
sh("input swipe 270 400 270 1000 150; input swipe 270 400 270 1000 150")
time.sleep(1)
shot("12-animation-page")
tap("Customise look", scroll=2)
kept = ""
for _ in range(3):
    tap("Top left", scroll=6)
    time.sleep(1)
    kept = sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml | grep anim_")
    if 'name="anim_x"' in kept:
        break
shot("12-animation-place")
check("the full-screen animation moves too", 'name="anim_x" value="-500.0"' in kept and 'name="anim_y" value="-500.0"' in kept, kept)
run_preset("material_you", "12-animation-moved")
tap("Middle", scroll=1)
# The editor: make one, change it, use it
sh(f"am start -W -n {PKG}/.MainActivity")
time.sleep(1.5)
tap("Settings")
for _ in range(6):  # the island was on; go back to full screen, which leaves the default or "full" in the settings
    if '"unlocked_mode">pill' not in sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml"):
        break
    sh("input swipe 270 400 270 1000 150")  # the page remembers where it was scrolled to
    time.sleep(1.5)
    wide = [n for n in nodes() if n.get("text") == "Full screen"]  # the second one is for an unlocked phone
    if len(wide) > 1:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", wide[-1].get("bounds")))
        sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
        time.sleep(1.5)
    else:
        print("looking for the switch:", [n.get("text") for n in nodes() if n.get("text")][:12], flush=True)
        tap("Settings")
else:
    shot("12-pill-switch")
tap("Home")
tap("Make your own animation", scroll=4)
wait_find("Blank page")
tap("Blank page")
time.sleep(4)
sh("input tap 270 300")  # pauses the preview, so the screen settles
time.sleep(1)
shot("13-editor")
check("the editor opens", find("Neon ring") and find("Scene"), "")
tap("Layer")
wait_find("Heart")
tap("Heart", scroll=1)
time.sleep(1)
check("a layer can be added", find("Heart"), "")
tap("Colour")
time.sleep(1)
shot("14-editor-colour")
tap("Gold")
time.sleep(1)
sh("input swipe 270 300 340 380 400")
time.sleep(1)
shot("15-editor-changed")
tap("Undo")
tap("More")
wait_find("Use it when charging")
tap("Use it when charging")
time.sleep(2)
saved = sh(f"cat /data/data/{PKG}/files/animations.json")
check("the animation is saved", '"shape":"heart"' in saved, saved[:400])
sh("input keyevent HOME")
time.sleep(1)
new = plug()
check("the user's own animation plays", wait_focus("ChargeActivity") and 'animation "My animation"' in new, new)
time.sleep(3)
shot("16-own-animation")
sh("cmd battery unplug")
time.sleep(2)

if not LSPOSED:
    shown = []
    for p in ran:
        run_preset(p, f"preset-{p}", 2.5)
        if opened:
            shown.append(p)
    broken = [l for l in log().splitlines() if l.split("\t")[2:3] == ["render"]]
    check("every preset ran", shown == ran and not broken, f"not shown: {set(ran) - set(shown)} {broken}")

    # The 1, 2, 3 buttons on a card change the design of the preset in use
    sh(f"am force-stop {PKG}")
    sh(f'''sed -i 's|name="animation">[^<]*|name="animation">preset:liquid_glass|' /data/data/{PKG}/shared_prefs/settings.xml''')
    page("ANIMATION")
    wait_find("Use my own video or animation")
    tap("Design 2 of Liquid Glass, Glass Battery", scroll=8)
    time.sleep(2)
    shot("19-designs")
    design = re.search(r'name="animation">([^<]*)', sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml"))
    check("a card's buttons change the design", design and design.group(1) == "preset:liquid_glass_2", design and design.group(1))

    # The size slider on Home makes the animation smaller
    sh(f"am start -W -n {PKG}/.MainActivity")
    time.sleep(1.5)
    tap("Home")
    for _ in range(3):
        sh("input swipe 270 400 270 1000 150")
        time.sleep(.7)
    bars = [n for n in nodes() if n.get("content-desc") == "Size"]
    if bars:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", bars[-1].get("bounds")))
        y = (y1 + y2) // 2
        sh(f"input swipe {(x1 + x2) // 2} {y} {x1 + (x2 - x1) // 6} {y} 600")
        time.sleep(1)
    shot("17-size-home")
    size = re.search(r'name="scale" value="([\d.]+)"', sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml"))
    check("the size slider shrinks the animation", size and float(size.group(1)) < .6, size and size.group(1))
    run_preset("liquid_glass", "18-size-small", 4)

sh("cmd battery reset")

crash = adb("logcat", "-d", "-b", "crash")
check("no crashes", crash != "TIMEOUT" and "not found" not in crash and PKG not in crash and "systemui" not in crash, crash[:1500])
with open(f"{OUT}/app-log.txt", "w") as f:
    f.write(log())
if LSPOSED:
    with open(f"{OUT}/lsposed.txt", "w") as f:
        f.write(sh("cat /data/adb/lspd/log/modules_*.log | tail -c 60000"))
with open(f"{OUT}/logcat.txt", "w") as f:
    f.write(adb("logcat", "-d", timeout=120)[-1_500_000:])
with open(f"{OUT}/players.txt", "w") as f:
    f.write(players)
finish()
