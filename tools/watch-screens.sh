#!/bin/bash
# GitHub's build machine only: pictures of the watch app on a watch emulator, and a check that
# the phone takes a tap.
set -euxo pipefail
which=$1
sdk=$ANDROID_HOME
tools=$sdk/cmdline-tools/latest/bin
export ANDROID_AVD_HOME=$HOME/.android/avd
mkdir -p "$ANDROID_AVD_HOME" screens
trap 'tail -20 /tmp/emulator.log || true' EXIT
yes | $tools/sdkmanager --licenses > /dev/null || true
if [ "$which" = update ]; then
    image='system-images;android-36;android-wear-signed;x86_64'
    device=wearos_large_round
elif [ "$which" = watch ]; then
    $tools/sdkmanager --list | grep -o 'system-images;android-3[0-9][^ |]*;android-wear[^ |;]*;x86_64' | sort -u || true
    image='system-images;android-34;android-wear;x86_64'
    device=wearos_large_round
else
    image='system-images;android-34;google_apis;x86_64'
    device=pixel_6
fi
$tools/sdkmanager --install emulator platform-tools "$image" > /dev/null
echo no | $tools/avdmanager create avd -n screens -k "$image" -d $device --force
$sdk/emulator/emulator -avd screens -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect > /tmp/emulator.log 2>&1 &
adb=$sdk/platform-tools/adb
timeout 300 $adb wait-for-device
timeout 300 bash -c "until [ \"\$($adb shell getprop sys.boot_completed | tr -d '\r')\" = 1 ]; do sleep 3; done"
sleep 60
$adb shell settings put global window_animation_scale 0

put() { # file, name inside the app's files
    $adb push "$1" /data/local/tmp/$2
    $adb shell run-as app.rasoi mkdir -p files
    $adb shell run-as app.rasoi cp /data/local/tmp/$2 files/$2
}

if [ "$which" = phone ]; then
    $adb install app/build/outputs/apk/debug/app-debug.apk
    put /tmp/rasoi.json rasoi.json
    $adb logcat -c
    # Closed app first: the tap goes into the saved file.
    $adb shell am broadcast -n app.rasoi/app.rasoi.Probe
    sleep 30
    echo "--- with the app closed"
    $adb logcat -d -s RasoiTest:V Rasoi:V AndroidRuntime:E
    $adb logcat -c
    $adb shell am start -W -n app.rasoi/.MainActivity
    sleep 30
    $adb shell am broadcast -n app.rasoi/app.rasoi.Probe
    sleep 30
    echo "--- with the app open"
    $adb logcat -d -s RasoiTest:V Rasoi:V AndroidRuntime:E
    exit 0
fi

