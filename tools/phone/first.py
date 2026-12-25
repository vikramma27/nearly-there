"""Opens the real, signed app on GitHub's Android phone, uses it like a person and takes pictures.

usage: python3 first.py app.apk picture_dir
"""
import subprocess
import sys
import time

from phone import APP, Phone

APK, OUT = sys.argv[1:]
p = Phone(pictures=OUT)
print(p.adb("install", "-r", APK).strip())
p.adb("logcat", "-c")

p.fresh()
p.see("Nearly There")
p.picture("welcome")
p.tap("Continue")
p.see("Enter a name first")
p.see("only for people aged 18")
p.picture("welcome-errors")
p.start_as("Meena")
p.see("Hello, Meena")
p.sh("am force-stop " + APP)
p.open()
p.see("Hello, Meena")
print("ok: name and age are asked, checked and remembered")

p.start_as("Meena", night=True, font="1.5")
p.see("Hello, Meena")
p.picture("home-dark-large")
p.tap("Start a meetup")
p.picture("create-dark-large")
if p.sdk >= 33:
    p.fresh(font="1.3", tamil=True)
    p.see("தொடரவும்")
    p.picture("welcome-tamil-large")
else:
    p.fresh()
    p.tap("தமிழ்")
    p.see("தொடரவும்")
    p.picture("welcome-tamil")
print("ok: Tamil")

# Someone who has the published version gets this one. The name and all settings must still be there.
OLD = "https://github.com/vikramma27/nearly-there-app/releases/latest/download/nearly-there.apk"
if subprocess.run(["curl", "-sfL", "-m", "120", "-o", "old.apk", OLD]).returncode == 0:
    p.adb("uninstall", APP)
    print("published version:", p.adb("install", "old.apk").strip())
    old = p.sh(f"dumpsys package {APP} | grep -m1 versionName").strip()
    p.start_as("Meena")
    p.see("Hello, Meena")
    said = p.adb("install", "-r", APK)
    assert "Success" in said, said
    p.open()
    p.see("Hello, Meena")
    print(f"ok: installed over the published one ({old} -> {p.sh(f'dumpsys package {APP} | grep -m1 versionName').strip()}), the name is still there")
c = p.crash()
if c:
    print("\n".join(c[:40]))
    raise SystemExit("The app crashed")
print("ok: no crash")
