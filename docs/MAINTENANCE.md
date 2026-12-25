# Maintenance guide

## Publish a new version

1. In `app/build.gradle.kts` **and** `watch/build.gradle.kts` raise `versionCode` by one and set the same `versionName`. If the message between the two changes, raise `VERSION` in `Glance.kt`; then an old watch app asks for an update instead of showing nonsense.
2. `python tools/fresh.py`, then push to `main`. Wait until the workflow **App** is green.
3. Run `python tools/release.py` to see what would be published, then `python tools/release.py --publish`. It takes the tested app of that run, not a new build, and refuses if any test failed.
4. In the folder `site/`, commit and push `assets/release.json`.
5. Look at the landing page: version, size and date must be the new ones.

People get no automatic update. They download the app again from the landing page; it installs over the old one and keeps their data. The watch app is renewed with `tools/watch.ps1` (`docs/WATCH.md`).

## Live places and roads

About every two hours the workflow **Live data** in the public repository `nearly-there-app` (folder `data/`, explained in its README) takes the newest map changes, builds places and roads anew, compares them with the ones before, drives over them with the app's own code and publishes them. The app fetches them by itself. Nothing has to be done by hand, and it costs nothing, because that repository is public.

- **Is it running?** The [landing page](https://vikramma27.github.io/nearly-there-app/) says at the bottom from when the map is, and so does the app in Settings. When it is older than a day, look at the runs of **Live data**. GitHub writes to the owner when one fails. One failed run is no harm: the last good data stays, and the next run comes soon after.
- **When does it start?** Two clocks start it. One is GitHub's own timer, every half hour, which did not start anything in its first four and a half hours. The other is the workflow **Clock**: it waits an hour without using a machine (the wait timer of the environment `later`, under Settings > Environments), then starts its next round and **Live data**. The first step of **Live data**, `due`, looks at the age of the data and ends there if it is still new, so most runs take only seconds. It also starts **Clock** again if that has stopped.
- **The data gets old and nothing runs?** Open **Clock** under Actions in `nearly-there-app` and press *Run workflow*. If it says that the environment has no wait timer, set that to 60 minutes first.
- **"Too much has changed":** `gate.py` stops when suddenly many places or roads are gone. Look at what it says. If the change is real, such as a big clean-up of the map, raise the limit in `gate.py` for that one run.
- **Something is wrong on the map:** correct it at openstreetmap.org. The app has it a few hours later.
- **After a change of the engine** that concerns the files or the directions: take `check.jar` from the newest **Engine tests** run on `main` and put it into `data/`. If the format of a file changes, old apps must still find their files: publish the new kind under new names and leave `v` in `live.json` as it is.
- **Before a new version:** `python tools/fresh.py` puts the newest data into the app, for phones that are offline at the first start.

## Checked places

- **Check more places:** add an entry to the city's file in `data/checked/` of `nearly-there-app`, with the official page as `source` and the date as `day`. Only places that exist in OpenStreetMap can be added. A missing place is first added at openstreetmap.org, with the pin at its entrance. `salem-missing.json` lists good ones.
- **Verified in person:** someone stands at the entrance and compares the pin. Then set `"visited": "2027-01-31"` in the entry.
- Never invent a place, time, price or coordinate. Unknown stays empty.
- Checks grow old. The label disappears by itself after a year, or as soon as the name on the map changes. Look at each city again before that.

## The live map

`app/src/main/assets/map.json` is the style of the night city: colours, widths of roads, which names are shown from which zoom. The streets themselves come from OpenFreeMap's `planet` tiles. The names are drawn by the app (`label` in `Maps.kt`), because the map library cannot join Tamil letters. A name in a style is an `icon-image` such as `S|Anna Salai`; the letter before the bar says how it looks: `S` street, `P` part of a city, `T` town, `W` water, `B` street in the 3D picture.

## Free limits

| Limit | What happens | What to do |
|---|---|---|
| 100 phones connected at once | the app says the service is busy; places still work | nothing; it passes |
| 10 GB a month from the database | Firebase stops the database until the next month | nothing may be bought; meetups are out until then |
| 360 MB a day from the invite page | the page stops until the next day; codes can still be typed | nothing |
| Live data on GitHub | no limit on size or downloads of release files, but no promise | the app keeps what it has and says how old it is |
| Map pictures (OpenFreeMap) | no limit, but no promise | the app shows positions without the map |

One look a month at the Firebase console (Usage) is enough. Never add a payment card.

## If something is wrong

| What | Look here |
|---|---|
| Nobody can join | Firebase console: is the database over its limit? Has someone changed the rules? `npx firebase-tools@15 deploy --only database` puts back the tested ones |
| Google sign-in fails | SHA-1 of the signing key in the Firebase app settings; `GOOGLE_WEB_CLIENT` secret |
| Links open the page, not the app | `/.well-known/assetlinks.json` must hold the SHA-256 of the signing key |
| Sharing stops on one brand of phone | Settings in the app, "If sharing stops by itself" |

## Dates to remember

- **2027:** Google wants every app outside the Play Store to be registered by a verified developer, also in India at some point. The free way is "limited distribution" for up to 50 phones. Only the owner can do this, with their own Google account.
- **Every August:** Android gets a new version. Raise `targetSdk`, run all tests on the new phone image, and read what changed for location and foreground services.
- When the code repository goes private, GitHub gives a limited number of free minutes a month. One full test run uses about 75, with the drive of phone and watch. Run only what is needed then.
