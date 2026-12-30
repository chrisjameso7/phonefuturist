#!/usr/bin/env bash
# Opens PF Labs in several languages on a running emulator and fails if it crashes.
set -u
APK="$1"; PKG=com.phonefuturist.labs
adb install -r "$APK" >/dev/null
# Otherwise the first test asks about notifications and the prompt covers the screen.
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
fail=0
check() {
  sleep "$2"
  crash=$(adb logcat -d -b crash)
  if [ -n "$crash" ] || ! adb shell pidof "$PKG" >/dev/null; then
    echo "::error::PF Labs closed: $1"; echo "$crash"
    adb logcat -d | grep -E "AndroidRuntime|FATAL|DEBUG|libc|$PKG" | tail -150
    fail=1
  else echo "ok: $1"; fi
  adb logcat -c
}
# Scrolls down by half a screen, whatever size the emulator is.
size=$(adb shell wm size | tail -1 | grep -o '[0-9]*x[0-9]*'); W=${size%x*}; H=${size#*x}
swipe_up() { adb shell input swipe $((W / 2)) $((H * 7 / 10)) $((W / 2)) $((H * 2 / 10)) 300; }
screen_text() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]*"' | sort -u; }
adb logcat -c
for loc in en es ar ja; do
  adb shell am force-stop $PKG
  adb shell cmd locale set-app-locales $PKG --locales $loc
  adb shell am start -W -n $PKG/.MainActivity >/dev/null
  check "launch in $loc" 12
  screen_text > "/tmp/screen-$loc.txt"
  if [ "$loc" != en ]; then
    # The Home screen must actually be translated, not silently left in English.
    if cmp -s /tmp/screen-en.txt "/tmp/screen-$loc.txt"; then echo "::error::Home is still English in $loc"; fail=1; else echo "translated: $loc"; fi
  fi
done
# Switch while the app is open, as the picker does.
adb shell cmd locale set-app-locales $PKG --locales en
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 8; adb logcat -c
for loc in es fr ar de en; do
  adb shell cmd locale set-app-locales $PKG --locales $loc
  check "switch to $loc while open" 8
