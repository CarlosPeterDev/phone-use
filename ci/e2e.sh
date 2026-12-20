#!/usr/bin/env bash
# Runs on an emulator: installs the development build, takes real screenshots, and has the agent do a
# task against ci/mock_ai.py, including an approval.
set -euo pipefail
PKG=dev.carlospeter.phoneuse.dev
ACTIVITY=$PKG/dev.carlospeter.phoneuse.MainActivity
mkdir -p out/screenshots
# A slow CI emulator can show a system "not responding" box over the launcher; hide such boxes so they cannot block the test.
adb shell settings put global hide_error_dialogs 1 || true
adb shell input keyevent KEYCODE_HOME || true
trap 'adb logcat -d -v brief PhoneUse:V PhoneUseTest:V AndroidRuntime:E ActivityManager:W "*:S" | tail -400 > out/logcat.txt || true' EXIT

shot() { sleep "${2:-3}"; adb exec-out screencap -p > "out/screenshots/$1.png"; }
send() { adb shell "am broadcast -a dev.carlospeter.phoneuse.TEST -p $PKG $1" >/dev/null; }
status() { send "--es status x"; sleep 2; adb logcat -d -s PhoneUseTest:I | grep -o 'status=.*' | tail -1; }
open() { adb shell am start -W -n "$ACTIVITY" --es screen "$1" >/dev/null; }
settings() {
  cat > /tmp/settings.json <<JSON
{"models":{"providers":[{"id":"mock","kind":"COMPATIBLE","name":"Test provider","url":"http://10.0.2.2:8080/v1","enabled":true,
 "models":[{"id":"mock-model","tools":true,"vision":true,"tier":"STRONG"}]}]},
 "ui":{"onboarded":$1,"checkUpdates":false,"theme":"dark","mode":"REAL"}}
JSON
  adb push /tmp/settings.json /data/local/tmp/settings.json >/dev/null
  adb shell run-as $PKG mkdir -p files
  adb shell run-as $PKG cp /data/local/tmp/settings.json files/settings.json
}

python3 ci/mock_ai.py > out/mock.txt 2>&1 &
adb install -r dist/*-dev.apk
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell settings put system screen_off_timeout 600000

settings false
open home; shot onboarding 6
adb shell am force-stop $PKG
settings true
# Turned on once the app is running, after the last force-stop, which would switch it off again.
open home; sleep 5
ensure_bound() {
  bound=""
  # The emulator sometimes ignores the first switch-on, so it is switched off and on once more if needed.
  for attempt in 1 2 3; do
    adb shell settings put secure enabled_accessibility_services $PKG/dev.carlospeter.phoneuse.device.ScreenService
    adb shell settings put secure accessibility_enabled 1
    for _ in $(seq 1 15); do
      adb shell dumpsys accessibility > out/accessibility.txt
      if grep -q 'Bound services:{Service\[label=PhoneUse' out/accessibility.txt; then bound=yes; break; fi
      sleep 2
    done
    test -n "$bound" && break
    echo "attempt $attempt: not bound, retrying"
    adb shell settings put secure enabled_accessibility_services ""
    adb shell settings put secure accessibility_enabled 0
    sleep 3
  done
  grep -E 'Bound services|Enabled services|Binding services|Crashed services' out/accessibility.txt || true
}
ensure_bound
test -n "$bound" || { adb logcat -d | grep -iE 'phoneuse|accessib' | tail -60; echo "Screen control did not connect"; exit 1; }

open home; shot home 6
adb shell dumpsys accessibility > out/accessibility-later.txt
grep -E 'Bound services|Enabled services|Crashed services' out/accessibility-later.txt || true
echo "app process: $(adb shell pidof $PKG || true)"
adb logcat -d -s PhoneUse:V | tail -20
for page in providers permissions device files display background about settings setup free flow local; do open "$page"; shot "$page"; done

open home; sleep 2
# Android occasionally drops the service on the emulator; make sure it is on before the task.
adb shell dumpsys accessibility | grep -q 'Bound services:{Service\[label=PhoneUse' || ensure_bound
send "--es request 'Open Settings and show the network page'"
waiting=""
for _ in $(seq 1 30); do
  line=$(status || true); echo "$line"
  case "$line" in *waiting=true*) waiting=yes; break ;; *FAILED*|*COMPLETED*) break ;; esac
  sleep 1
done
test -n "$waiting" || { echo "The agent never asked for approval"; exit 1; }
sleep 2
adb shell dumpsys notification --noredact > /tmp/notifications.txt
grep -q 'Allow this?' /tmp/notifications.txt || { echo "No approval notification was posted"; exit 1; }
adb shell cmd statusbar expand-notifications
shot approval 3
adb shell cmd statusbar collapse
sleep 2
send "--ez approve true"
for _ in $(seq 1 30); do
  line=$(status || true); echo "$line"
  case "$line" in *FAILED*|*COMPLETED*) break ;; esac
  sleep 1
done
echo "$line" > out/result.txt
shot after-task 1
open home; shot chat 4
open history; shot history

# Second task: the extra tools, driven through the real agent. fetch_url to a private http address must be refused.
send "--es request 'TOOLS-CHECK run the extra tools'"
for _ in $(seq 1 40); do
  tl=$(status || true); echo "$tl"
  case "$tl" in *FAILED*|*COMPLETED*|*PAUSED*) break ;; *waiting=true*) send "--ez approve false" ;; esac
  sleep 1
done
echo "$tl" > out/tools-result.txt
case "$tl" in *COMPLETED*) echo "Extra tools passed" ;; *) echo "Extra tools did not complete: $tl"; exit 1 ;; esac

# The on-device engine's native library must load here (a missing model has to fail cleanly).
send "--ez engineprobe true"; sleep 6
probe=$(adb logcat -d -s PhoneUseTest:I | grep -o 'engineprobe=.*' | tail -1); echo "$probe"
case "$probe" in *UnsatisfiedLinkError*|*NoClassDefFoundError*|"") echo "On-device engine library did not load: $probe"; exit 1 ;; esac
open free; sleep 8; shot free-loaded
open display; sleep 12; shot display-live
if adb logcat -d | grep -A20 'FATAL EXCEPTION' | grep -q "$PKG"; then echo "The app crashed"; exit 1; fi
case "$line" in *COMPLETED*) echo "End-to-end task passed" ;; *) echo "Task did not complete: $line"; exit 1 ;; esac
