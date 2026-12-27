#!/usr/bin/env bash
# Opens PF Labs on the screen shapes phones don't have: square and wide foldables (open, shut and
# half open), a flip phone standing on a table, tablets, and a phone on its side. Fails if it crashes or if folding ends a test.
set -u
APK="$1"; PKG=com.phonefuturist.labs; fail=0
adb install -r "$APK" >/dev/null
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS; adb shell pm grant $PKG android.permission.CAMERA
adb shell cmd uimode night yes
adb shell settings put system accelerometer_rotation 0
mkdir -p /tmp/shots
shot() { adb exec-out screencap -p > "/tmp/shots/$1.png"; }
screen_text() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]*"' | sort -u; }
tap() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; set -- $(adb shell cat /sdcard/ui.xml | grep -o "text=\"$1[^\"]*\"[^>]*bounds=\"[^\"]*\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+'); [ $# -eq 4 ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
# name, size, density, fold (as the window library's test setting spells it)
shape() { adb shell wm size "$1"; adb shell wm density "$2"; if [ -n "${3:-}" ]; then adb shell settings put global display_features "'$3'"; else adb shell settings delete global display_features >/dev/null; fi; sleep 4; }
go() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity -e pf.screen "$1" >/dev/null; sleep "${2:-6}"; }
crashed() { if [ -n "$(adb logcat -d -b crash)" ]; then echo "::error::PF Labs closed on $1"; adb logcat -d -b crash | head -40; adb logcat -b crash -c; fail=1; else echo "ok: $1"; fi; }
adb logcat -b crash -c
tour() { local n=$1; shift; for s in "$@"; do go "$s"; shot "$n-$s"; done; crashed "$n"; }

shape 1968x2184 420 "fold-[984,0,984,2184]-flat";       tour square-open Home Labs Compare Bench CameraVideo Settings Volume
shape 2208x1840 420 "fold-[1104,0,1104,1840]-flat";     tour wide-open Home CameraLab Bench CameraVideo
screen_text | grep -q 'text="Camera speed"' || { echo "::error::No list beside the open page on a wide foldable"; fail=1; }
shape 1248x1972 420;                                    tour wide-cover Home CameraVideo Bench
shape 1840x2208 420 "fold-[0,1104,1840,1104]-half-opened"; tour wide-tabletop CameraVideo CameraScore Home
shape 1080x2520 420 "fold-[0,1260,1080,1260]-half-opened"; tour flip-tabletop CameraVideo CameraScore
shape 2560x1600 320;                                    tour tablet Home Bench Inspector Volume
shape 1600x2560 320;                                    tour tablet-tall Home CameraVideo
shape 2400x1080 420;                                    tour sideways Home CameraVideo

# Shut the phone in the middle of a PF Volume run: the same run must carry on.
shape 1968x2184 420 "fold-[984,0,984,2184]-flat"; go Volume
tap "Start benchmark"; sleep 25; before=$(screen_text | grep -o '00:[0-9]* / 01:00' | head -1)
shape 1080x2520 420; sleep 6; after=$(screen_text | grep -o '00:[0-9]* / 01:00' | head -1); shot fold-during-run
echo "run clock: '$before' open, '$after' after folding"
b=$(echo "$before" | sed 's/^00:0*//; s/ .*//'); a=$(echo "$after" | sed 's/^00:0*//; s/ .*//')
if [ -n "$a" ] && [ "$a" -gt "${b:-0}" ]; then echo "ok: folding keeps the run"; else echo "::error::Folding ended the PF Volume run"; screen_text | head -20; fail=1; fi
crashed "folding during a run"

for f in /tmp/shots/*.png; do
  n=$(basename "$f" .png); out="$f"
  if command -v convert >/dev/null; then convert "$f" -resize 760x760 -quality 80 "/tmp/shots/$n.jpg" && out="/tmp/shots/$n.jpg"; fi
  echo "SHOT-BEGIN $n"; base64 -w 1000 "$out"; echo "SHOT-END $n"
done
exit $fail
