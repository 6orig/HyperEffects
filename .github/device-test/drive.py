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


def alive():
    return adb("get-state") == "device"


def revive():
    """Starts the emulator again, the same way root.sh does, and opens the app."""
    subprocess.run("pkill -9 -f qemu-system; sleep 3; rm -f ~/.android/avd/test.avd/*.lock ~/.android/avd/test.avd/*/*.lock", shell=True)
    subprocess.Popen('nohup "$ANDROID_HOME/emulator/emulator" -avd test -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -camera-back none > "$RUNNER_TEMP/emulator2.log" 2>&1 &', shell=True)
    adb("wait-for-device", timeout=180)
    for _ in range(90):
        if sh("getprop sys.boot_completed") == "1":
            break
        time.sleep(2)
    time.sleep(8)
    adb("root")
    time.sleep(3)
    adb("wait-for-device")
    sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; cmd battery unplug; cmd battery set level 64")
    sh(f"am start -W -n {PKG}/.MainActivity -a {PKG}.open.FIX")
    time.sleep(6)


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


EXP = os.environ["EXP"]
def pref(kind, k, v): return f'<{kind} name="{k}" value="{v}" />' if kind != "string" else f'<string name="{k}">{v}</string>'
extra = ""
if EXP in ("nofilm", "plainest"): extra = pref("float", "motion_blur", "0.0") + pref("boolean", "app_motion_blur", "false")
if EXP in ("noopening",): extra = pref("boolean", "opening", "false")
if EXP in ("noblur", "plainest"): sh("settings put global disable_window_blurs 1")
sh(f"am force-stop {PKG}")
sh(f"sed -i 's|</map>|{extra}</map>|' /data/data/{PKG}/shared_prefs/settings.xml")
print(sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml"))
page("FIX")
token = re.search(r'name="token">([^<]+)<', sh(f"cat /data/data/{PKG}/shared_prefs/settings.xml")).group(1)
presets = re.findall(r'Preset\("([a-z_]+)"', open("app/src/main/java/com/hypereffects/app/render/Presets.kt").read())
n, t0, died = 0, time.time(), []
for p in presets:
    sh(f"am start -n {PKG}/.ChargeActivity --es token {token} --es animation preset:{p} --ez test true")
    time.sleep(4)
    sh("input keyevent BACK")
    time.sleep(1.2)
    n += 1
    if not alive():
        died.append((p, round(time.time() - t0)))
        revive()
        if len(died) >= 4: break
check(EXP, not died, f"{n} presets, {died}, {round(time.time() - t0)} s")
host()
finish()
