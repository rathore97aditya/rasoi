#!/bin/bash
# Runs in GitHub's build machine only: starts an Android emulator, installs the app with made-up
# data and takes pictures of the Week screen, so a change of look can be seen before it ships.
set -euxo pipefail
apk=app/build/outputs/apk/debug/app-debug.apk
image='system-images;android-34;google_apis;x86_64'
sdk=$ANDROID_HOME
tools=$sdk/cmdline-tools/latest/bin
# The tool that makes the virtual phone and the emulator must agree on where it lives.
export ANDROID_AVD_HOME=$HOME/.android/avd
mkdir -p "$ANDROID_AVD_HOME"
trap 'tail -40 /tmp/emulator.log || true' EXIT

yes | $tools/sdkmanager --licenses > /dev/null || true
$tools/sdkmanager --install emulator platform-tools "$image" > /dev/null
echo no | $tools/avdmanager create avd -n screens -k "$image" -d pixel_6 --force
$sdk/emulator/emulator -avd screens -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect > /tmp/emulator.log 2>&1 &
adb=$sdk/platform-tools/adb
timeout 300 $adb wait-for-device
timeout 300 bash -c "until [ \"\$($adb shell getprop sys.boot_completed | tr -d '\r')\" = 1 ]; do sleep 3; done"
sleep 30
$adb shell settings put global window_animation_scale 0

$adb install "$apk"
$adb push /tmp/rasoi.json /data/local/tmp/rasoi.json
$adb shell run-as app.rasoi mkdir -p files
$adb shell run-as app.rasoi cp /data/local/tmp/rasoi.json files/rasoi.json
# This phone belongs to the first of the two made-up people.
printf '%s' "<?xml version='1.0' encoding='utf-8'?><map><string name=\"me\">person:1</string></map>" > /tmp/me.xml
$adb push /tmp/me.xml /data/local/tmp/me.xml
$adb shell run-as app.rasoi mkdir -p shared_prefs
$adb shell run-as app.rasoi cp /data/local/tmp/me.xml shared_prefs/rasoi.xml
$adb logcat -c

mkdir -p screens
shot() { $adb exec-out screencap -p > "screens/$1.png"; }
find_tap() {
    $adb shell rm -f /sdcard/ui.xml
    $adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    set -- $($adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep -m1 -i "$1" \
        | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*')
    [ $# -eq 4 ] && $adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
}
tap() { find_tap "content-desc=\"$1"; local r=$?; sleep 4; return $r; }
tapText() { find_tap " text=\"$1"; local r=$?; sleep 3; return $r; }
size() { $adb shell wm size $1; $adb shell wm density $2; }
open() { $adb shell am force-stop app.rasoi; $adb shell am start -W -n app.rasoi/.MainActivity; sleep "${1:-10}"; tapText "Later\"" || true; }
up() { $adb shell input swipe 540 1600 540 500 300; sleep 2; }
type_in() { tapText "Search" || true; $adb shell input text "$1"; sleep 4; }
back() { $adb shell input keyevent BACK; sleep 2; }
printf '%s' "<?xml version='1.0' encoding='utf-8'?><map><string name=\"me\">person:1</string><boolean name=\"tourOffered\" value=\"true\" /><boolean name=\"soakAsked\" value=\"true\" /></map>" > /tmp/me.xml
$adb push /tmp/me.xml /data/local/tmp/me.xml
$adb shell run-as app.rasoi mkdir -p shared_prefs
$adb shell run-as app.rasoi cp /data/local/tmp/me.xml shared_prefs/rasoi.xml
$adb shell settings put secure show_ime_with_hard_keyboard 1
dow=$(date -u +%a)
size 1080x2340 420
open 45; shot n01-week
type_words() { sleep 2; $adb shell input text "$1"; sleep 3; }
# The first meal on show that can take a note.
tap "add a note to " || { up; tap "add a note to " || true; }
sleep 2; shot n02-editor
type_words "Less%sspicy,%ssoak%sthe%sdal%sovernight"; shot n03-typed
tapText "Save" || { $adb shell input keyevent BACK; sleep 2; tapText "Save" || true; }
shot n04-saved
tap "read the note" || true; shot n05-bubble
tap "Edit the " || true; shot n06-edit
tapText "Cancel" || { back; tapText "Cancel" || true; }
# Folded meal, then folded day.
tap "fold away $dow " || true; shot n07-drawer
tap "read the note" || true; shot n08-drawer-bubble
back
tap "fold away Today" || true; shot n09-day-closed
tap "read the note" || true; shot n10-day-bubble
tap "Remove the " || true; shot n11-removed
tapText "Undo" || true; shot n12-undone
# Snacks.
open 12
tap "add $dow snack" || { up; tap "add $dow snack" || true; }
sleep 3; tapText "+ Curd" || true; up; shot n13-snack
tap "add a note to $dow snack" || { up; tap "add a note to $dow snack" || true; }
sleep 2; type_words "With%sblack%ssalt"
tapText "Save" || { back; tapText "Save" || true; }
shot n14-snack-note
for spec in "cover 904x2316 420" "open 1812x2176 420" "tab 1752x2800 340" "tabwide 2800x1752 340"; do
    set -- $spec
    name=$1
    size $2 $3; open 10; shot $name-week
    up; shot $name-week-scrolled
    tap "read the note" || true; shot $name-bubble
done
size 1080x2340 420
$adb shell cmd uimode night yes; sleep 3
open 10; shot d-week
tap "read the note" || { up; tap "read the note" || true; }; shot d-bubble
$adb shell cmd uimode night no; sleep 3
# The tour still finds its places.
open
before=$($adb shell run-as app.rasoi md5sum files/rasoi.json)
$adb logcat -c
tap "tour of the app" && tapText "Full tour" || true
shows() { $adb shell uiautomator dump /sdcard/ui.xml > /dev/null; $adb shell cat /sdcard/ui.xml | grep -q "content-desc=\"$1"; }
for n in $(seq 1 25); do
    name=tour-$(printf %02d $n)
    shot "$name"
    line=$($adb logcat -d -s RasoiTour:D | grep "step $n press" | tail -1 || true)
    if [ -n "$line" ]; then
        set -- $(echo "$line" | sed 's/.* press \([0-9]*\) \([0-9]*\) goes=\(.*\)/\1 \2 \3/' | tr -d '\r')
        $adb shell input tap "$1" "$2"
        sleep 6
        shot "$name-pressed"
        # Some presses lead straight on to the next step.
        [ "$3" = true ] && continue
        # Close whatever the press opened, such as a list of days.
        shows "tour next" || { $adb shell input keyevent BACK; sleep 3; shot "$name-closed"; }
    fi
    tap "tour next" || true
done
shot tour-after
echo "hands-on presses that registered:"
$adb logcat -d -s RasoiTour:D | grep -c " done" || true
$adb logcat -d -s RasoiTour:D | grep " done" || true

$adb logcat -d -s AndroidRuntime:E > screens/crashes.txt || true
cat screens/crashes.txt
$adb shell pidof app.rasoi

# Small copies go into this run's log, so they can be read wherever the log can.
set +x
for f in screens/*.png; do
    java -Djava.awt.headless=true tools/Shrink.java "$f"
    echo "=== picture $(basename "${f%.png}.jpg")"
    base64 -w 2000 "${f%.png}.jpg" | sed 's/^/b64 /'
done
echo "=== end of pictures"
