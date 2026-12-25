# Nearly There: project rules

Native Android app that helps two people in Tamil Nadu agree on a fair meeting place and see each other arrive. "Midpoint" is only the folder's working name.

**Start here:** read `docs/TRACKER.md` for where the work stands, then the part of `docs/PRD.md` you need. Update the tracker before you stop.

| File | What it is |
|---|---|
| `docs/PRD.md` | The owner's requirements, copied from the PDF. Do not edit. |
| `docs/PROPOSAL.md` | Identity, design, stack, limits, phases |
| `docs/TRACKER.md` | Progress on every requirement, edge case and acceptance test |
| `docs/DECISIONS.md` | What was decided, by whom and why |
| `docs/GUIDANCE.md` | Design for directions at flyovers and service roads, for the version after 1.0 |

## Rules that must not be broken

- **Zero cost:** nothing paid, no service that needs a card. At a free limit the app degrades; it never upgrades.
- **Never run an Android emulator or build the app on this PC.** Build and test on GitHub Actions only.
- **GitHub account `vikramma27` only.** Code: `nearly-there`, public while building, private at the end. Site and APK: `nearly-there-app`, always public, checked out in `site/`.
- **No secrets in the repo:** signing key, passwords and service files go in GitHub Actions secrets.
- **Never invent** places, venues, ratings, hours or coordinates.
- **Location privacy blocks release:** consent per meetup, visible notification, one-tap Stop, no background location permission, live positions deleted at the end, each person writes only their own.
- **Done means tested.** Tick a tracker box only when its test has passed.
