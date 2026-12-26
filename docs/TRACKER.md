# Build tracker

Update this file whenever something changes. A box is ticked only when its test has passed, with a link to the run.

**Now:** version 1.2.0 for phone and watch is published (26 December 2026): [download](https://github.com/vikramma27/nearly-there-app/releases/latest), [page](https://vikramma27.github.io/nearly-there-app/). Twenty [promotion videos](https://github.com/vikramma27/nearly-there-app/releases/tag/videos-1) are made, with [texts to post](../promo/README.md).
**Being looked at:** once, a test phone said "Nearly There isn't responding" on the way from the directions back to the meetup (about 5 s, first attempt of the 1.2.0 run). Measured on the branch `freeze`.
**The numbers (owner's wish, 26 December):** [x] people, sign-ins, active people and finished meetups are counted once and on the right day ([phones](https://github.com/vikramma27/nearly-there/actions/runs/51918404507), jobs *tour* and *faults*), [x] nobody else reads them ([rules](https://github.com/vikramma27/nearly-there/actions/runs/51918405030)), [ ] the owner has signed in on the [page](https://nearly-there-app.web.app/numbers) (*owner*).
**Next:** the owner tries phone, watch and real flyovers (rows marked *owner*); then the code repository becomes private.

**The run behind 1.2.0:** [phones](https://github.com/vikramma27/nearly-there/actions/runs/51918404507) (17 jobs on commit a9eda47; the film and the drive passed only when repeated, the reasons are a doubled letter of the test phone and the freeze above).

**The run behind the ticks for 1.1:** [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254) (17 jobs on commit 33959fc, the published files come from this run), [rules](https://github.com/vikramma27/nearly-there/actions/runs/51830678264), [live data](https://github.com/vikramma27/nearly-there-app/actions/runs/51824065660).

**Runs behind the ticks for 1.0:** [phones](https://github.com/vikramma27/nearly-there/actions/runs/51799675976) (13 jobs on commit 7504695, the published file comes from this run), [engine](https://github.com/vikramma27/nearly-there/actions/runs/51795038311), [database rules](https://github.com/vikramma27/nearly-there/actions/workflows/rules.yml).
In the tables: *phones* = tried on GitHub's Android phones, *engine* and *rules* = automatic tests of these parts, *owner* = needs a real phone.

Firebase project: `nearly-there-app`, Realtime Database in Singapore, guest and Google sign-in on, guests deleted after 30 days, no analytics service; the app adds to anonymous totals of its own.
**Last updated:** 26 December 2026

## Gates (from the PRD)

- [x] PRD read in full and copied to `PRD.md`
- [x] Free limits re-checked
- [x] Proposal written (`PROPOSAL.md`)
- [x] Owner interview finished
- [x] Name approved by the owner: **Nearly There**
- [x] Proposal approved by the owner

## Phases

- [x] 0 Repos, signing, pipeline
- [x] 1 Venue data, road file, ranking
- [x] 2 Screen designs
- [x] 3 Sign-in, meetup, database rules
- [x] 4 Suggestions, likes, search
- [x] 5 Live trip and alerts
- [x] 6 Landing page and invite page (the page was made anew for 1.1 as a flight over the real Chennai in 3D: tried in a browser at five screen sizes, in both languages and without animations)
- [ ] 7 Two real phones (deferred by the owner; tried on two of GitHub's phones instead)
- [ ] 8 Release and handover (1.0.0, 1.1.0, 1.1.1 and 1.2.0 are released; the handover ends when the code repository is private)

## Requirements

| ID | What | Priority | Built | Tested |
|---|---|---|---|---|
| R1 | Google or guest, upgrade later | Must | yes | phones: guest. Google sign-in: owner |
| R2 | Create, invite, join, cancel, leave | Must | yes | phones, rules |
| R3 | Eight categories | Must | yes | engine, phones |
| R4 | Fair ranking | Must | yes | engine, phones |
| R5 | Venue card | Must | yes | phones |
| R6 | Like, suggest, confirm, reopen | Must | yes | phones, rules |
| R7 | Live map and Stop | Must | yes | phones |
| R8 | Alerts | Must | yes | phones, engine |
| R9 | Navigation hand-off | Must | yes | phones |
| R10 | Delete account and data | Must | yes | phones, rules |
| R11 | English, Tamil, Tanglish search | Should | yes | engine, phones |
| R12 | Favourites and history on phone | Should | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): history and favourites |
| R13 | Travel modes | Should | yes | engine, phones |

## Version 1.1: own directions and the watch (owner's order of 25 December 2026)

| ID | What | Built | Tested |
|---|---|---|---|
| N1 | Road file with every street, heights, names, one-way roads, forbidden turns | yes | [engine](https://github.com/vikramma27/nearly-there/actions/runs/51808138401): the roads around the five cities read (574,000), damaged files refused |
| N2 | The way as signs; "up or below" at every flyover and underpass fork | yes | [engine](https://github.com/vikramma27/nearly-there/actions/runs/51808138401): 443 of 450 answers at real flyover forks in five cities are right, 0 say the opposite. The other 7 are side streets that leave a main road; 6 more forks could not be asked |
| N3 | Following the drive, noticing a wrong road, new way at once, without false alarms | yes | [engine](https://github.com/vikramma27/nearly-there/actions/runs/51808138401): 286 km played back with 5 to 15 m of error, 2 needless "new way"; a new way takes under 0.2 s on the test computer. On a phone: no |
| N4 | Telling the flyover from the road below by air pressure; silence while unsure | yes | [engine](https://github.com/vikramma27/nearly-there/actions/runs/51808138401): level right 2,901 of 2,901 times with simulated air pressure. With a real sensor: owner |
| N5 | 3D night city from behind the person: flyovers on pillars, glowing way, opening flight | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): a drive over Anna Flyover on GitHub's Android 16 phone, pictures looked at. On trial until N8 is done |
| N6 | Sign card, voice in English and Tamil, notification, whole way, both people's times | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): sign, voice, whole way, both times |
| N7 | Runs on with the screen off or another screen open; Stop sharing stays one tap away | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): the meetup screen while the directions go on, Stop sharing with one tap. An hour with the screen off: owner |
| D1 | Redesign of all regular screens and elements, by day, by night, in Tamil and with large letters | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): every screen in Tamil, at night and with large letters, pictures looked at |
| N8 | Real drives over three real flyovers, both ways | - | owner |
| L1 | Places and roads made anew every two hours from the newest map, compared and driven over before they are published | yes | [live data](https://github.com/vikramma27/nearly-there-app/actions/runs/51824065660): 7,453 places and 2.1 million road pieces, five minutes from the map to the published files. Started by the clock and not by hand: [clock](https://github.com/vikramma27/nearly-there-app/actions/runs/51856778609), [update](https://github.com/vikramma27/nearly-there-app/actions/runs/51858167451) |
| L2 | The app fetches the newest places and roads by itself, from two sources, and refuses damaged ones | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): also when only the second address answers; damaged and much too short files are refused |
| L3 | Dates in the app; warnings when data is old, when only an old entry knows a place, when a settled place is gone | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): the dates, a renamed place, a settled place that is gone |
| L4 | Arrival times follow the speed really driven | yes | [engine](https://github.com/vikramma27/nearly-there/actions/runs/51823967858) |
| L5 | Live traffic jams further ahead | no | needs the owner's decision: a free TomTom account would get to see parts of the map around the trip |
| W1 | Watch app: every stage of the meetup, two lights around the edge | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): phone and watch together |
| W2 | The way ahead in 3D on the wrist, next sign, distance | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): phone and watch together |
| W3 | Buzz with its own feel for left, right, up, below | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): the buzz for the flyover was given by the watch. How it feels: owner |
| W4 | Live from the phone within seconds; says when the phone is out of reach | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): phone and watch together, over a cable |
| W5 | Stop sharing, I'm here, voice and end of directions from the wrist; cannot start sharing | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): Stop sharing on the watch deletes the position from the database |
| W6 | Dim screen saves battery; lights up before a turn | yes | no: only the owner's watch has a dim screen |
| W8 | Directions on the phone open the watch app by themselves; switches in the phone's settings; nothing about a watch without one | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): the watch opened by itself; without a watch nothing is said about one |
| W7 | On the owner's Galaxy Watch 7 over Bluetooth | - | owner |

## Edge cases

| ID | What | Designed | Tested |
|---|---|---|---|
| E1 | Location denied | yes | phones |
| E2 | Approximate location only | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254), engine |
| E3 | Permission revoked mid-trip | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254), engine: position gone after 1 s |
| E4 | GPS off, weak or jumping | yes | phones, engine |
| E5 | Mock location | yes | phones, engine |
| E6 | Offline mid-trip | yes | phones |
| E7 | App killed or battery saver | yes | phones: app killed. Battery saver: owner |
| E8 | Process death, reboot, update | yes | phones: restart. Reboot and update: no |
| E9 | Notifications denied | yes | phones |
| E10 | Wrong device clock | yes | phones |
| E11 | Link opened without the app | yes | page is live; checked by hand |
| E12 | Third person, expired, reused, invalid link | yes | phones, rules |
| E13 | Host cancels or someone leaves | yes | phones, rules |
| E14 | Own link, or two devices | yes | phones, rules |
| E15 | Guest never joins | yes | rules, engine: the invite runs out |
| E16 | Starts under 500 m apart | yes | phones, engine |
| E17 | Starts over 60 km apart | yes | phones, engine |
| E18 | No venues found | yes | engine |
| E19 | Both like different venues | yes | phones, engine |
| E20 | Simultaneous likes or confirms | yes | phones, rules |
| E21 | Venue closed or hours unknown | yes | engine |
| E22 | Across water or rail | yes | engine |
| E23 | Routing or venue service down | yes | phones, engine |
| E24 | Connection cap reached | yes | phones: service refuses the connection |
| E25 | Expires mid-trip | yes | phones, rules, engine |
| E26 | No maps app | yes | phones |
| E27 | Large font, TalkBack, dark, Tamil | yes | phones: large font, dark, Tamil. TalkBack: owner |

