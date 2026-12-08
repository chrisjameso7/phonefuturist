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
adb logcat -c
for loc in en es ar ja; do
  adb shell am force-stop $PKG
  adb shell cmd locale set-app-locales $PKG --locales $loc
  adb shell am start -W -n $PKG/.MainActivity >/dev/null
  check "launch in $loc" 12
done
# Switch while the app is open, as the picker does.
adb shell cmd locale set-app-locales $PKG --locales en
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 8; adb logcat -c
for loc in es fr ar de en; do
  adb shell cmd locale set-app-locales $PKG --locales $loc
  check "switch to $loc while open" 8
done
exit $fail