shot() { $adb exec-out screencap -p > "screens/$1.png"; }
pictures() {
    set +x
    for f in screens/*.png; do
        java -Djava.awt.headless=true tools/Shrink.java "$f"
        echo "=== picture $(basename "${f%.png}.jpg")"
        base64 -w 2000 "${f%.png}.jpg" | sed 's/^/b64 /'
    done
    echo "=== end of pictures"
}
dump() { $adb shell uiautomator dump /sdcard/ui.xml > /dev/null; $adb shell cat /sdcard/ui.xml | tr '>' '\n'; }
# Scrolls until the thing with this spoken label or text is on screen, then taps it.
tap() {
    for try in 1 2 3 4 5 6 7 8 9 10 11 12; do
        set -- "$1" $(dump | grep -m1 -E "(content-desc|text)=\"$1" | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*')
        if [ $# -eq 5 ]; then
            y=$((($3 + $5) / 2))
            if [ $y -gt 40 ] && [ $y -lt 420 ]; then
                $adb shell input tap $((($2 + $4) / 2)) $y
                sleep 5
                return 0
            fi
        fi
        $adb shell input swipe 227 330 227 150 600
        sleep 2
        set -- "$1"
    done
    echo "not found: $1"
    return 1
}
down() { $adb shell input swipe 227 360 227 100 600; sleep 2; }
start() { $adb shell am force-stop app.rasoi; $adb shell am start -W -n app.rasoi/app.rasoi.wear.WatchActivity; sleep "${1:-10}"; }

if [ "$which" = update ]; then
    dump() { $adb shell uiautomator dump /sdcard/ui.xml > /dev/null; $adb shell cat /sdcard/ui.xml | tr '>' '\n'; }
    version() { $adb shell dumpsys package app.rasoi | grep -m1 -E "versionCode|versionName" || true; }
    seen() { dump | grep -o -E ' text="[^"]+"' || true; }
    # Scrolls to a button with these words and taps it.
    tap() {
        for try in 1 2 3 4 5 6; do
            set -- "$1" $(dump | grep -m1 -E "text=\"$1\"" | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*')
            if [ $# -eq 5 ]; then
                y=$((($3 + $5) / 2))
                if [ $y -gt 40 ] && [ $y -lt 420 ]; then $adb shell input tap $((($2 + $4) / 2)) $y; sleep 6; return 0; fi
            fi
            $adb shell input swipe 227 330 227 150 600; sleep 2
            set -- "$1"
        done
        echo "not found: $1"; return 1
    }
    open() {
        $adb shell am broadcast -n app.rasoi/app.rasoi.wear.Seeder --ez update true
        $adb shell am start -W -n app.rasoi/app.rasoi.wear.WatchActivity
        sleep 10
    }
    $adb shell settings put system screen_off_timeout 1800000
    $adb shell svc power stayon true
    $adb install apks/v1.apk
    put apks/v2.apk update.apk
    sha=$(sha256sum apks/v2.apk | cut -d' ' -f1)
    printf '{"versionCode":2,"versionName":"0.5","apkUrl":"https://github.com/rathore97aditya/rasoi/releases/download/v2/rasoi.apk","sha256":"x","watchCode":2,"watchName":"0.6-test","watchSha256":"%s","watchUrl":"https://github.com/rathore97aditya/rasoi/releases/download/v2/rasoi-watch.apk"}' "$sha" > /tmp/version.json
    put /tmp/version.json version.json
    version
    echo "--- does this watch have the setting screen?"
    $adb shell cmd package resolve-activity --brief -a android.settings.MANAGE_UNKNOWN_APP_SOURCES -d package:app.rasoi || true
    $adb logcat -c
    open
    shot 1-offer-top
    tap "Update" || true
    shot 2-no-permission
    seen
    $adb shell dumpsys activity activities | grep -m3 -i -E "ResumedActivity" || true
    $adb logcat -d -s RasoiTest:V Rasoi:V AndroidRuntime:E
    echo "--- with the one-time permission given"
    $adb shell am force-stop app.rasoi
    $adb shell appops set app.rasoi REQUEST_INSTALL_PACKAGES allow
    $adb logcat -c
    open
    tap "Update" || true
    sleep 8
    shot 3-confirm
    seen
    $adb shell dumpsys activity activities | grep -m3 -i -E "ResumedActivity" || true
    tap "Update" || tap "Install" || tap "OK" || true
    sleep 20
    shot 4-after
    seen
    version
    $adb logcat -d -s RasoiTest:V Rasoi:V AndroidRuntime:E
    $adb shell appops get app.rasoi REQUEST_INSTALL_PACKAGES
    pictures
    exit 0
fi

$adb shell settings put system screen_off_timeout 1800000
$adb shell svc power stayon true
$adb install wear/build/outputs/apk/debug/wear-debug.apk
$adb logcat -c
start 15
shot 0-empty
put /tmp/state.json state.json
$adb shell am broadcast -n app.rasoi/app.rasoi.wear.Seeder
sleep 10
start
shot 1-home
down; shot 2-home-down
down; shot 3-home-end
start
tap "mark cooked" || true
shot 4-cooked
start
tap "Grocery" || true
shot 5-grocery
down; shot 6-grocery-down
$adb shell input keyevent BACK; sleep 3
tap "Grocery" || true
tap "got " || true
tap "got " || true
shot 7-two-ticked
for i in 1 2 3 4 5 6 7 8; do down; done
shot 8-grocery-end
shot 9-got
tap "undo " || true
shot 9-undone
start
tap "Today" || true
shot a-today
down; shot b-today-down
start
tap "Tomorrow" || true
shot c-tomorrow
# The tile.
$adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation add-tile \
    --ecn component app.rasoi/app.rasoi.wear.RasoiTile
sleep 5
$adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SYSUI --es operation show-tile --ei index 0
sleep 12
shot d-tile
# The smaller watch.
$adb shell wm size 396x396
sleep 3
start
shot e-small-home
$adb logcat -d -s RasoiTest:V Rasoi:V AndroidRuntime:E
set +x
for f in screens/*.png; do
    java -Djava.awt.headless=true tools/Shrink.java "$f"
    echo "=== picture $(basename "${f%.png}.jpg")"
    base64 -w 2000 "${f%.png}.jpg" | sed 's/^/b64 /'
done
echo "=== end of pictures"
