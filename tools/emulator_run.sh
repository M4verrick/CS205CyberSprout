#!/bin/sh
# Scripted emulator run: plays one full game at two screen sizes, checks rotation-style
# recreation and the first-game lessons, then kills the process in the background during a
# storm and checks the garden comes back unchanged and paused.
# Needs a running emulator or device (adb devices). Usage: tools/emulator_run.sh [serial]
# Screenshots land in app/build/emulator-screens/<size>/.
set -eu
cd "$(dirname "$0")/.."
[ $# -gt 0 ] && export ANDROID_SERIAL="$1"
PKG=cs205.project.cybersprout2
RUNNER=$PKG.test/androidx.test.runner.AndroidJUnitRunner
OUT=app/build/emulator-screens

./gradlew -q assembleDebug assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk >/dev/null
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >/dev/null
# The one-time "Viewing full screen" system hint would swallow the first touches.
adb shell settings put secure immersive_mode_confirmations confirmed

instrument() {
    result=$(adb shell am instrument -w -e class "$1" "$RUNNER")
    echo "$result" | tail -3
    echo "$result" | grep -q "^OK (" || { echo "FAILED: $1"; exit 1; }
}

play_at() {
    name=$1 size=$2 density=$3
    echo "== full game at $size, density $density"
    adb shell wm size "$size"
    adb shell wm density "$density"
    sleep 3 # let the new size settle before the game starts
    adb shell rm -rf "/sdcard/Android/data/$PKG/files/screens"
    instrument "$PKG.FullGameTest"
    rm -rf "${OUT:?}/$name"
    mkdir -p "$OUT/$name"
    adb pull "/sdcard/Android/data/$PKG/files/screens/." "$OUT/$name" >/dev/null
    adb logcat -d -s FullGameTest:I | tail -1
}

trap 'adb shell wm size reset; adb shell wm density reset' EXIT
adb logcat -c
play_at phone 1080x2400 420
play_at small 720x1280 320
adb shell wm size reset
adb shell wm density reset
echo "== lifecycle (recreate three times)"
instrument "$PKG.LifecycleTest"

echo "== first-game lessons"
instrument "$PKG.CoachTest"

echo "== process death (a scored garden in a storm, killed in the background, reopened)"
LAUNCH="-a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity"
adb shell am force-stop $PKG
adb shell am start -W $LAUNCH >/dev/null
sleep 2
adb logcat -c
# --no-restart attaches the setup test to the running app, so Android does not force-stop the
# app when its process dies. The test waits after leaving the app; the kill happens then.
adb shell am instrument -w --no-restart -e class "$PKG.ProcessDeathSetup" "$RUNNER" >/dev/null 2>&1 &
for _ in $(seq 1 120); do
    adb logcat -d -s ProcessDeathSetup:I | grep -q "ready:" && break
    sleep 2
done
adb logcat -d -s ProcessDeathSetup:I | grep -q "ready:" || { echo "FAILED: setup never reached a scored storm"; exit 1; }
saved=$(adb logcat -d -s CyberSprout:I | grep ' saved ' | tail -1 | sed 's/.* saved //')
# SIGKILL from the app's own user, as the low-memory killer would.
adb shell run-as $PKG kill -9 "$(adb shell pidof $PKG | tr -d '\r')"
wait
sleep 2
[ -z "$(adb shell pidof $PKG)" ] || { echo "FAILED: process still alive"; exit 1; }
adb shell am start -W $LAUNCH >/dev/null
sleep 3
restored=$(adb logcat -d -s CyberSprout:I | grep ' restored stage=' | tail -1 | sed 's/.* restored //')
mode=$(adb logcat -d -s CyberSprout:I | grep ' restored mode=' | tail -1 | sed 's/.* restored mode=//')
echo "saved:    $saved"
echo "restored: $restored ($mode)"
[ -n "$saved" ] && [ "$saved" = "$restored" ] || { echo "FAILED: state not restored"; exit 1; }
echo "$saved" | grep -q "weather=STORM" && ! echo "$saved" | grep -q "score=0$" \
    || { echo "FAILED: setup did not reach a scored storm"; exit 1; }
[ "$(echo "$mode" | tr -d '\r')" = PAUSED ] || { echo "FAILED: did not come back paused"; exit 1; }
adb shell am force-stop $PKG
echo "Screenshots: $OUT"
