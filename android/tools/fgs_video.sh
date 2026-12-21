#!/usr/bin/env bash
# Records the foreground-service demo for Play Console: start PF Bench, leave the app, show the
# progress notification, tap it to come back, let the run finish.
set -u
APK="$1"; PKG=com.phonefuturist.labs
adb install -r "$APK" >/dev/null
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell cmd locale set-app-locales $PKG --locales en
adb shell cmd uimode night yes
adb shell settings put system show_touches 1
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  b=$(adb shell cat /sdcard/ui.xml | grep -o "text=\"$1[^\"]*\"[^>]*bounds=\"[^\"]*\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  set -- $b
  [ $# -eq 4 ] && adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
}
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 6
adb shell am start -n $PKG/.MainActivity -e pf.screen Bench >/dev/null; sleep 3

adb shell screenrecord --bit-rate 6000000 --time-limit 175 /sdcard/fgs-demo.mp4 &
REC=$!
sleep 3
tap_text "Run PF Bench" || echo "Run button not found"
sleep 10
adb shell input keyevent KEYCODE_HOME          # leave the app: the test keeps running
sleep 5
adb shell cmd statusbar expand-notifications   # the progress notification
sleep 12
tap_text "PF Bench" || adb shell input keyevent KEYCODE_BACK   # tap it to go back to the test
sleep 4
# Let the run finish (or the recording run out), then show the notification has gone.
for i in $(seq 1 30); do
  adb shell dumpsys notification --noredact | grep -q "com.phonefuturist.labs.*id=1 " || break
  sleep 5
done
sleep 4
adb shell cmd statusbar expand-notifications; sleep 5
adb shell cmd statusbar collapse; sleep 2
kill -INT $REC 2>/dev/null; wait $REC 2>/dev/null; sleep 3
mkdir -p /tmp/video
adb pull /sdcard/fgs-demo.mp4 /tmp/video/pf-labs-foreground-service-demo.mp4
ls -la /tmp/video
