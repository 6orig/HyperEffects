#!/usr/bin/env bash
# run.sh plain|lsposed
mkdir -p shots
if [ "$1" = lsposed ]; then
  bash .github/device-test/root.sh > shots/root.txt 2>&1 || { echo "FAIL rooting the emulator" > shots/results.txt; adb logcat -d | tail -n 4000 > shots/logcat.txt; exit 1; }
  python3 .github/device-test/drive.py shots --lsposed 2>&1 | tee shots/drive.txt
else
  adb install HyperEffects.apk || exit 1
  python3 .github/device-test/drive.py shots 2>&1 | tee shots/drive.txt
fi
exit "${PIPESTATUS[0]}"
