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


def adb(*args, timeout=60, binary=False):
    try:
        p = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return b"" if binary else "TIMEOUT"
    return p.stdout if binary else (p.stdout + p.stderr).decode(errors="replace").strip()


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout)


def shot(name):
    data = adb("exec-out", "screencap", "-p", binary=True)
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(data)


def check(name, ok, detail=""):
    results.append((name, bool(ok), str(detail)[:400]))
    print(("PASS " if ok else "FAIL ") + name, str(detail)[:400], flush=True)


def nodes():
    for _ in range(3):
        sh("uiautomator dump /data/local/tmp/ui.xml")
        text = sh("cat /data/local/tmp/ui.xml")
        try:
            return list(ET.fromstring(text[text.index("<"):]).iter("node"))
        except (ET.ParseError, ValueError):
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
        if at and at[1] < 2150:
            sh(f"input tap {at[0]} {at[1]}")
            time.sleep(1.2)
            return True
        if at and scroll == 0:
            sh(f"input tap {at[0]} {at[1]}")
            time.sleep(1.2)
            return True
        if i < scroll:
            sh("input swipe 540 1600 540 800 400")
            time.sleep(.8)
    print("not found:", label)
    return False


def page(action):
    sh(f"am start -W -n {PKG}/.MainActivity -a {PKG}.open.{action}")
    time.sleep(2.5)


def log():
    return sh(f"cat /data/data/{PKG}/files/log.tsv")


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
sh("cmd battery unplug; cmd battery set level 64")
sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW allow")
sh(f"dumpsys deviceidle whitelist +{PKG}")
adb("logcat", "-c")

sh(f"am start -W -n {PKG}/.MainActivity")
time.sleep(6)
shot("01-home")
check("app opens", PKG in focus(), focus())

for name, action in (("02-animation", "ANIMATION"), ("03-sound", "SOUND")):
    page(action)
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
presets = "liquid_glass material_you ripple lightning aurora vortex tide ring warp plasma rain pulse orbit fireworks stream minimal".split()
if not LSPOSED:
    for p in presets:
        sh(f"am start -n {PKG}/.ChargeActivity --es token {token} --es animation preset:{p} --ez test true")
        time.sleep(3.2)
        if p == presets[0]:
            shot("00-first-launch")
            tap("Got it")
            sh(f"am start -n {PKG}/.ChargeActivity --es token {token} --es animation preset:{p} --ez test true")
            time.sleep(3.2)
        shot(f"preset-{p}")
        sh("input keyevent BACK")
        time.sleep(1)
    check("every preset ran", "render" not in [l.split("\t")[2] for l in log().splitlines() if l.count("\t") > 2], "")
    sh(f"am start -n {PKG}/.ChargeActivity --es token wrong --es animation preset:ripple")
    time.sleep(1.5)
    check("launch without our token is refused", "ChargeActivity" not in focus(), focus())

# Pick a real sound and a real video through Android's file picker
for f in ("my-sound.mp3", "my-video.mp4"):
    if os.path.exists(f):
        adb("push", f, f"/sdcard/Download/{f}")
sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download")
sh("content call --uri content://media --method scan_volume --arg external_primary", timeout=30)


def pick(button, name):
    tap(button)
    time.sleep(3)
    if not find(name):
        tap("Show roots")
        tap("Downloads")
        time.sleep(2)
    shot(f"picker-{name}")
    tap(name)
    time.sleep(4)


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
time.sleep(1.2)
shot("08-plugged-own-video")
check("charger opens the animation", wait_focus("ChargeActivity"), focus())
check("chosen sound plays", 'sound "my-sound"' in new and "Couldn't play" not in new, new)
if LSPOSED:
    check("LSPosed detected the charger", "via LSPosed" in new, new)
    check("stock sound was muted", "Muted the stock charging sound" in log(), "\n".join(l for l in log().splitlines() if "tock" in l))
else:
    check("service detected the charger", "via service" in new, new)
players = sh("dumpsys audio | grep -E 'usage=|u/pid' | tail -20")
sh("cmd battery unplug")
time.sleep(2)
check("unplugging closes the animation", "ChargeActivity" not in focus(), focus())

# Back to a preset, then the charger with the screen off and locked
sh("locksettings set-pin 1234")
page("ANIMATION")
tap("Liquid Glass", exact=False, scroll=3)
sh("input keyevent KEYCODE_SLEEP")
time.sleep(4)
new = plug()
check("animation shows over the lock screen", wait_focus("ChargeActivity"), focus())
time.sleep(1)
shot("09-plugged-locked")
check("screen woke up", "mWakefulness=Awake" in sh("dumpsys power | grep mWakefulness="), "")
time.sleep(9)
check("animation closes by itself", "ChargeActivity" not in focus(), focus())
sh("cmd battery unplug")
sh("locksettings clear --old 1234")
sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
time.sleep(2)

# The pill
sh(f"am start -W -n {PKG}/.MainActivity")
time.sleep(1.5)
tap("Settings")
tap("Small pill", scroll=2)
sh("input keyevent HOME")
time.sleep(1)
plug()
shot("10-pill")
check("pill floats over other apps", "HyperEffects pill" in sh("dumpsys window windows"), "")
sh("cmd battery unplug")
time.sleep(1)

# Off means off
sh(f"am start -W -n {PKG}/.MainActivity")
time.sleep(1.5)
tap("Home")
sh("input swipe 540 800 540 2000 200")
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
    tap("Settings")
    tap("Hook finder", scroll=8)
    time.sleep(20)
    shot("12-finder")
    check("hook finder lists SystemUI methods", find("Found in SystemUI"), "")
sh("cmd battery reset")

crash = adb("logcat", "-d", "-b", "crash")
check("no crashes", PKG not in crash and "systemui" not in crash, crash[:1500])
with open(f"{OUT}/app-log.txt", "w") as f:
    f.write(log())
with open(f"{OUT}/logcat.txt", "w") as f:
    f.write(adb("logcat", "-d", timeout=120)[-1_500_000:])
with open(f"{OUT}/players.txt", "w") as f:
    f.write(players)
with open(f"{OUT}/results.txt", "w") as f:
    for name, ok, detail in results:
        f.write(f"{'PASS' if ok else 'FAIL'} {name}{'' if ok else ': ' + detail}\n")
sys.exit(0 if all(ok for _, ok, _ in results) else 1)
