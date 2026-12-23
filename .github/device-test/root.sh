#!/usr/bin/env bash
# Roots the running emulator with Magisk and installs the real LSPosed with HyperEffects enabled.
set -euxo pipefail
MAGISK=https://github.com/topjohnwu/Magisk/releases/download/v27.0/Magisk-v27.0.apk
LSPOSED=https://github.com/LSPosed/LSPosed/releases/download/v1.9.2/LSPosed-v1.9.2-7024-zygisk-release.zip
IMAGE=system-images/android-34/google_apis/x86_64/ramdisk.img

boot() {
  adb wait-for-device
  timeout 300 bash -c 'until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 3; done'
  sleep 10
}
restart() {
  adb emu kill || true
  sleep 12
  nohup "$ANDROID_HOME/emulator/emulator" -avd test -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -camera-back none > "$RUNNER_TEMP/emulator.log" 2>&1 &
  boot
  adb root; sleep 3; adb wait-for-device
}

work=$(mktemp -d)
git clone --depth 1 https://gitlab.com/newbit/rootAVD.git "$work/rootAVD" || git clone --depth 1 https://github.com/newbit1/rootAVD.git "$work/rootAVD"
curl -fsSL -o "$work/rootAVD/Magisk.zip" "$MAGISK"
curl -fsSL -o "$work/lsposed.zip" "$LSPOSED"
(cd "$work/rootAVD" && yes 1 | timeout 300 ./rootAVD.sh "$IMAGE" || true)
restart
adb install -r "$work/rootAVD/Magisk.zip.apk" 2>/dev/null || { cp "$work/rootAVD/Magisk.zip" "$work/Magisk.apk"; adb install -r "$work/Magisk.apk"; }
adb shell 'magisk -v; magisk --path'
adb shell "magisk --sqlite \"REPLACE INTO settings (key,value) VALUES('zygisk',1)\""
restart
adb push "$work/lsposed.zip" /data/local/tmp/lsposed.zip
adb shell 'magisk --install-module /data/local/tmp/lsposed.zip'
restart
adb install -r HyperEffects.apk
sleep 5
apk=$(adb shell pm path com.hypereffects.app | head -1 | sed 's/package://' | tr -d '\r')
adb shell 'ls -la /data/adb/lspd /data/adb/lspd/config; which sqlite3'
db=/data/adb/lspd/config/modules_config.db
adb shell "sqlite3 $db \".schema\""
adb shell "sqlite3 $db \"INSERT OR REPLACE INTO modules (module_pkg_name, apk_path, enabled) VALUES ('com.hypereffects.app', '$apk', 1);
INSERT OR IGNORE INTO scope (mid, app_pkg_name, user_id) SELECT mid, 'com.android.systemui', 0 FROM modules WHERE module_pkg_name='com.hypereffects.app';
INSERT OR IGNORE INTO scope (mid, app_pkg_name, user_id) SELECT mid, 'android', 0 FROM modules WHERE module_pkg_name='com.hypereffects.app';
INSERT OR IGNORE INTO scope (mid, app_pkg_name, user_id) SELECT mid, 'system', 0 FROM modules WHERE module_pkg_name='com.hypereffects.app';\""
adb shell "sqlite3 $db 'select * from modules; select * from scope;'"
restart
