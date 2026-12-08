#!/usr/bin/env bash
# Opens PF Labs in several languages on a running emulator and fails if it crashes.
set -u
APK="$1"; PKG=com.phonefuturist.labs
adb install -r "$APK" >/dev/null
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
exit $fail
