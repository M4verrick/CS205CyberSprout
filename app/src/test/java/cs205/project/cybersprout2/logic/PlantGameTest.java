package cs205.project.cybersprout2.logic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.List;

import org.junit.Test;

import cs205.project.cybersprout2.logic.PlantGame.Event;
import cs205.project.cybersprout2.logic.PlantGame.Level;
import cs205.project.cybersprout2.logic.PlantGame.Result;
import cs205.project.cybersprout2.logic.PlantGame.Snapshot;
import cs205.project.cybersprout2.logic.PlantGame.Weather;

public class PlantGameTest {

    private static void run(PlantGame g, double seconds) {
        int steps = (int) Math.round(seconds / PlantGame.STEP_SECONDS);
        for (int i = 0; i < steps; i++) g.step();
    }

    /** A simple careful player: holds a tool whenever its level is below the middle. */
    private static void playWell(PlantGame g, double maxSeconds) {
        int steps = (int) Math.round(maxSeconds / PlantGame.STEP_SECONDS);
        for (int i = 0; i < steps && g.snapshot().result == Result.PLAYING; i++) {
            Snapshot s = g.snapshot();
            g.setTools(s.water < 60, s.nutrients < 60);
            g.step();
        }
    }

    @Test
    public void startsHealthyAtStageZero() {
        Snapshot s = new PlantGame(1).snapshot();
        assertEquals(0, s.stage);
        assertEquals(Result.PLAYING, s.result);
        assertTrue(s.healthy);
        assertTrue(s.day);
    }

    @Test
    public void levelsUseTheIdealBand() {
        assertEquals(Level.LOW, PlantGame.level(PlantGame.IDEAL_LOW - 0.1));
        assertEquals(Level.OK, PlantGame.level(PlantGame.IDEAL_LOW));
        assertEquals(Level.OK, PlantGame.level(PlantGame.IDEAL_HIGH));
        assertEquals(Level.HIGH, PlantGame.level(PlantGame.IDEAL_HIGH + 0.1));
    }

    @Test
    public void neglectedPlantWiltsAndTheGameIsLost() {
        PlantGame g = new PlantGame(2);
        run(g, 120);
        Snapshot s = g.snapshot();
        assertEquals(Result.LOST, s.result);
        assertTrue(g.drainEvents().contains(Event.LOST));
    }

    @Test
    public void carefulPlayerWinsInAFewMinutes() {
        PlantGame g = new PlantGame(3);
        playWell(g, 600);
        Snapshot s = g.snapshot();
        assertEquals(Result.WON, s.result);
        assertEquals(PlantGame.STAGES - 1, s.stage);
        // Seven stages of 100 growth at 2 to 5 per second: between 140 s and 350 s.
        assertTrue("took " + s.time, s.time > 140 && s.time < 350);
        assertTrue(s.score >= PlantGame.WIN_BONUS + 6 * PlantGame.STAGE_POINTS);
    }

    @Test
    public void growthPastOneHundredAdvancesTheStage() {
        PlantGame g = new PlantGame(4);
        g.setStage(2, 99.9);
        g.step();
        assertEquals(3, g.snapshot().stage);
        assertTrue(g.drainEvents().contains(Event.STAGE_UP));
    }

    @Test
    public void wiltingBelowZeroDropsAStage() {
        PlantGame g = new PlantGame(5);
        g.setStage(3, 0.1);
        g.setLevels(10, 70);
        g.step();
        Snapshot s = g.snapshot();
        assertEquals(2, s.stage);
        assertEquals(50, s.growth, 1e-9);
        assertTrue(g.drainEvents().contains(Event.STAGE_DOWN));
    }

    @Test
    public void overwateringStopsGrowthToo() {
        PlantGame g = new PlantGame(6);
        g.setLevels(98, 60);
        double before = g.snapshot().growth;
        g.step();
        assertTrue(g.snapshot().growth < before);
        assertFalse(g.snapshot().healthy);
    }

