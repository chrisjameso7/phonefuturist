#!/usr/bin/env bash
set -u
APK="$1"; PKG=com.phonefuturist.labs
adb shell wm size 1080x2400; adb shell wm density 420; sleep 5
adb install -r "$APK" >/dev/null
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS; adb shell pm grant $PKG android.permission.CAMERA
adb shell dumpsys battery unplug; adb shell dumpsys battery set level 100; adb shell dumpsys battery set temp 280
adb shell cmd uimode night yes
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter; demo clock -e hhmm 1000; demo battery -e level 100 -e plugged false; demo network -e wifi show -e level 4 -e fully true; demo network -e mobile hide; demo notifications -e visible false
mkdir -p /tmp/shots
shot() { adb exec-out screencap -p > "/tmp/shots/$1.png"; }
go() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity ${1:+-e pf.screen $1} >/dev/null; sleep 9; }
up() { adb shell input swipe 540 1700 540 $1 600; sleep 2; }
tap() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; set -- $(adb shell cat /sdcard/ui.xml | grep -o "text=\"$1[^\"]*\"[^>]*bounds=\"[^\"]*\"" | ${2:-head} -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+'); [ $# -eq 4 ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 4; }
go; go; shot home
go Settings; up 700; shot settings
go Throttle; shot throttle
go Bench; shot bench; up 700; shot bench-b; tap "Dec 27" ; shot bench-result; up 1000; shot bench-result2; up 1000; shot bench-result3
go Compare; sleep 6; shot board
go Labs; shot labs
go Volume; tap "Start benchmark"; for i in 1 2 3 4 5 6; do sleep 9; shot volrun$i; done; sleep 60; shot volres
go Volume; sleep 5; shot volume
adb logcat -d -b crash | tail -40
for f in /tmp/shots/*.png; do n=$(basename "$f" .png); echo "SHOT-BEGIN $n"; base64 -w 1000 "$f"; echo "SHOT-END $n"; done