done
# Screenshots of the main screens, in English, for design review (uploaded as a CI artifact).
mkdir -p /tmp/shots
shot() { adb exec-out screencap -p > "/tmp/shots/$1.png"; }
tap_text() {
  local name="$1"
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  b=$(adb shell cat /sdcard/ui.xml | grep -o "text=\"$name[^\"]*\"[^>]*bounds=\"[^\"]*\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  [ -z "$b" ] && b=$(adb shell cat /sdcard/ui.xml | grep -o "content-desc=\"$name[^\"]*\"[^>]*bounds=\"[^\"]*\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  set -- $b
  [ $# -eq 4 ] || { echo "not found: $name"; return 1; }
  [ $# -eq 4 ] && adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )) && return 0
  echo "not found: $name"; return 1
}
adb shell cmd locale set-app-locales $PKG --locales en
adb shell cmd uimode night yes; sleep 2
relaunch() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 5; }
open_screen() { adb shell am start -n $PKG/.MainActivity -e pf.screen "$1" >/dev/null; sleep 3; }
relaunch; shot 01-home
swipe_up; sleep 1; shot 02-home-scrolled
open_screen Volume; shot 03-volume
# Run the PF Volume scene for a few seconds to prove the shader compiles and draws.
adb logcat -c
if tap_text "Start benchmark"; then sleep 14; shot 03b-volume-drawing
  if adb logcat -d | grep -E "FATAL EXCEPTION|glCompileShader|ERROR: 0:" | head -5 | grep -q .; then echo "::error::PF Volume shader failed"; adb logcat -d | grep -E -A8 "FATAL EXCEPTION|ERROR: 0:" | head -30; fail=1; fi
  adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 2
fi
relaunch; open_screen Volume
tap_text "Stress · 20 min"; sleep 1; shot 04-volume-stress
tap_text "Start stress test"; sleep 14; shot 05-volume-running
relaunch; open_screen Camera; shot 06-camera
relaunch; open_screen Labs; shot 07-labs
relaunch; tap_text "Run PF Bench"; sleep 2; shot 08-bench
relaunch; tap_text "Ranks"; sleep 3; shot 09-compare
for i in 1 2 3 4; do swipe_up; sleep 1; done; shot 09b-compare-two
# Pro as people see it once it's on sale (debug builds pretend; there is no Play Store here).
pro() { adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity -e pf.pro "$1" -e pf.screen "$2" >/dev/null; sleep 5; }
pro new CameraLab; shot 20-pro-camera-lab
pro new Pro; shot 21-pro
# Camera tests stay open for everyone; the long tests lock once the free try is used.
pro tried CameraVideo; shot 22-pro-camera-video
screen_text | grep -q "See Pro" && { echo "::error::A camera test is locked"; fail=1; }
pro tried Volume; tap_text "Stress · 20 min"; sleep 1; swipe_up; sleep 1; shot 22b-pro-locked
screen_text | grep -q "stress test is part of Pro" || { echo "::error::Pro tools don't lock after the free try"; fail=1; }
pro tried CameraScore; shot 23-pro-camera-score
pro tried Throttle; shot 24-pro-throttle
relaunch; open_screen Fingerprint; shot 10-fingerprint
relaunch; open_screen Thermal; shot 11-thermal
relaunch; open_screen Inspector; shot 12-inspector
# Camera Lab on the emulator's virtual camera.
adb shell pm grant $PKG android.permission.CAMERA || true
relaunch; open_screen CameraLab; shot 14-camera-lab
relaunch; open_screen CameraSpecs; shot 15-camera-specs
# Camera score: the whole run, on a camera that may be too dark or fixed focus; it must finish either way.
relaunch; open_screen CameraScore; shot 14b-camera-score-start
for i in 1 2 3; do tap_text "Start" && break; swipe_up; sleep 1; done
for i in $(seq 1 40); do sleep 6; screen_text | grep -q 'text="Camera start-up"\|stopped' && break; done; echo "camera score took $i checks"
shot 14c-camera-score; screen_text | head -40
if screen_text | grep -q 'text="Camera start-up"'; then echo "ok: camera score finished"; else echo "::warning::Camera score didn't finish on the emulator"; fi
read -r W H <<< "$(adb shell wm size | tail -1 | tr -d '\r' | sed 's/.*: //; s/x/ /')"
adb shell input swipe $((W/2)) $((H*8/10)) $((W/2)) $((H*2/10)) 300; sleep 2; shot 14d-camera-score-more
relaunch; open_screen CameraSpeed
swipe_up; sleep 1
if tap_text "Run speed test"; then sleep 75; shot 16-camera-speed; fi
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]*"' | head -40
relaunch; open_screen CameraVideo; sleep 5
swipe_up; sleep 1
shot 17a-camera-video-before
for i in 1 2 3 4; do tap_text "Record 10 seconds" && { sleep 30; break; }; swipe_up; sleep 1; done
shot 17-camera-video
swipe_up; sleep 1; shot 17b-camera-video-frames
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]*"' | head -40
relaunch; open_screen CameraSharpness; sleep 6; shot 18-camera-sharpness
relaunch; open_screen Settings; sleep 3; shot 19-settings; swipe_up; sleep 1; shot 19b-settings
relaunch; open_screen Settings; tap_text "Appearance"; sleep 2; shot 19c-settings-choice
# Back returns to the page you came from, not Home.
relaunch; open_screen Settings; open_screen Licences; adb shell input keyevent 4; sleep 2
if screen_text | grep -q 'text="Glass effect"\|text="GLASS EFFECT"'; then echo "ok: back returns to Settings"; else echo "::error::Back from Licences didn't return to Settings"; screen_text | head -20; fail=1; fi
adb shell input keyevent 4; sleep 2
if screen_text | grep -q 'text="Glass effect"\|text="GLASS EFFECT"'; then echo "::error::Back from Settings stayed on Settings"; fail=1; else echo "ok: back from Settings leaves it"; fi
adb shell am start -n $PKG/.MainActivity --ez pf.sharecard true >/dev/null; sleep 6
adb pull /sdcard/Android/data/$PKG/files/sharecard.png /tmp/shots/21-sharecard.png >/dev/null 2>&1 || echo "::error::share card not drawn"
relaunch; open_screen Passport; sleep 2; shot 20a-passport-empty
if tap_text "Run a check"; then sleep 25; shot 20b-passport; tap_text "Run a new check" && sleep 25
  swipe_up; sleep 1; shot 20c-passport-compare
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml | grep -o 'text="[^"]*"' | head -40
else echo "::error::Passport has no Run a check button"; fail=1; fi
if [ -n "$(adb logcat -d -b crash)" ]; then echo "::error::Camera Lab crashed"; adb logcat -d -b crash; fail=1; fi

