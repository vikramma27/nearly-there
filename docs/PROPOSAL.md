# Proposal

Status: **approved by the owner on 25 December 2026**, with the name changed to **Nearly There** (see section 2).
Limits re-checked on 25 December 2026. "Estimate" marks my own arithmetic, not a provider's figure.

## 1. Findings that change the plan

| # | Finding | What I propose |
|---|---|---|
| 1 | On GitHub Free, making a repo private automatically unpublishes its Pages site. People without access to a private repo should not expect to download its releases either. The PRD's last step would take down the landing page and the app download. | Two repos, as with `nuhuh` and `nuhuh-app`: the code repo goes private at the end, a small site repo stays public with the landing page and APK. |
| 2 | openrouteservice's terms prohibit transmitting personal data; an exact start point may count. All users would share 500 matrix calls a day through a key that can be pulled out of the APK, and repeated overuse can get the account removed. | Work out travel times on the phone from a road file built from OpenStreetMap. No key, no quota, works offline, and start points never go to a routing company. |
| 3 | Google's page says verification expands globally "in 2027". It gives no month and does not mention India. The PRD says January 2027. | Plan for it at any time in 2027. Register the limited account early. |
| 4 | The limited account covers 50 authorised devices. Once verification applies in India, anyone else must use Google's advanced install flow, which includes a one-day wait. | The landing page explains this honestly. Nothing in the app can remove it for free. |
| 5 | I cannot stand at an entrance and check a venue. "Verified" must mean something true. | Two honest labels: "Checked online" with sources and date, and "Verified" only after a person has been there. |
| 6 | India's DPDP Act treats under-18s as children and restricts tracking them. Students are named as typical users. | An 18+ confirmation at first start. To be re-read against the Act before release. |
| 7 | OpenFreeMap requires the person integrating it to be 18 or older. | Assumes the owner is. |

## 2. Identity: Nearly There

The owner asked for English words, so the first three directions (Vandhutten, Naduvula, Sandhi) were dropped. The second round offered Nearly There, Samewhere and Bothways. The owner chose Nearly There.

- **Idea:** "nearly there" is what everyone texts before they have left home. The app shows the truth, kindly.
- **Logo and icon:** a speech bubble whose tail is a map pin, landing on a green dot. Two dots inside: two people.
- **Colour:** night ink `#17153B`, bus-board yellow `#FFC93C`, vermilion `#E8452C`, arrival green `#1F9D6B`.
- **Type:** Anek Tamil and Anek Latin. One family drawn for both scripts, open licence.
- **Motion:** two dots travel, slow down, and land. Everything else stays still.
- **Voice:** a dry, warm friend. "Kavin says 5 minutes. The map says 18."

No app with this name showed up in a Play Store search for India. This is a quick search, not a trademark check.

## 3. Design principles

1. **Say what is true, including doubt.** Every ETA, opening hour and position shows how sure it is. *Why: the owner's first complaint was inaccurate listings.*
2. **Both sides at once.** Two people's times are always shown together, the same size. *Why: fairness you can see needs no explaining.*
3. **One decision per screen.** *Why: it is used standing at a bus stop, one-handed, in sunlight.*
4. **Sharing is loud, stopping is one tap.** *Why: live location is the most sensitive data here.*
5. **Tamil is drawn first.** Layouts are sized for Tamil text, then English. *Why: Tamil words run longer; fitting them later causes clipping.*
6. **It still works when a service does not.** *Why: free services give no uptime promise.*

## 4. Stack

