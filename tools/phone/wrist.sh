#!/bin/bash
# The phone is already running. This starts a watch beside it and joins the two by a cable, because watches cannot be paired on GitHub.
set -e
T="$ANDROID_HOME/cmdline-tools/latest/bin"; I="system-images;android-34;android-wear;x86_64"
yes | "$T/sdkmanager" --install "$I" > /dev/null
echo no | "$T/avdmanager" create avd -n watch -k "$I" -d wearos_large_round --force > /dev/null
"$ANDROID_HOME/emulator/emulator" -avd watch -port 5556 -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -no-snapshot -memory 1536 -cores 2 > watch.log 2>&1 &
adb -s emulator-5556 wait-for-device
for i in $(seq 1 150); do [ "$(adb -s emulator-5556 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
export ANDROID_SERIAL=emulator-5554
python3 tools/phone/drive.py apk/app-trial.apk pictures; R=$?
adb -s emulator-5556 emu kill || true
exit $R