    @Test
    public void levelsStayBetweenZeroAndOneHundred() {
        PlantGame g = new PlantGame(7);
        g.forceWeather(Weather.CLEAR, 0);
        g.setTools(true, true);
        run(g, 5); // long enough to hit the top, short enough not to wilt away
        Snapshot s = g.snapshot();
        assertEquals(100, s.water, 1e-9);
        assertEquals(100, s.nutrients, 1e-9);
        g.setTools(false, false);
        g.setLevels(0.05, 0.05);
        g.step();
        assertEquals(0, g.snapshot().water, 1e-9);
        assertEquals(0, g.snapshot().nutrients, 1e-9);
    }

    @Test
    public void heatWaveDriesThePlantFaster() {
        PlantGame clear = new PlantGame(8);
        PlantGame hot = new PlantGame(8);
        clear.forceWeather(Weather.CLEAR, 0);
        hot.forceWeather(Weather.HEAT_WAVE, 100);
        run(clear, 5);
        run(hot, 5);
        double clearLoss = 70 - clear.snapshot().water;
        double hotLoss = 70 - hot.snapshot().water;
        assertEquals(PlantGame.HEAT_FACTOR, hotLoss / clearLoss, 0.01);
    }

    @Test
    public void stormAddsWaterAndWashesOutNutrients() {
        PlantGame g = new PlantGame(9);
        g.forceWeather(Weather.STORM, 100);
        run(g, 5);
        Snapshot s = g.snapshot();
        assertEquals(70 + 5 * (PlantGame.STORM_RAIN - PlantGame.WATER_LOSS), s.water, 1e-6);
        assertEquals(70 - 5 * PlantGame.NUTRIENT_LOSS * PlantGame.WASHOUT_FACTOR, s.nutrients, 1e-6);
    }

    @Test
    public void difficultyRisesWithStage() {
        PlantGame early = new PlantGame(10);
        PlantGame late = new PlantGame(10);
        early.forceWeather(Weather.CLEAR, 0);
        late.forceWeather(Weather.CLEAR, 0);
        late.setStage(5, 50);
        run(early, 3);
        run(late, 3);
        assertTrue(late.snapshot().water < early.snapshot().water);
    }

    @Test
    public void plantsGrowSlowerAtNight() {
        PlantGame day = new PlantGame(11);
        PlantGame night = new PlantGame(11);
        night.setTime(PlantGame.DAY_LENGTH * 0.7);
        assertFalse(night.snapshot().day);
        day.setStage(0, 40);
        night.setStage(0, 40);
        run(day, 1);
        run(night, 1);
        assertEquals(40 + PlantGame.GROW_DAY, day.snapshot().growth, 1e-6);
        assertEquals(40 + PlantGame.GROW_NIGHT, night.snapshot().growth, 1e-6);
    }

    @Test
    public void weatherIsAnnouncedBeforeItStarts() {
        PlantGame g = new PlantGame(12);
        g.setTools(false, false);
        boolean warned = false;
        for (int i = 0; i < 400; i++) {
            // keep the plant alive so the clock keeps running
            g.setLevels(60, 60);
            g.step();
            List<Event> events = g.drainEvents();
            if (events.contains(Event.WEATHER_WARNING)) {
                warned = true;
                assertNotNull(g.snapshot().upcoming);
            }
            Weather now = g.snapshot().weather;
            if (events.contains(Event.STORM_START) || events.contains(Event.HEAT_START)) {
                assertTrue("start came before warning", warned);
                assertEquals(now == Weather.STORM, events.contains(Event.STORM_START));
                assertEquals(now == Weather.HEAT_WAVE, events.contains(Event.HEAT_START));
                return;
            }
        }
        throw new AssertionError("no weather in 40 s");
    }

    @Test
    public void noChangesAfterTheGameEnds() {
        PlantGame g = new PlantGame(13);
        run(g, 120);
        Snapshot end = g.snapshot();
        run(g, 10);
        assertEquals(end.time, g.snapshot().time, 0);
    }

    @Test
    public void sameSeedSameGame() {
        PlantGame a = new PlantGame(42);
        PlantGame b = new PlantGame(42);
        playWell(a, 200);
        playWell(b, 200);
        assertEquals(a.snapshot().score, b.snapshot().score);
        assertEquals(a.snapshot().time, b.snapshot().time, 0);
    }

