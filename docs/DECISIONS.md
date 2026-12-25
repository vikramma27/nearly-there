# Decision log

Newest first. "Owner" means the owner decided. "Proposed" needs the owner's approval.

| Date | Decision | By | Why |
|---|---|---|---|
| 25 Dec 2026 | Invite links use `nearly-there-app.web.app/m/CODE`. The page only shows the code and never sends it anywhere | Agent | Works without the app installed; Android opens the app directly once it is installed |
| 25 Dec 2026 | The landing page film uses Chennai's real roads and two routes from the app's own data | Agent | Nothing on the page is invented |
| 25 Dec 2026 | A restart, a killed app or a second phone never resumes sharing; the friend sees "stopped" and one tap starts it again | Agent | PRD E8 |
| 25 Dec 2026 | Opening a place again also takes back the like of the person who opened it | Agent | Otherwise the same place would be settled again at once |
| 25 Dec 2026 | Position comes from Android's own location service, not Google Play services | Agent | One dependency less, and it works on phones without Google |
| 25 Dec 2026 | Venues checked online: an official page (own site, brand's shop finder, government, ticket seller) names this branch. 12 thin ones were left out by hand (`tools/data/checked.py`) | Agent | Fewer honest entries are better than padding. Salem and Tiruchirappalli stay below 35 |
| 25 Dec 2026 | A checked place may take 4 minutes longer and still come first, a visited one 7 minutes | Agent | Verified places first (PRD), without sending people far away |
| 25 Dec 2026 | "Arrived" also needs slowing down below 4 m/s | Agent | Riding past at 36 km/h counted as arrived in a test |
| 25 Dec 2026 | Speeds by road class plus a wait at every junction; two-wheelers may not use expressways | Agent | One speed per road was too slow between cities and too fast inside them. Not compared with real trips yet |
| 25 Dec 2026 | Firebase project `nearly-there-app` (the ID `nearly-there` was taken), database in Singapore, no Analytics | Agent, with the owner in the browser | Singapore is the nearest Realtime Database region to Tamil Nadu |
| 25 Dec 2026 | Guest accounts are deleted after 30 days | Agent | Firebase's own clean-up; keeps no data of people who left |
| 25 Dec 2026 | The address shown at Google sign-in is the signed-in project account | Owner | Interview answer |
| 25 Dec 2026 | The privacy notice points to GitHub issues for contact | Proposed | No private address is published without the owner's word |
| 25 Dec 2026 | The app is called **Nearly There**. Speech bubble that is also a map pin; night ink and bus-board yellow. Repos `nearly-there` and `nearly-there-app` | Owner | Interview answer |
| 25 Dec 2026 | Testing is finished on GitHub's Android phones. Real-phone tests (A5, A8) are deferred, not passed; bugs found in real use are fixed afterwards | Owner | Interview answer |
| 25 Dec 2026 | Firebase is set up together in the browser; the owner signs in and accepts the terms | Owner | Interview answer |
| 25 Dec 2026 | 18 and over, confirmed once at first start | Owner | DPDP Act limits on tracking children |
| 25 Dec 2026 | The app name uses English words. Vandhutten, Naduvula and Sandhi are out | Owner | Interview answer |
| 25 Dec 2026 | Tech plan approved: Kotlin, Firebase Spark, OpenFreeMap, travel times on the phone instead of openrouteservice | Owner | openrouteservice's terms prohibit sending personal data; 500 matrix calls a day would be shared by all users |
| 25 Dec 2026 | Two repos: code (private at the end) and a public site repo with the landing page and APK | Owner | GitHub Free unpublishes Pages when a repo goes private |
| 25 Dec 2026 | Venues: "Checked online" with a date first; "Verified" only after a person confirms the entrance | Owner | The PRD forbids invented data |
| 25 Dec 2026 | Agent chooses identity, design and stack within the PRD | Owner | Stated in the PRD and in chat |
| 25 Dec 2026 | Meetup only, zero cost, native Android | Owner | PRD hard constraints |
