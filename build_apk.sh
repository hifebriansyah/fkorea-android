#!/usr/bin/env bash
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-/opt/android-sdk}"
[ -d "$SDK" ] || SDK="$HOME/Library/Android/sdk"
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
PLATFORM="$SDK/platforms/android-34/android.jar"

cd "$PROJ"
rm -rf build
mkdir -p build/gen build/classes build/dex

"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$PLATFORM" --manifest AndroidManifest.xml build/res.zip --java build/gen

javac --release 8 -classpath "$PLATFORM" -d build/classes \
  build/gen/id/situs/fkorea/R.java \
  src/id/situs/fkorea/*.java

"$BT/d8" --lib "$PLATFORM" --output build/dex $(find build/classes -name '*.class')

python3 - <<'PY'
import zipfile
with zipfile.ZipFile("build/unsigned.apk", "a", compression=zipfile.ZIP_DEFLATED) as zf:
    zf.write("build/dex/classes.dex", "classes.dex")
PY

"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

KS="$HOME/.android/fkorea-debug.keystore"
mkdir -p "$HOME/.android"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -v -keystore "$KS" -storepass android -alias fkorea -keypass android \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=FK,O=MF,C=ID" >/dev/null 2>&1
fi

"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --out "$PROJ/fkorea.apk" build/aligned.apk
"$BT/apksigner" verify "$PROJ/fkorea.apk"
ls -lh "$PROJ/fkorea.apk"
echo "FK_NATIVE_BUILD_DONE=1"