    @Test
    public void saveAndRestoreKeepsTheWholeState() throws Exception {
        PlantGame g = new PlantGame(14);
        playWell(g, 60);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(g);
        }
        PlantGame copy;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            copy = (PlantGame) in.readObject();
        }
        // Both continue identically, including the random weather.
        playWell(g, 100);
        playWell(copy, 100);
        assertEquals(g.snapshot().score, copy.snapshot().score);
        assertEquals(g.snapshot().stage, copy.snapshot().stage);
        assertEquals(g.snapshot().water, copy.snapshot().water, 0);
    }

    @Test
    public void shrinkingAndRegrowingEarnsNoExtraPoints() {
        PlantGame g = new PlantGame(15);
        g.setStage(0, 99.95);
        g.step();
        int afterFirstClimb = g.snapshot().score;
        assertEquals(PlantGame.STAGE_POINTS, afterFirstClimb);
        g.setStage(0, 99.95); // as if it shrank back
        g.step();
        assertEquals(afterFirstClimb, g.snapshot().score);
    }

    @Test
    public void fasterBloomScoresHigher() {
        PlantGame fast = new PlantGame(16);
        PlantGame slow = new PlantGame(16);
        fast.setStage(PlantGame.STAGES - 1, 99.95);
        slow.setStage(PlantGame.STAGES - 1, 99.95);
        slow.setTime(PlantGame.DAY_LENGTH * 4);
        fast.step();
        slow.step();
        assertTrue(fast.snapshot().score > slow.snapshot().score);
    }

    @Test
    public void lostGameRemembersTheHighestStage() {
        PlantGame g = new PlantGame(17);
        g.setStage(2, 99.95);
        g.step();
        run(g, 200); // neglected: shrinks back stage by stage, then dies
        Snapshot s = g.snapshot();
        assertEquals(Result.LOST, s.result);
        assertEquals(0, s.stage);
        assertEquals(3, s.bestStage);
    }

    /** Records each weather start as "step:event" while keeping the plant alive. */
    private static List<String> forecast(PlantGame g, int steps, boolean thriving) {
        List<String> starts = new java.util.ArrayList<>();
        for (int i = 0; i < steps; i++) {
            // the thriving player stays in the band; the other one is out of it 40% of the time
            boolean inBand = thriving || i % 10 < 6;
            g.setLevels(inBand ? 60 : 90, 60);
            g.step();
            for (Event e : g.drainEvents()) {
                if (e == Event.STORM_START || e == Event.HEAT_START) starts.add(i + ":" + e);
            }
        }
        assertEquals(Result.PLAYING, g.snapshot().result);
        return starts;
    }

    @Test
    public void sameSeedGivesEveryPlayerTheSameWeather() {
        PlantGame good = new PlantGame(18);
        PlantGame struggling = new PlantGame(18);
        List<String> a = forecast(good, 1200, true);
        List<String> b = forecast(struggling, 1200, false);
        assertTrue(good.snapshot().stage > struggling.snapshot().stage);
        assertTrue("too few weather events: " + a, a.size() >= 3);
        assertEquals(a, b);
    }

    @Test
    public void shownPercentAgreesWithTheVerdict() {
        assertEquals(39, PlantGame.displayPercent(39.6));
        assertEquals(40, PlantGame.displayPercent(40.0));
        assertEquals(80, PlantGame.displayPercent(79.6));
        assertEquals(81, PlantGame.displayPercent(80.4));
        assertEquals(55, PlantGame.displayPercent(55.4));
    }

    @Test
    public void weatherAdviceDependsOnTheLevels() {
        assertEquals(PlantGame.Advice.HEAT_WATER, PlantGame.advice(Weather.HEAT_WAVE, 55, 60));
        assertEquals(PlantGame.Advice.HEAT_WAIT, PlantGame.advice(Weather.HEAT_WAVE, 85, 60));
        assertEquals(PlantGame.Advice.STORM_FEED, PlantGame.advice(Weather.STORM, 60, 50));
        assertEquals(PlantGame.Advice.STORM_WAIT, PlantGame.advice(Weather.STORM, 60, 90));
        assertEquals(PlantGame.Advice.NONE, PlantGame.advice(Weather.CLEAR, 10, 10));
    }
}
