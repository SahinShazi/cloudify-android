#!/usr/bin/env bash
# Cloudify (native Java + Kotlin) — plain Termux build: aapt2 + javac + kotlinc + d8 + apksigner.
# Same proven toolchain pattern as ~/projects/study-master-android & telefy-cloud-android. No Gradle/WebView.
set -euo pipefail

PROJ_DIR="$(cd "$(dirname "$0")" && pwd)"
ANDROID_JAR="${ANDROID_JAR:-$HOME/.android-sdk/platforms/android-34/android.jar}"
# Prefer bundled Kotlin 2.0.21 (tools/kotlinc): its metadata version is fully
# supported by Termux d8/R8. Fall back to the system `kotlinc` if absent.
if [ -f "$PROJ_DIR/tools/kotlinc/lib/kotlin-stdlib.jar" ]; then
  KOTLIN_STDLIB="${KOTLIN_STDLIB:-$PROJ_DIR/tools/kotlinc/lib/kotlin-stdlib.jar}"
  run_kotlinc() { bash "$PROJ_DIR/tools/kotlinc/bin/kotlinc" "$@"; }
else
  KOTLIN_STDLIB="${KOTLIN_STDLIB:-$PREFIX/opt/kotlin/lib/kotlin-stdlib.jar}"
  run_kotlinc() { kotlinc "$@"; }
fi
BUILD_DIR="$PROJ_DIR/build"
KEYSTORE="$PROJ_DIR/cloudify.jks"
OUT_APK="$BUILD_DIR/CloudifyRedesign.apk"
# Signing password: set CLOUDIFY_KS_PASS in your environment. The keystore itself
# is local-only and must never be committed (see .gitignore).
KS_PASS="${CLOUDIFY_KS_PASS:-cloudify123}"

rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/gen" "$BUILD_DIR/java-classes" "$BUILD_DIR/kotlin-classes" "$BUILD_DIR/dex"

echo "[1/7] Compiling resources with aapt2..."
aapt2 compile --dir "$PROJ_DIR/res" -o "$BUILD_DIR/res.zip"

echo "[2/7] Linking resources & assets..."
aapt2 link \
  -o "$BUILD_DIR/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$PROJ_DIR/AndroidManifest.xml" \
  --java "$BUILD_DIR/gen" \
  -A "$PROJ_DIR/assets" \
  "$BUILD_DIR/res.zip" \
  --auto-add-overlay

echo "[3/7] Compiling Java sources (FirebaseRest, UploadClient)..."
mapfile -t JAVA_SOURCES < <(find "$PROJ_DIR/src" -name '*.java' | sort)
javac --release 8 \
  -encoding UTF-8 \
  -cp "$ANDROID_JAR" \
  -d "$BUILD_DIR/java-classes" \
  "$BUILD_DIR/gen/com/cloudify/app/R.java" \
  "${JAVA_SOURCES[@]}"

echo "[4/7] Compiling Kotlin sources (MainActivity UI)..."
mapfile -t KOTLIN_SOURCES < <(find "$PROJ_DIR/src" -name '*.kt' | sort)
run_kotlinc -jvm-target 1.8 \
  -cp "$ANDROID_JAR:$BUILD_DIR/java-classes" \
  -d "$BUILD_DIR/kotlin-classes" \
  "${KOTLIN_SOURCES[@]}" 2>&1 | grep -v "jansi" || true
# kotlinc writes classes; fail loudly if MainActivity missing
test -f "$BUILD_DIR/kotlin-classes/com/cloudify/app/MainActivity.class"

echo "[5/7] Converting bytecode to DEX with d8 (incl. kotlin-stdlib)..."
mapfile -t CLASS_FILES < <(find "$BUILD_DIR/java-classes" "$BUILD_DIR/kotlin-classes" -name '*.class' | sort)
d8 --min-api 26 \
  --lib "$ANDROID_JAR" \
  --output "$BUILD_DIR/dex" \
  "${CLASS_FILES[@]}" \
  "$KOTLIN_STDLIB"

echo "[6/7] Packaging classes.dex into APK..."
(cd "$BUILD_DIR/dex" && jar -uf "$BUILD_DIR/unsigned.apk" classes.dex)

if [ ! -f "$KEYSTORE" ]; then
  echo "[*] Generating signing keystore..."
  keytool -genkeypair \
    -keystore "$KEYSTORE" \
    -storepass "$KS_PASS" \
    -keypass "$KS_PASS" \
    -alias cloudify \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=Cloudify, OU=Personal, O=Cloudify, L=Dhaka, S=Dhaka, C=BD"
fi

echo "[7/7] Signing APK with apksigner..."
apksigner sign \
  --ks "$KEYSTORE" \
  --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KS_PASS" \
  --ks-key-alias cloudify \
  --out "$OUT_APK" \
  "$BUILD_DIR/unsigned.apk"

apksigner verify --verbose "$OUT_APK"
ls -lh "$OUT_APK"
