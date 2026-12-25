# Build tracker

Update this file whenever something changes. A box is ticked only when its test has passed, with a link to the run.

**Now:** app shell and Firebase access. Engine (41 tests) and database rules (14 tests) pass on GitHub.
**Next:** publish the rules, then the meetup flow.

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
| R1 | Google or guest, upgrade later | Must | no | no |
| R2 | Create, invite, join, cancel, leave | Must | no | no |
| R3 | Eight categories | Must | no | no |
| R4 | Fair ranking | Must | no | no |
| R5 | Venue card | Must | no | no |
| R6 | Like, suggest, confirm, reopen | Must | no | no |
| R7 | Live map and Stop | Must | no | no |
| R8 | Alerts | Must | no | no |
| R9 | Navigation hand-off | Must | no | no |
| R10 | Delete account and data | Must | no | no |
| R11 | English, Tamil, Tanglish search | Should | no | no |
| R12 | Favourites and history on phone | Should | no | no |
| R13 | Travel modes | Should | no | no |

## Edge cases

| ID | What | Designed | Tested |
|---|---|---|---|
| E1 | Location denied | no | no |
| E2 | Approximate location only | no | no |
| E3 | Permission revoked mid-trip | no | no |
| E4 | GPS off, weak or jumping | no | no |
| E5 | Mock location | no | no |
| E6 | Offline mid-trip | no | no |
| E7 | App killed or battery saver | no | no |
| E8 | Process death, reboot, update | no | no |
| E9 | Notifications denied | no | no |
| E10 | Wrong device clock | no | no |
| E11 | Link opened without the app | no | no |
| E12 | Third person, expired, reused, invalid link | no | no |
| E13 | Host cancels or someone leaves | no | no |
| E14 | Own link, or two devices | no | no |
| E15 | Guest never joins | no | no |
| E16 | Starts under 500 m apart | no | no |
| E17 | Starts over 60 km apart | no | no |
| E18 | No venues found | no | no |
| E19 | Both like different venues | no | no |
| E20 | Simultaneous likes or confirms | no | no |
| E21 | Venue closed or hours unknown | no | no |
| E22 | Across water or rail | no | no |
| E23 | Routing or venue service down | no | no |
| E24 | Connection cap reached | no | no |
| E25 | Expires mid-trip | no | no |
| E26 | No maps app | no | no |
| E27 | Large font, TalkBack, dark, Tamil | no | no |

New edge cases found while building go below, from E28.

| ID | What | Designed | Tested |
|---|---|---|---|
| E28 | Guest account deleted by the 30-day clean-up while the app is still installed | no | no |
| E29 | Phone with little memory cannot load all roads: use the main-roads file | no | no |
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
| Chennai | 0 | 0 |
| Coimbatore | 0 | 0 |
| Madurai | 0 | 0 |
| Tiruchirappalli | 0 | 0 |
| Salem | 0 | 0 |