New edge cases found while building go below, from E28.

| ID | What | Designed | Tested |
|---|---|---|---|
| E28 | Guest account deleted by the 30-day clean-up while the app is still installed | yes | phones |
| E29 | Phone with little memory cannot load all roads: use the main-roads file | yes | phones: 192 MB of memory |
| E30 | Riding slowly past the venue must not count as arrived | yes | engine |
| E31 | Name with invisible or text-turning characters | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254) |
| E32 | A phone whose direction sensor is stuck causes one new way after the other | yes | [engine](https://github.com/vikramma27/nearly-there/actions/runs/51823967858) |
| E33 | A network that does not reach every server of GitHub (seen on the owner's own connection) | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): only the second address answers |
| E34 | The connection to the database gets stuck while an invite is made | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): invites made on five phones. The stuck line itself cannot be caused on purpose |
| E35 | "Is offline" was said in the moment a friend set off (also in 1.0) | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): the pictures of the host's phone show “Kavin has set off” and “on the way” |
| E36 | A phone that needs seconds to draw the 3D map (opening the directions, coming back to them): the app draws the way itself until the map shows it | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): GitHub's phones draw slowly; the way was there at once, pictures looked at |
| E37 | Whoever had arrived was shown as "1 min" away, "Sharing is off" flashed up, and an older state could turn an arrival into "stopped" (also in 1.0 and 1.1.0) | yes | [phones](https://github.com/vikramma27/nearly-there/actions/runs/51842006254): "Here" on both phones after "I'm here", no "Share again"; engine: an older state cannot undo an arrival |

## Acceptance

| ID | What | Passed |
|---|---|---|
| A1 | Join under 10 s on 4G | yes: 5.1 s on GitHub's network |
| A2 | Suggestions within 5 s | yes: 2 to 3 s |
| A3 | Navigation matches to 6 decimals | yes |
| A4 | Marker updates every 10 s | yes: longest gap 8.2 s |
| A5 | 90 minutes with screen off (real phones) | deferred by the owner |
| A6 | Stop deletes within 5 s | yes: 0.5 s |
| A7 | Third user cannot read or write | yes: phones and rules |
| A8 | Two real phones, one aggressive battery saver | deferred by the owner |

## Checked venues (goal: 35 per city)

| City | Checked online | Verified in person |
|---|---|---|
| Chennai | 63 | 0 |
| Coimbatore | 46 | 0 |
| Madurai | 39 | 0 |
| Tiruchirappalli | 26 | 0 |
| Salem | 24 | 0 |
