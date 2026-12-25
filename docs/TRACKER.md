# Build tracker

Update this file whenever something changes. A box is ticked only when its test has passed, with a link to the run.

**Now:** the whole app is built. Engine and rules tests pass; whole meetups are being tried on GitHub's phones for the first time.
**Next:** fix what those tests find, then publish the landing page and the APK.

Firebase project: `nearly-there-app`, Realtime Database in Singapore, guest and Google sign-in on, guests deleted after 30 days, no analytics.
**Last updated:** 25 December 2026

## Gates (from the PRD)

- [x] PRD read in full and copied to `PRD.md`
- [x] Free limits re-checked
- [x] Proposal written (`PROPOSAL.md`)
- [x] Owner interview finished
- [x] Name approved by the owner: **Nearly There**
- [x] Proposal approved by the owner

## Phases

- [ ] 0 Repos, signing, pipeline
- [ ] 1 Venue data, road file, ranking
- [ ] 2 Screen designs
- [ ] 3 Sign-in, meetup, database rules
- [ ] 4 Suggestions, likes, search
- [ ] 5 Live trip and alerts
- [ ] 6 Landing page and invite page
- [ ] 7 Two real phones
- [ ] 8 Release and handover

## Requirements

| ID | What | Priority | Built | Tested |
|---|---|---|---|---|
| R1 | Google or guest, upgrade later | Must | yes | no |
| R2 | Create, invite, join, cancel, leave | Must | yes | no |
| R3 | Eight categories | Must | yes | no |
| R4 | Fair ranking | Must | yes | no |
| R5 | Venue card | Must | yes | no |
| R6 | Like, suggest, confirm, reopen | Must | yes | no |
| R7 | Live map and Stop | Must | yes | no |
| R8 | Alerts | Must | yes | no |
| R9 | Navigation hand-off | Must | yes | no |
| R10 | Delete account and data | Must | yes | no |
| R11 | English, Tamil, Tanglish search | Should | yes | no |
| R12 | Favourites and history on phone | Should | yes | no |
| R13 | Travel modes | Should | yes | no |

## Version 1.1: own directions and the watch (owner's order of 25 December 2026)

| ID | What | Built | Tested |
|---|---|---|---|
| N1 | Road file with every street, heights, names, one-way roads, forbidden turns | yes | no |
| N2 | The way as signs; "up or below" at every flyover and underpass fork | yes | no |
| N3 | Following the drive, noticing a wrong road, new way at once, without false alarms | yes | no |
| N4 | Telling the flyover from the road below by air pressure; silence while unsure | yes | no |
| N5 | 3D night city from behind the person: flyovers on pillars, glowing way, opening flight | yes | no |
| N6 | Sign card, voice in English and Tamil, notification, whole way, both people's times | yes | no |
| N7 | Runs on with the screen off or another screen open; Stop sharing stays one tap away | yes | no |
| N8 | Real drives over three real flyovers, both ways | - | owner |
| W1 | Watch app: every stage of the meetup, two lights around the edge | yes | no |
| W2 | The way ahead in 3D on the wrist, next sign, distance | yes | no |
| W3 | Buzz with its own feel for left, right, up, below | yes | no |
| W4 | Live from the phone within seconds; says when the phone is out of reach | yes | no |
| W5 | Stop sharing, I'm here, voice and end of directions from the wrist; cannot start sharing | yes | no |
| W6 | Dim screen saves battery; lights up before a turn | yes | no |
| W7 | On the owner's Galaxy Watch 7 over Bluetooth | - | owner |

## Edge cases

| ID | What | Designed | Tested |
|---|---|---|---|
| E1 | Location denied | yes | no |
| E2 | Approximate location only | yes | no |
| E3 | Permission revoked mid-trip | yes | no |
| E4 | GPS off, weak or jumping | yes | no |
| E5 | Mock location | yes | no |
| E6 | Offline mid-trip | yes | no |
| E7 | App killed or battery saver | yes | no |
| E8 | Process death, reboot, update | yes | no |
| E9 | Notifications denied | yes | no |
| E10 | Wrong device clock | yes | no |
| E11 | Link opened without the app | yes | no |
| E12 | Third person, expired, reused, invalid link | yes | no |
| E13 | Host cancels or someone leaves | yes | no |
| E14 | Own link, or two devices | yes | no |
| E15 | Guest never joins | yes | no |
| E16 | Starts under 500 m apart | yes | no |
| E17 | Starts over 60 km apart | yes | no |
| E18 | No venues found | yes | no |
| E19 | Both like different venues | yes | no |
| E20 | Simultaneous likes or confirms | yes | no |
| E21 | Venue closed or hours unknown | yes | no |
| E22 | Across water or rail | yes | no |
| E23 | Routing or venue service down | yes | no |
| E24 | Connection cap reached | yes | no |
| E25 | Expires mid-trip | yes | no |
| E26 | No maps app | yes | no |
| E27 | Large font, TalkBack, dark, Tamil | yes | no |

New edge cases found while building go below, from E28.

| ID | What | Designed | Tested |
|---|---|---|---|
| E28 | Guest account deleted by the 30-day clean-up while the app is still installed | yes | no |
| E29 | Phone with little memory cannot load all roads: use the main-roads file | yes | no |
| E30 | Riding slowly past the venue must not count as arrived | yes | engine test |
| E31 | Name with invisible or text-turning characters | yes | no |

## Acceptance

| ID | What | Passed |
|---|---|---|
| A1 | Join under 10 s on 4G | no |
| A2 | Suggestions within 5 s | no |
| A3 | Navigation matches to 6 decimals | no |
| A4 | Marker updates every 10 s | no |
| A5 | 90 minutes with screen off (real phones) | deferred by the owner |
| A6 | Stop deletes within 5 s | no |
| A7 | Third user cannot read or write | no |
| A8 | Two real phones, one aggressive battery saver | deferred by the owner |

## Checked venues (goal: 35 per city)

| City | Checked online | Verified in person |
|---|---|---|
| Chennai | 63 | 0 |
| Coimbatore | 46 | 0 |
| Madurai | 39 | 0 |
| Tiruchirappalli | 26 | 0 |
| Salem | 24 | 0 |