| Need | Choice | Free limit | When it is hit | Terms |
|---|---|---|---|---|
| App | Kotlin, Jetpack Compose, Android 8.0+ | None | n/a | Open source |
| Sign-in | Firebase Auth: guest first, Google later on the same account | 50,000 monthly users; no card | Saved meetups still open; new sign-ins wait | https://firebase.google.com/pricing |
| Live data | Firebase Realtime Database | 100 connections, 1 GB stored, 10 GB a month down | Connections: "service is busy", venues still work. Data: Firebase shuts it off for the rest of the month and the app says so | https://firebase.google.com/docs/projects/billing/firebase-pricing-plans |
| Invite link page | Firebase Hosting | 10 GB stored, 360 MB a day | The typed code still works in the app | https://firebase.google.com/pricing |
| Landing page | GitHub Pages, public site repo | 1 GB site, 100 GB a month (soft) | Page may slow or pause; installed apps are unaffected | https://docs.github.com/en/pages/getting-started-with-github-pages/github-pages-limits |
| APK download | GitHub Releases, public site repo | Under 2 GB a file, no bandwidth limit stated | n/a | https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases |
| Map | MapLibre with OpenFreeMap tiles | No key, no request limit; no uptime promise | Saved tiles, then a plain list and distance view | https://openfreemap.org/tos/ |
| Travel times | Road file on the phone, from OpenStreetMap | None: runs on the phone | n/a | https://www.openstreetmap.org/copyright |
| Venues | File on the phone: checked list first, OpenStreetMap second | None: ships with the app | n/a | https://www.openstreetmap.org/copyright |
| Build and test | GitHub Actions with its Android emulator | Free on public repos; $12 a month of use on private, about 2,000 Linux minutes (estimate) | Builds wait for next month | https://docs.github.com/en/billing/concepts/product-billing/github-actions |

Every service sits behind an interface, so openrouteservice or another can be added later.

### Cost

| Item | Cost |
|---|---|
| Services above | ₹0 |
| Domain, store fee, fonts, icons | ₹0 (none bought; open licences only) |
| Google limited distribution account | ₹0 |
| **Total to build, run and maintain** | **₹0** |

### Trade-offs to know

- **No live traffic.** Neither the road file nor openrouteservice has it. ETAs use typical speeds by road type and are labelled as estimates. Two-wheeler and bus times are estimates by design.
- **App size.** The road file adds to the download. I have not measured it yet; it is the first thing to build and test. If all roads are too large, I keep main roads everywhere and full detail in the five launch cities.
- **100 connections** is roughly 50 meetups at the same moment (estimate). The app connects only while a meetup is open.
- **Alerts** come from the running trip notification. If the phone kills the app, no alert can arrive.

## 5. How the sensitive part works

- Each person can write only their own position. There is no write access on the whole meetup.
- Rules check the server's clock, so reads stop at expiry even if nobody deletes anything.
- The server is told in advance to remove a position when that phone disconnects. The friend's phone keeps the last point on its own screen and shows its age.
- An invite holds one place. Taking it is an atomic write, so a third person is always refused.
- One confirmed coordinate is stored and passed unchanged to the navigation app.

## 6. Build phases

Each phase ends with its tests passing on GitHub Actions. Nothing is built or emulated on the owner's PC.

| Phase | Result | Covers |
|---|---|---|
| 0 | Repos, signing key kept out of the code, build and test pipeline | |
| 1 | Venue and road files for Tamil Nadu; ranking engine | R3, R4, R13, E16–E18, E21–E23, A2 |
| 2 | Screen designs with loading, empty, error and offline states | E27 |
| 3 | Sign-in, create, invite, join, cancel, leave; database rules | R1, R2, R10, E10–E15, E20, E24, A1, A7 |
| 4 | Suggestions, likes, confirm, reopen, search in Tamil and Tanglish | R5, R6, R11, R12, E19 |
| 5 | Live trip, alerts, arrival, navigation hand-off | R7–R9, E1–E9, E25, E26, A3, A4, A6 |
| 6 | Landing page and invite page | E11 |
| 7 | Every edge case end to end on GitHub's Android phones, fixes | A5 and A8 deferred by the owner |
| 8 | Signed APK, setup guide, maintenance guide; code repo made private | |

## 7. What only the owner can do

1. Approve the name, then this proposal.
2. Create the free Firebase project and accept Google's terms.
3. Open Google's limited distribution account (needs 2-Step Verification and a payments profile).
4. Keep a second copy of the signing key.
5. Report bugs from real use. The owner chose to finish testing on GitHub's Android phones.

## 8. Assumptions, unless the owner says otherwise

- All the 18 December defaults stay: two people, guest or Google, English and Tamil, Android 8.0 or later.
- Launch means the five cities have checked venues. The rest of Tamil Nadu works from OpenStreetMap, labelled "unverified".
- No analytics or crash tracking service. Since 1.2.0 the app adds to anonymous totals in its own database (`MAINTENANCE.md`). A person can choose to share a log file.
