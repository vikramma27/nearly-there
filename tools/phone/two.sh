#!/bin/bash
# The first phone is already running. This starts a second one beside it, then lets the two meet.
set -e
T="$ANDROID_HOME/cmdline-tools/latest/bin"
echo no | "$T/avdmanager" create avd -n second -k "system-images;android-$1;$2;x86_64" -d pixel_4 --force > /dev/null
"$ANDROID_HOME/emulator/emulator" -avd second -port 5556 -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -no-snapshot -memory 2048 -cores 2 > second.log 2>&1 &
adb -s emulator-5556 wait-for-device
for i in $(seq 1 150); do [ "$(adb -s emulator-5556 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb -s emulator-5556 shell settings put global $s 0; done
python3 tools/phone/two.py apk/app-release.apk pictures emulator-5554 emulator-5556
adb -s emulator-5556 emu kill || true