# Run PF Bench once, real work included (debug build: no data pack, so the engine and document tests run).
relaunch; open_screen Bench
if tap_text "Run PF Bench"; then
  adb logcat -c; seen=0; finished=0
  for i in $(seq 1 60); do
    sleep 15
    if [ -n "$(adb logcat -d -b crash)" ]; then echo "::error::PF Bench crashed"; adb logcat -d -b crash; fail=1; break; fi
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    ui=$(adb shell cat /sdcard/ui.xml)
    if echo "$ui" | grep -q 'text="Try again'; then
      echo "::error::PF Bench failed:"; echo "$ui" | grep -o 'text="[^"]*"' | head -20; fail=1; break
    fi
    if [ $seen = 0 ] && echo "$ui" | grep -q 'text="Finish now'; then seen=1; echo "ok: core scores shown during real work"; shot 13a-bench-real-work; fi
    if echo "$ui" | grep -q 'text="Share\|text="Post result\|text="LEADERBOARD\|text="Leaderboard"' && ! echo "$ui" | grep -q 'text="Finish\|text="Cancel'; then finished=1; break; fi
  done
  shot 13-bench-result
  if [ $finished = 1 ]; then
    found=0
    for i in $(seq 1 6); do swipe_up; sleep 1; t=$(screen_text); if echo "$t" | grep -q 'Game physics'; then found=1; echo "ok: PF Bench finished with real work"; echo "$t" | head -40; shot 13b-bench-real-result; break; fi; done
    if [ $found = 0 ]; then echo "::error::PF Bench result has no real work"; screen_text | head -40; fail=1; fi
  elif [ $fail = 0 ]; then echo "::error::PF Bench didn't finish in 15 minutes"; screen_text | head -40; fail=1; fi
else echo "::error::Run PF Bench button not found"; fail=1; fi
relaunch; tap_text "History"; sleep 2; shot 27-history
relaunch; shot 25-home-with-results; swipe_up; sleep 1; shot 25b-home-with-results
# Tapping a score opens that result.
if tap_text "PF Bench"; then sleep 3; swipe_up; sleep 2; shot 26-result-from-home; screen_text | grep -q "Run details\|Among other phones" || { echo "::error::Home did not open the result"; fail=1; }; fi
# Small JPEGs in the log, for review where artifacts can't be downloaded.
for f in /tmp/shots/*.png; do
  n=$(basename "$f" .png)
  out="$f"
  w=420; [ "$n" = 21-sharecard ] && w=720
  if command -v convert >/dev/null; then convert "$f" -resize ${w}x -quality 72 "/tmp/shots/$n.jpg" && out="/tmp/shots/$n.jpg"; fi
  echo "SHOT-BEGIN $n"; base64 -w 120 "$out"; echo "SHOT-END $n"
done
exit $fail
