# Inside the garden

## A frame, step by step

1. The game thread asks `FixedStepLoop` how many 0.1 s rule steps are due since the last frame.
   Usually 0 or 1. A frame longer than 0.25 s counts as 0.25 s, and the clock is forgotten
   after a pause, so a stall or a pause never turns into a burst of steps.
2. It calls `PlantGame.step()` that many times. Each step moves water and nutrients, grows or
   wilts the plant, advances the weather and may record events (`STAGE_UP`, `STORM_START`, `WON`).
3. Events go to the UI thread through a `Handler`, which plays a sound and shows a message.
   The message line itself is rebuilt from the current state, so pausing never loses it.
4. It takes an immutable `Snapshot` and draws it with `WorldPainter`. Clouds, drops and rain
   move by real frame time; the rules only ever move in whole steps.

## Who touches what

- The UI thread sets which tools are held and saves the game; the game thread steps and draws;
  the sky thread paints the sky into the back of a `DoubleBuffer`.
- Every public `PlantGame` method is `synchronized`, so all three share one lock and every
  snapshot is consistent. The sky is swapped by `publish()` and read inside `withFront()`, both
  under the buffer's own lock. Particles and paints belong to the game thread alone.
- A paused game thread draws one last frame and `wait()`s. When the surface goes away both
  threads are stopped, interrupted and joined before the callback returns.
- `PlantGame` is `Serializable`, seeded `Random` included, and goes into the instance-state
  Bundle. Rotation and a background process kill both bring back the same garden, paused.

## The daily garden

`Daily` turns today's date in `Asia/Singapore` into the seed. The weather is the rules' only
randomness, and when it comes depends on the seed and the garden clock alone, never on the
player's stage, so every player meets the same storms at the same garden times. The day's best
score, time and bloom are stored under the date.

## Rules in numbers

| Thing | Value |
|---|---|
| Ideal band for water and nutrients | 40 to 80 |
| Watering can / fertiliser while held | +15 / +12 per second |
| Water loss / nutrient loss | 3.0 / 2.2 per second × (1 + 0.1 × stage) |
| Night | 40% of a 90 s day; water loss × 0.6, growth 2/s instead of 5/s |
| Heat wave | water loss × 2 |
| Storm | +5 water per second, nutrient loss × 2.5 |
| Wilting | growth −4 per second; below 0 drops a stage (growth 50); at the first stage the plant dies |
| Score | 300 for each new highest stage, 2,000 for full bloom, + 5 per second under 10 minutes |

Weather is announced 4 s ahead and lasts 7 to 12 s. The first arrives at 25 s; after that the
gap is 15 to 35 s divided by 1 + garden time / 500 s (at most 1.6). Heat waves start only in
daylight. Percentages on screen never contradict their verdict: 39.6 shows as 39%, too low.
