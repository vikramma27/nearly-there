# Guidance at flyovers and service roads

Wish of the owner, 25 December 2026: "Mappls shows whether to take the highway above or the service road below. Crack this kind of navigation so users don't miss important turns or track changes."

**State:** built for version 1.1, in both the phone's app and the watch's. The results of the tests stand in `TRACKER.md`. It is marked "trial" until step 6 below has passed. The button for the person's own maps app stays (R9).
**Model:** open `docs/guidance-model.html` in a browser. Real roads at the Koyambedu Flyover, Chennai.

## What the map data can carry

Counted with `data/forks.py` (repository `nearly-there-app`) on the Tamil Nadu extract of 25 December 2026 (every place where a driver on a big road has two or more ways ahead within 45 degrees):

| | Forks | One way goes up | One way goes down (underpass) | Up and beside less than 30 m apart |
|---|---|---|---|---|
| Tamil Nadu | 15,040 | 2,180 | 73 | 784 |
| Chennai | 1,240 | 266 | 22 | 148 |
| Coimbatore | 321 | 67 | 2 | 27 |
| Madurai | 251 | 92 | 2 | 24 |
| Tiruchirappalli | 193 | 54 | 0 | 25 |
| Salem | 182 | 35 | 1 | 21 |

- **Known:** which road is above and which below, one-way streets, slip roads, and often the flyover's name (Koyambedu Flyover, Pallavaram Flyover, Gandhi Mandapam Flyover).
- **Almost unknown:** what the signs say (26 of the 15,040 forks) and which lane goes where (7 pieces of big road in Chennai). The app must not make these up. No lane arrows and no sign text.
- **In a flat map the choice cannot be seen:** the two roads part by 5 to 10 degrees and then run 6 to 20 m side by side. "Keep right" is not enough.

## The idea: up or below, not left or right

1. **The sign.** One yellow card with two roads in it. The one to take is thick with an arrow, the other pale. It reads at a glance: *Take the flyover* or *Stay below*. The flyover's name if the map has it, then which of the two roads: right-hand or left-hand. Some flyovers part on their top, like Anna Flyover in Chennai. Someone who is already up there reads *Stay on the flyover* or *Leave the flyover*, and in an underpass likewise.
2. **The fork, drawn on purpose.** From 300 m before the fork the view goes low behind the person. The flyover rises, with pillars and a shadow, and the road below is moved aside so that the fork is plain to see. Only the way to take glows.
3. **The voice.** Three times: about 800 m before, about 300 m before, and at the fork. Always the same words, up or below. The warning against the wrong road comes first: "Do not go up. Stay below the flyover." Spoken by the phone itself, in Tamil or English, without a network.
4. **Quiet in between.** A card for every bend teaches people to ignore cards. Only forks, real turns and U-turns speak.
5. **After the fork.** "You are on the flyover" or "You are below it", with how far it goes on.
6. **If it went wrong.** The new way is worked out on the phone at once and said calmly: "You are below the flyover. Go on, new way in 400 m." Never "turn back" on a one-way road.
7. **Two people.** The friend's phone sees "Meena took the other road, 4 min later". This app knows both, so it can say so.

## The hard part, said honestly

GPS is good to 5 to 15 m, and the two roads are often closer than that. So the phone cannot always know on which one it is.

| Sign | What it tells | Where it fails |
|---|---|---|
| Air pressure sensor | 6 m up is about 0.7 hPa, clear within some 10 seconds | Not in every phone |
| Way ahead | After the roads part again, only one fits | Comes late |
| Side of the road | Helps from about 15 m apart | Not at the narrow ones |
| Stops and speed | Standing at a signal means below | Weak alone |

These are weighed together. While they do not agree, the app does not pretend: it shows both roads and asks nothing. A wrong "you are on the flyover" is worse than none.

## What has to be built

| Step | Work | Done when |
|---|---|---|
| 1 | Road file with bends, names, above/below and one-way slip roads | `guide.ntr`, 15.9 MB: every street of Tamil Nadu with bends, names, heights, one-way rules and forbidden turns, and the service roads beside big roads. It is above the limit of 10 MB set at first; see `DECISIONS.md` |
| 2 | Way as a list of steps, with forks found as in `forks.py` | The 266 flyover forks of Chennai give the right sentence, both ways |
| 3 | Following the way, noticing a wrong road, new way in under 2 s | Recorded drives played back on GitHub's phones, also with 15 m of GPS error |
| 4 | Above or below from air pressure and way | Played-back drives; never says a level it does not know |
| 5 | Sign, drawn fork, voice in both languages, keeps the screen on | Whole drive on GitHub's phones; pictures of ten real forks |
| 6 | Real drives over real flyovers | **Only the owner can do this.** Three flyovers, both ways |

It must stay free and offline: everything runs on the phone, with data that comes with the app. The button for the person's own maps app stays.

**A risk to accept first:** spoken directions carry more responsibility than showing times. A wrong or old map can send someone the wrong way. So the first start says that signs and traffic rules come first, and guidance stays marked "trial" until step 6 has passed.
