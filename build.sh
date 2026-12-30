#!/bin/bash
# Makes yapm.apk. Only needs podman, and works on a Raspberry Pi
set -e
cd "$(dirname "${BASH_SOURCE[0]}")"
IMAGE=localhost/yapm-android-build
PLATFORM=https://dl.google.com/android/repository/platform-34-ext7_r03.zip
R8=https://dl.google.com/android/maven2/com/android/tools/r8/8.9.35/r8-8.9.35.jar

podman image exists "$IMAGE" || podman build -t "$IMAGE" -f Containerfile .
mkdir -p .tools keys
# Your own key. Android only updates the app if the new one has the same key, so keep a copy of it
chmod 700 keys
podman run --rm --network "${NETWORK:-private}" -v "$PWD:/app" -w /app "$IMAGE" sh -ec '
[ -f .tools/r8.jar ] || { curl -sfo .tools/new "'$R8'"; mv .tools/new .tools/r8.jar; }
[ -f .tools/android.jar ] || { curl -sfo /tmp/p.zip "'$PLATFORM'"; unzip -qj /tmp/p.zip android-34/android.jar -d .tools; }
[ -f keys/app.p12 ] || keytool -genkeypair -keystore keys/app.p12 -storetype PKCS12 -storepass yapm-phone -alias app -keyalg RSA -keysize 2048 -validity 20000 -dname CN=YAPM 2>/dev/null
rm -rf build; mkdir -p build/classes build/gen build/dex
aapt2 compile --dir res -o build/res.zip
aapt2 link -A assets -I .tools/android.jar --manifest AndroidManifest.xml --min-sdk-version 26 --target-sdk-version 33 --version-code "$(cat version)" --version-name "$(cat version)" --java build/gen -o build/app.apk build/res.zip
javac -nowarn --release 8 -Xlint:-options -cp .tools/android.jar -d build/classes $(find src build/gen -name "*.java")
java -cp .tools/r8.jar com.android.tools.r8.D8 --release --min-api 26 --lib .tools/android.jar --output build/dex $(find build/classes -name "*.class")
(cd build/dex && jar uf ../app.apk classes.dex)
zipalign -f 4 build/app.apk build/aligned.apk
apksigner sign --ks keys/app.p12 --ks-pass pass:yapm-phone --min-sdk-version 26 --out yapm.apk build/aligned.apk
apksigner verify --min-sdk-version 26 yapm.apk
rm -f yapm.apk.idsig
'
ls -lh yapm.apk
