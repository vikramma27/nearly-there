# Promotion videos

Twenty upright videos (1080 × 1920, 30 pictures a second, H.264 and AAC) for Instagram Reels, YouTube Shorts, TikTok, WhatsApp Status and Facebook, and one silent clip of the front page (1920 × 1080).

**Download:** [the release "Promotion videos"](https://github.com/vikramma27/nearly-there-app/releases/tag/videos-1)

Pictures, movement, music and sound effects are calculated by the code in [`tools/videos`](../tools/videos). No editing program, no stock footage, no bought music. The voices are synthetic: free, open speech models on GitHub's free machine.

## With speech

| File | Style | Words to post with it |
|---|---|---|
| `01-five-minutes` | Chat screen, comedy | "5 minutes" is not a time. It is a genre. 😌 Tag the one who is still in the shower. #5minutes #friends #chennai #tamilnadu |
| `02-dictionary` | Moving words on paper | The official dictionary of late friends. Which one is yours? 📖 #relatable #friendship #latepeople |
| `03-the-dot` | Night suspense | The dot is not moving. 👀 Turn the sound on. #horrortok #waiting #friends |
| `04-up-or-below` | Quiz, a ride in 3D | Kathipara. 3 seconds. Up or below? Comment before the timer ends. ⏱️ #kathipara #chennaitraffic #flyover #quiz |
| `05-final` | Sports commentary | The final nobody trained for: leaving the house on time. 🏆 #commentary #friends #sports |
| `06-the-late-friend` | Wildlife film | A rare sighting of the late friend in its natural habitat: the sofa. 🛋️ #documentary #nature #relatable |
| `07-player-two` | 8-bit game | Boss fight: WHERE SHALL WE MEET? 👾 #8bit #retrogaming #friends |
| `08-nearly-news` | Breaking news | BREAKING: local friend claims to be "on the way". More at 7. 📺 #breakingnews #comedy |
| `09-coming-soon` | Cinema trailer, the real Chennai in 3D | One city. Two people. The oldest question of all. 🎬 #trailer #chennai #cinematic |
| `10-fair` | Two scales, plain and quick | 55 minutes for you, 4 for them. That is not a meetup. That is a delivery. 📦 #fair #friends #tamilnadu |
| `11-enga-irukka` | Film poster comedy, in Tamil | மச்சான், எங்க இருக்க? 😂 இப்படி சொல்ற நண்பரை tag பண்ணுங்க. #tamilcomedy #tamilreels #machan |
| `12-on-your-wrist` | Watch, close up | Left. Right. Up. Your wrist knows. ⌚ Sound on. #galaxywatch #wearos #android |

## Sound effects only, no speech and no music

| File | Style | Words to post with it |
|---|---|---|
| `13-marbles` | Marble run | Two starts, one place. Wait for the end. 🔴⚫ #satisfying #marblerun #asmr |
| `14-typing` | Keyboard sounds | Just asking for a friend. About a friend. ⌨️ #asmr #keyboard #relatable |
| `15-paper-city` | Paper craft | A whole city out of paper, and one fair place in it. ✂️ #papercraft #stopmotion #satisfying |
| `16-tea-loop` | Endless loop | How many rounds did you watch? ☕ #loop #isometric #tea |
| `17-comic` | Comic with loud words | TICK TOCK. SPLASH. VROOM. DING! 💥 #comic #popart #friends |
| `18-one-line` | One pencil line | One line. Never lifted. Can you find the other friend? ✏️ #drawing #oneline #asmr |
| `19-where-are-you` | Lock screen | 5:30 pm, every Saturday. 📱 Sound on. #notifications #anxiety #friends |
| `20-departures` | Station board | The board knows what your friend really means. 🚉 #splitflap #asmr #trainstation |

Link for the profile: <https://vikramma27.github.io/nearly-there-app/>

## Good to know

- 04, 09 and 12 show the app's own directions and the watch. They are part of version 1.1, and directions are on trial there.
- Instagram, TikTok and YouTube ask whether a post contains realistic AI content. The pictures are drawn and not realistic, but the voices are made by a computer; if you are asked about that, say yes.
- Words and pictures stay clear of the places where these apps put their own buttons.

## Whose work is in them

Voices: [Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M) (Apache 2.0) for English; [Piper](https://github.com/rhasspy/piper) with `ta_IN-google-medium` (MIT) for Tamil, trained on [OpenSLR 65](https://www.openslr.org/65/) by Google (CC BY-SA 4.0). Letters: Anek Tamil, Fraunces, Bangers, Press Start 2P, Caveat, Roboto Mono (SIL Open Font License). Maps of Chennai: © OpenStreetMap contributors.

## Making them again

```
node tools/videos/make.mjs <folder with the voices> <folder for the videos> [names]
```

It needs Node, ffmpeg and Edge or Chrome. The voices come from the workflow [Voices](../.github/workflows/voice.yml) as the file `voices`. 04 and 09 fly through the 3D city of the front page, so they need the site's repository in the folder `site`. The clip of the front page: `node tools/videos/front.mjs site front-page.mp4`.
