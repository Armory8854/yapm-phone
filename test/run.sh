#!/bin/bash
# Tests the app against a scratch YAPM in a container. Your own YAPM is not touched.
# YAPM does not wait for the processor to cool down in here. Needs build.sh first, and YAPM's image (or another one in YAPM_IMAGE). Pictures of the screens go to build/shots
cd "$(dirname "${BASH_SOURCE[0]}")/.."
YAPM_IMAGE="${YAPM_IMAGE:-localhost/yapm:latest}"
NAME=yapm_phone_test
L=.tools/test
MAVEN=https://repo1.maven.org/maven2/org
GOOGLE=https://dl.google.com/android/maven2/androidx
ANDROID=android-all-instrumented-13-robolectric-9030017-i7.jar
mkdir -p $L/libs $L/android $L/cfg/com/android/tools build/shots
[ -f .tools/json.jar ] || curl -sf -o .tools/json.jar $MAVEN/json/json/20240303/json-20240303.jar
[ -f $L/android/$ANDROID ] || curl -sf -o $L/android/$ANDROID $MAVEN/robolectric/android-all-instrumented/13-robolectric-9030017-i7/$ANDROID
[ -n "$(ls $L/libs)" ] || podman run --rm -v "$PWD:/app" -w /app/test docker.io/library/maven:3-eclipse-temurin-21 mvn -q dependency:copy-dependencies -DoutputDirectory=/app/$L/libs
for lib in test/monitor/1.7.2/monitor-1.7.2 tracing/tracing/1.1.0/tracing-1.1.0; do
    jar=$L/libs/$(basename $lib).jar
    [ -f $jar ] || { curl -sf -o $L/new.aar $GOOGLE/$lib.aar && unzip -qpo $L/new.aar classes.jar > $jar; rm -f $L/new.aar; }
done
printf 'android_merged_manifest=/app/AndroidManifest.xml\nandroid_resource_apk=/app/build/app.apk\nandroid_custom_package=yapm.phone\n' > $L/cfg/com/android/tools/test_config.properties

# Each test has its own YAPM, so they can run at the same time
clean() { podman rm --force --ignore --time 0 ${NAME}_sync ${NAME}_touch ${NAME}_screens ${NAME}_settings ${NAME}_silence ${NAME}_stats >/dev/null; }
clean
trap clean EXIT

run() {
    podman run --detach --name "$1" -v "$PWD/test:/test:ro" "$YAPM_IMAGE" sh -c 'sed -i "s/^HOT = .*/HOT = 200/" bin/silence.py; python /test/fake_podcasts.py & gunicorn --bind 127.0.0.1:8000 --workers 1 --worker-class gthread --threads 32 wsgi:app >/tmp/app.log 2>&1 &
until python -c "import urllib.request as u; u.urlopen(\"http://127.0.0.1:8000/setup\")" 2>/dev/null; do sleep 0.5; done; python /test/control.py' >/dev/null
    for i in $(seq 90); do podman logs "$1" 2>&1 | grep -q ready && break; sleep 1; done
    podman run --rm --network "container:$1" -v "$PWD:/app:ro" -v "$PWD/build/shots:/shots" -w /app localhost/yapm-android-build sh -c "$2"
    result=$?
    podman exec "$1" grep -A40 Traceback /tmp/app.log && return 1
    return $result
}
# Once for all of them
mkdir -p build/test
podman run --rm -v "$PWD:/app" -w /app localhost/yapm-android-build sh -c 'rm -rf build/test/*; javac -nowarn --release 17 -cp ".tools/android.jar:.tools/test/libs/*" -d build/test $(find src build/gen test -name "*.java")' 2>&1 | grep -v ^Note
sync='java -cp build/test:.tools/json.jar yapm.phone.LibraryTest'
O=--add-opens=java.base/java
phone="timeout 300 java -Xmx900m -Drobolectric.offline=true -Drobolectric.dependency.dir=.tools/test/android $O.lang=ALL-UNNAMED $O.util=ALL-UNNAMED $O.io=ALL-UNNAMED $O.net=ALL-UNNAMED -cp build/test:.tools/test/cfg:.tools/test/libs/*:.tools/android.jar org.junit.runner.JUnitCore yapm.phone."
run ${NAME}_sync "$sync" >build/sync.log 2>&1 &
sync=$!
run ${NAME}_touch "${phone}TouchTest" >build/touch.log 2>&1 &
touch=$!
# The settings are quick, so the stats, the order and the speeds fit behind them
{ run ${NAME}_settings "${phone}ServerSettingsTest" >build/settings.log 2>&1; settings=$?; run ${NAME}_stats "${phone}StatsTest yapm.phone.OrderTest yapm.phone.SpeedTest" >build/stats.log 2>&1 && [ $settings = 0 ]; } &
settings=$!
run ${NAME}_screens "${phone}ScreensTest"
screens=$?
wait $sync
sync=$?
wait $touch
touch=$?
wait $settings
settings=$?
# After one of the others, because all of them at once need more memory than a small computer has
run ${NAME}_silence "${phone}SilenceTest" >build/silence.log 2>&1
silence=$?
cat build/sync.log build/touch.log build/settings.log build/silence.log build/stats.log
[ $sync = 0 ] && [ $touch = 0 ] && [ $settings = 0 ] && [ $silence = 0 ] && [ $screens = 0 ]
