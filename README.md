# CyberSprout

An Android game built in Java for a CS205 team project at Singapore Management University.

## Growing a sunflower in 2100

Singapore, 2100. On a planter floating above a skyline of garden towers, a sprout needs you:
enough water, enough fertiliser, never too much of either. Get it through heat waves, flash
storms and slow nights, and it climbs seven stages to a full sunflower.

<p>
  <img src="docs/images/play.gif" height="420" alt="A sprout watered and fed, growing through a heat wave and a storm to a full sunflower, then the results">
  <img src="docs/images/screens.jpg" height="420" alt="The menu, a storm at night, and the results of a daily garden">
</p>

<sub>Left: clips cut from one scripted run on the emulator, rules at 3x speed and the middle sped up further. Right: screenshots.</sub>

## How to play

- Hold the right half of the screen to water, the left half to feed. Two fingers do both.
- Keep both bars between the white marks (40 to 80). Below or above, the plant wilts; wilt
  long enough and it shrinks a stage, and at the first stage it dies.
- Weather is announced four seconds ahead. Heat waves drain water twice as fast; storms
  flood the soil and wash fertiliser out. The line under the bars says what to do, based on
  where your levels are right now.
- Nights are slow: water drains a little slower, and growth drops from 5 to 2 a second.
- 300 points for each new stage, 2,000 for full bloom, and a bonus for blooming fast.

A first game teaches itself: a ripple shows where to hold, and each lesson moves on once you
have actually watered, fed, and looked at the marks.

## The daily garden

Once a day everyone gets the same forecast. Today's date in Singapore seeds the storms and heat
waves, and they arrive at the same garden times however well or badly you are doing, so a
score is a fair comparison. The day changes at Singapore midnight wherever the phone is. The
menu keeps today's best score and bloom time; there is no online leaderboard.

## Under the hood

Java, Android's own APIs, no libraries. The rules (`logic/PlantGame`) are plain Java behind one
lock, so they run in JVM tests. Three threads share them: the UI thread turns touches into
"watering / feeding"; a game thread advances the rules in fixed 0.1 s steps, so a 120 Hz phone
plays at the same speed as a 60 Hz one and a stall never replays as a burst; a sky thread
paints the sky and skyline into a double buffer ten times a second. Both worker threads are
started and joined by the `SurfaceView`, and the whole game is saved with the activity, so it
comes back paused after rotation or after Android kills it in the background.

Early on, storms came faster as the plant grew, so a strong and a weak player on the same seed
saw different weather within a minute. Weather timing now depends only on the seed and the
garden clock; `sameSeedGivesEveryPlayerTheSameWeather` plays both kinds of garden and compares
the forecasts.

Rules, threads and the numbers behind them: [docs/inside-the-garden.md](docs/inside-the-garden.md).

## Build it

Use JDK 17 or newer and Android SDK platform 36. The game runs on Android 13 or newer. Open the project in Android Studio or set `ANDROID_HOME` to your SDK directory. To install, connect an emulator or device. Run the scripted tests on a disposable emulator because they replace the saved garden and change display settings.

```sh
./gradlew assembleDebug
./gradlew installDebug
./gradlew testDebugUnitTest      # 34 JVM tests: rules, loop timing, daily seed, a four-thread stress test
tools/emulator_run.sh            # with an emulator running: see below
```

`tools/emulator_run.sh` plays two full games through real touch events at two screen sizes,
recreates the game screen, checks the first-game lessons, then kills the app in the background
during a storm with points on the board and checks it comes back paused and unchanged.

It has only been tested on an Android 16 emulator, mostly by a scripted player, not on a real
phone. Buttons are labelled, and the play area carries a text description (stage, levels,
weather advice, score) refreshed every second, but it has not been tried with TalkBack running,
and holding the screen to water would be awkward with explore-by-touch.

CyberSprout started in March 2024 as a five-person team project for CS205 (Operating Systems).
The plant, cloud, tool and icon art is the team's. The [original project](https://github.com/justintyf01/CyberSprout) and the Git history preserve the team's contributions. I wrote the current game logic, weather system, save handling and tests. No licence is granted, so please ask before reusing the art or code.
