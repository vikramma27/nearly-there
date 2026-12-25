# Decision log

Newest first. "Owner" means the owner decided. "Proposed" needs the owner's approval.

| Date | Decision | By | Why |
|---|---|---|---|
| 26 Dec 2026 | The date of the places stands above the list of fair places, no longer at its end | Agent | The owner: live data "must never be compromised". Whoever chooses a place has to see how new the list is without looking for it; the test phone did not find the line either |
| 25 Dec 2026 | The landing page is one camera flight over the real Chennai at night, drawn by the visitor's graphics chip. Roads, heights, 32,000 buildings, coast and both trips are map data (`tools/site/world.py`). It measures the device first and softens the picture where needed; with animations off, or without WebGL 2, still pictures take its place | Agent, after the owner asked for a "more dramatic cinematic animated" page | No library, no paid asset, about 600 KB in all. Meena, Kavin, the traffic and the lights are made up, and the page says so |
| 25 Dec 2026 | Test versions of 1.1 are offered on the releases page, marked as a pre-release; the download on the page stays 1.0 until every test of 1.1 has passed | Owner asked for the installers, agent chose the mark | "Make them available in release pages" |
| 25 Dec 2026 | Places and roads are renewed every two hours and fetched by the app itself. It shows their date, warns when they are old, and says when a settled place is no longer on the map | Owner | "having live data is the key for our meeting at midpoint app's main core idea to be relevant and latest so that must never be compromised" |
| 25 Dec 2026 | The live data is made in the public repository, not in the code repository | Agent | Free minutes have no limit there, also after the code goes private |
| 25 Dec 2026 | New data is published only after a comparison with the data before and after the app's own code has driven over it | Agent | Anyone can edit the map. A sudden loss of many places or roads must not reach anybody's phone |
| 25 Dec 2026 | A second, independent list (Overture Maps) confirms places and removes those it knows to be closed. Places that only an old map entry knows come last and carry a warning | Agent | OpenStreetMap alone cannot say whether a place still exists |
| 25 Dec 2026 | Whether a place is open today is looked up with one tap in the person's own maps app | Agent | Live opening hours and holidays are only in paid services |
| 25 Dec 2026 | Arrival times follow the speed that is really driven. Jams further ahead stay unknown | Agent | Live traffic costs money or sends positions to another company. A free offer of TomTom needs the owner's decision |
| 25 Dec 2026 | All regular screens and elements are redesigned before 1.1 is published | Owner | "You have not revamped that tasteful revamp for our gui and ui elements right so don't forget that before shipping" |
| 25 Dec 2026 | When directions start on the phone, the watch opens them by itself, with switches for it in the phone's settings. Without a watch the app never mentions one | Owner | "currently google maps handle it right after clicking navigate it moves to watch and also lets controls in it's mobile app right that same behaviour is recommended, if no watch is detected and our app can behave as it is as normal as other apps does" |
| 25 Dec 2026 | One road with a person at each end and the place between them shows how fair a place is, on every card and during the trip | Agent | Two bars had to be read and compared. A pin in the middle is understood at once |
| 25 Dec 2026 | The live map has its own style of a night city, by day too | Agent | It belongs to the same picture as the rest of the app |
| 25 Dec 2026 | The app draws the names on both maps itself, in its own letters, and gives them to the map as pictures. In Tamil they are Tamil where the map knows them | Agent | The map library cannot join Tamil letters, needs the network for its letters, and never showed any on the test phones, so they could not be checked |
| 25 Dec 2026 | Someone who is already on a flyover hears "stay on" or "leave the flyover", not "take the flyover" | Agent | Anna Flyover parts on its top; the first test drive said "take the flyover" to someone who was up there |
| 25 Dec 2026 | Version 1.1 gets the app's own directions in 3D and an app for the Galaxy Watch 7. The hand-off to the person's maps app stays beside them | Owner | "Also ensure this 3d immersive impressive polished navigation is ensured in our app and real time sync with my owned samsung galaxy watch 7, create that watch app as well." |
| 25 Dec 2026 | Version 1.0 is published first, as soon as all its tests pass, and 1.1 is built on the branch `guide` | Agent | A tested version is out while the bigger one is built |
| 25 Dec 2026 | The road file for directions has 15.9 MB, above the limit of 10 MB that `GUIDANCE.md` had set | Agent | It holds every street of Tamil Nadu with bends, names, heights and forbidden turns. Leaving out detail in streets saved only 0.7 MB |
| 25 Dec 2026 | Where a flyover and the road below it lie on top of each other, the lower road is drawn 17 m to the side | Agent | Otherwise the fork cannot be seen. Only the picture is moved, not the way |
| 25 Dec 2026 | The app never says that someone is on a flyover while it cannot tell | Agent | Satellites cannot tell two roads apart that lie one above the other. A wrong "you are up" is worse than none |
| 25 Dec 2026 | The watch gets names, minutes and the shape of the next 240 metres, never a position. It can stop the sharing but not start it | Agent | Consent belongs on the phone's screen (PRD). A lost watch tells nobody where someone is |
| 25 Dec 2026 | The watch app is installed from this PC over Wi-Fi (`docs/WATCH.md`) | Agent | Watches cannot open a downloaded app file, and the Play Store costs money |
| 25 Dec 2026 | On GitHub, phone and watch are joined by a cable that only the test version has | Agent | Google's pairing needs a signed-in account and the Play Store. The Bluetooth line itself can only be tried on the owner's watch |
| 25 Dec 2026 | Connecting to the database asks for a real entry while it waits, not only for the state of the line | Agent | Firebase hangs up after 60 seconds without work and only real work wakes it. Whoever needed longer than a minute for the form could not make an invite; seen on GitHub's Android 16 phones |
| 25 Dec 2026 | Maps use MapLibre's OpenGL edition instead of the default Vulkan one | Agent | The default edition crashed on GitHub's Android 8 phone ("No Vulkan compatible GPU found") and its map drawing crashed on the Android 11 one |
| 25 Dec 2026 | Sharing, creating and joining run in the app's session, not in the screen that was tapped | Agent | The screen closes after the tap, and sharing that was cut off halfway counted as switched off |
| 25 Dec 2026 | One continuous film of a night city lies behind every screen and shows how the meetup stands, drawn from the roads that come with the app. It stands still when the phone has animations off or saves battery | Agent, after the owner asked for a more cinematic app | The first version was plain forms; the owner wants immersive and animated |
| 25 Dec 2026 | Version 1 still hands turn-by-turn directions to the person's maps app. Own guidance at flyovers ("up or below, not left or right") is designed in `GUIDANCE.md` for the version after it | Agent, on the owner's wish | 2,180 real flyover forks counted. It needs a new road file, a voice and real test drives, and the PRD asks for the hand-off |
| 25 Dec 2026 | A script on the owner's PC publishes the app that passed the tests, not a workflow | Agent | A workflow would need another access token with rights on the public repository |
| 25 Dec 2026 | The road files end in `.ntr`, not `.gz`, and the build compares every data file in the app with the original | Agent | Android's build tools unpack `.gz` files and drop the ending; the app crashed on GitHub's phones |
| 25 Dec 2026 | On Android 12 and later the app asks for exact positions, with plain GPS behind the combined source | Agent | GitHub's Android 16 phone gave no position within 12 seconds |
| 25 Dec 2026 | Invite links use `nearly-there-app.web.app/m/CODE`. The page only shows the code and never sends it anywhere | Agent | Works without the app installed; Android opens the app directly once it is installed |
| 25 Dec 2026 | The landing page film uses Chennai's real roads and two routes from the app's own data | Agent | Nothing on the page is invented |
| 25 Dec 2026 | A restart, a killed app or a second phone never resumes sharing; the friend sees "stopped" and one tap starts it again | Agent | PRD E8 |
| 25 Dec 2026 | Opening a place again also takes back the like of the person who opened it | Agent | Otherwise the same place would be settled again at once |
| 25 Dec 2026 | Position comes from Android's own location service, not Google Play services | Agent | One dependency less, and it works on phones without Google |
| 25 Dec 2026 | Venues checked online: an official page (own site, brand's shop finder, government, ticket seller) names this branch. 12 thin ones were left out by hand (`data/checked.py`) | Agent | Fewer honest entries are better than padding. Salem and Tiruchirappalli stay below 35 |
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
