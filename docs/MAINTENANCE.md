# Maintenance guide

## Publish a new version

1. In `app/build.gradle.kts` **and** `watch/build.gradle.kts` raise `versionCode` by one and set the same `versionName`. If the message between the two changes, raise `VERSION` in `Glance.kt`; then an old watch app asks for an update instead of showing nonsense.
2. Push. Wait until the workflow **App** is green.
3. Run `python tools/release.py` to see what would be published, then `python tools/release.py --publish`. It takes the tested app of that run, not a new build, and refuses if any test failed.
4. In the folder `site/`, commit and push `assets/release.json`.
5. Look at the landing page: version, size and date must be the new ones.

People get no automatic update. They download the app again from the landing page; it installs over the old one and keeps their data. The watch app is renewed with `tools/watch.ps1` (`docs/WATCH.md`).

## Venues

- **New map data:** run the workflow **Map data**, download its artifacts, and put them into `app/src/main/assets/`: `roads-all.ntr`, `roads-main.ntr`, `guide.ntr` and `venues.json` always together, because they come from the same day. `forks.tsv` goes into `engine/src/test/resources/`. Then the engine tests drive over every flyover fork of the five cities again. The online checks in `tools/data/checked/` are put on top by themselves. Do this about twice a year.
- **Check more places:** add an entry to the city's file in `tools/data/checked/` with the official page as `source`. Only places that exist in OpenStreetMap can be added. A missing place is first added at openstreetmap.org, with the pin at its entrance. `salem-missing.json` lists good ones.
- **Verified in person:** someone stands at the entrance and compares the pin. Then set `"visited": "2027-01-31"` in the entry.
- Never invent a place, time, price or coordinate. Unknown stays empty.
- Checks grow old. Look at each city again after 12 months.

## The live map

`app/src/main/assets/map.json` is the style of the night city: colours, widths of roads, which names are shown from which zoom. The streets themselves come from OpenFreeMap's `planet` tiles. The names are drawn by the app (`label` in `Maps.kt`), because the map library cannot join Tamil letters. A name in a style is an `icon-image` such as `S|Anna Salai`; the letter before the bar says how it looks: `S` street, `P` part of a city, `T` town, `W` water, `B` street in the 3D picture.

## Free limits

| Limit | What happens | What to do |
|---|---|---|
| 100 phones connected at once | the app says the service is busy; places still work | nothing; it passes |
| 10 GB a month from the database | Firebase stops the database until the next month | nothing may be bought; meetups are out until then |
| 360 MB a day from the invite page | the page stops until the next day; codes can still be typed | nothing |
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
