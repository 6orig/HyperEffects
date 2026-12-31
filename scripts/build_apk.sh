#!/usr/bin/env bash
# Gradle-free APK build: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Toolchain lives outside the repo (default ~/.hyper-toolchain, override with HYPER_TOOLCHAIN).
# Output: <repo>/HyperEffects-debug.apk (git-ignored).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TC="${HYPER_TOOLCHAIN:-$HOME/.hyper-toolchain}"
JAVA="$(cat "$TC/java_path")"
JBIN="$(dirname "$JAVA")"
BT="$TC/build-tools"
BIN="$BT/bin"
ANDROID_JAR="$TC/android-34.jar"
OUT="$ROOT/build"
APK="$ROOT/HyperEffects-debug.apk"
export PATH="$JBIN:$PATH"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/obj" "$OUT/dex"

echo "[1/6] aapt2 compile"
"$BIN/aapt2" compile --dir "$ROOT/app/src/main/res" -o "$OUT/res.zip"

echo "[2/6] aapt2 link"
"$BIN/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
  --manifest "$ROOT/app/src/main/AndroidManifest.xml" \
  --java "$OUT/gen" --min-sdk-version 29 --target-sdk-version 34 \
  --version-code 1 --version-name 0.1.0 "$OUT/res.zip"

echo "[3/6] javac (Java 8 bytecode against android.jar)"
find "$ROOT/app/src/main/java" -name '*.java' > "$OUT/sources.txt"
find "$OUT/gen" -name '*.java' >> "$OUT/sources.txt"
"$JAVA" -cp "$TC/jc/classes" com.sun.tools.javac.Main -encoding UTF-8 -Xlint:-options \
  -source 8 -target 8 -bootclasspath "$ANDROID_JAR:$TC/bootcp/classes" -cp "$ANDROID_JAR" -d "$OUT/obj" @"$OUT/sources.txt"

echo "[4/6] d8"
find "$OUT/obj" -name '*.class' > "$OUT/classes.txt"
"$JAVA" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 29 --lib "$ANDROID_JAR" \
  --output "$OUT/dex" @"$OUT/classes.txt"

echo "[5/6] package + zipalign"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex)
"$BIN/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "[6/6] sign (debug key)"
KS="$TC/debug.keystore"
if [ ! -f "$KS" ]; then
  "$JBIN/keytool" -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias hyperdebug -keyalg RSA -keysize 2048 -validity 20000 -dname "CN=HyperEffects Debug" >/dev/null
fi
"$JAVA" -jar "$BT/lib/apksigner.jar" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias hyperdebug --v4-signing-enabled false --out "$APK" "$OUT/aligned.apk"
"$JAVA" -jar "$BT/lib/apksigner.jar" verify "$APK"

echo "Built $APK"
