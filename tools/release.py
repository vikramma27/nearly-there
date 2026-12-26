"""Publishes the app that GitHub's phones have tested: the very same file, not a new build.

usage: python tools/release.py            shows what would be published
       python tools/release.py --publish  publishes it

Uses the GitHub login of this PC (gh). It only accepts the newest App run of the main branch, and only if every job of it passed.
"""
import datetime
import hashlib
import json
import pathlib
import re
import subprocess
import sys
import tempfile

CODE, SITE = "vikramma27/nearly-there", "vikramma27/nearly-there-app"
ROOT = pathlib.Path(__file__).resolve().parent.parent


def gh(*a):
    return subprocess.run(["gh", *a], check=True, capture_output=True, text=True, encoding="utf-8").stdout


run = json.loads(gh("run", "list", "-R", CODE, "--workflow", "app.yml", "--branch", "main", "--limit", "1", "--json", "databaseId,headSha,status,conclusion"))[0]
if (run["status"], run["conclusion"]) != ("completed", "success"):
    sys.exit(f"The newest App run {run['databaseId']} is {run['status']} {run['conclusion']}. Nothing published.")
jobs = json.loads(gh("run", "view", str(run["databaseId"]), "-R", CODE, "--json", "jobs"))["jobs"]
bad = [j["name"] for j in jobs if j["conclusion"] != "success"]
if bad:
    sys.exit(f"Not all jobs passed: {bad}. Nothing published.")

gradle = subprocess.run(["git", "show", run["headSha"] + ":app/build.gradle.kts"], cwd=ROOT, check=True, capture_output=True, text=True, encoding="utf-8").stdout
version = re.search(r'versionName = "([^"]+)"', gradle).group(1)
with tempfile.TemporaryDirectory() as d:
    gh("run", "download", str(run["databaseId"]), "-R", CODE, "-n", "apk", "-D", d)
    apk = pathlib.Path(d, "app-release.apk").rename(pathlib.Path(d, "nearly-there.apk"))
    size, digest = apk.stat().st_size, hashlib.sha256(apk.read_bytes()).hexdigest()
    watch = pathlib.Path(d, "watch-release.apk").rename(pathlib.Path(d, "nearly-there-watch.apk"))
    watch_digest = hashlib.sha256(watch.read_bytes()).hexdigest()
    today = datetime.date.today()
    info = {"version": version, "mb": round(size / 1e6), "date": f"{today.day} {today:%B %Y}", "sha256": digest, "watch": watch_digest, "watch_mb": round(watch.stat().st_size / 1e6)}
    print(json.dumps(info, indent=1), f"\nfrom run {run['databaseId']}, commit {run['headSha'][:7]}, {len(jobs)} jobs passed")
    if "--publish" not in sys.argv:
        sys.exit("Only looked. Add --publish to publish it.")
    gh("release", "create", "v" + version, str(apk), str(watch), "-R", SITE, "--title", "Nearly There " + version, "--notes", f"`nearly-there.apk` is for phones with Android 8 or later, `nearly-there-watch.apk` for Galaxy Watch 4 or later and other watches with Wear OS 3.\n\nSHA-256:\n`{digest}` nearly-there.apk\n`{watch_digest}` nearly-there-watch.apk")
    # The tests update from this copy, so that they do not count as downloads.
    gh("release", "upload", "published", str(apk), "-R", CODE, "--clobber")
    (ROOT / "site/assets/release.json").write_text(json.dumps(info), encoding="utf-8")
    print("Published. Now commit and push site/assets/release.json in the folder site/.")
