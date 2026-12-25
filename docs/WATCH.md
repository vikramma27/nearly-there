# The watch app on your Galaxy Watch 7

The watch app is not in the Play Store, because that costs money. It is installed once from this PC over Wi-Fi. That takes about five minutes. It works with every Galaxy Watch since the Watch 4.

## Before you begin

- The phone that the watch is paired with has Nearly There 1.1 or later **from the same page**. Phone and watch only hear each other when both apps carry the same signature.
- The watch and this PC are on the same Wi-Fi.

## On the watch

1. **Settings > About watch > Software information.** Tap **Software version** seven times, until it says that developer mode is on.
2. **Settings > Developer options.** Switch on **ADB debugging**, then **Wireless debugging**.
3. Open **Wireless debugging** and tap **Pair new device**. The watch shows an address and a code of six digits. Leave it like that.

## On this PC

```powershell
powershell -ExecutionPolicy Bypass -File "E:\Claude Projects\Midpoint\tools\watch.ps1"
```

It asks for the address and the code, then for the second address on the screen before. It uses Google's own `adb` tool (already on this PC, otherwise it is fetched) and checks its signature. Then it fetches the watch app, checks its checksum, and installs it.

## Afterwards

Switch **Wireless debugging** and **ADB debugging** off again. They are not needed any more, and an open debugging port is a risk. The app stays.

## It opens by itself

Tap **Directions** on the phone, and the watch opens them, as with Google Maps. On the phone, **Settings > Your watch** has two switches: one for opening by itself, one for the buzz before a turn. During directions there is also a small watch button at the top of the phone's screen, which brings the app back on the watch. Without a watch none of this is shown.

## What the watch does

| When | The watch shows |
|---|---|
| No meetup | That there is none. A meetup is started on the phone. |
| Choosing | That the place is being chosen on the phone. |
| On the way | Two lights that run towards each other around the edge: yellow is you, red is your friend. Your friend's minutes stand in the middle. |
| With directions | The road ahead in three dimensions with the next turn over it. Flyovers rise, and the road that is easily taken by mistake is drawn in pale blue. |
| Before a turn | The screen lights up and the watch buzzes: one long pulse for left, two for right, rising for "take the flyover", falling for "stay below". |
| Arrived | A small firework, and a bigger one when both are there. |

Scroll down for **Stop sharing**, **I'm here**, the voice and the end of the directions.

**So that it stays in view:** during a trip the app should stay on the watch until the trip ends (Wear OS 5 or later). If the watch goes back to its face, look at **Settings > Display > Show last app**. It must not say **Never**. A tap on the small sign on the watch face opens the app again.

## What it does not do

- It cannot start to share your position. Only the phone can.
- It gets no position and stores nothing except the language. The phone sends names, minutes and the shape of the next few hundred metres.
- It needs the phone nearby. Without the phone it says so.

## If something is wrong

| The watch says | What to do |
|---|---|
| Your phone is out of reach | Bluetooth is off, or the phone is too far away. |
| Install or update Nearly There on your phone | The phone has no Nearly There, or a version before 1.1. |
| Open Nearly There on your phone | The phone does not answer. Open the app there once. Samsung may have put it to sleep: Settings > Battery > Background usage limits, and take Nearly There off the list. |
