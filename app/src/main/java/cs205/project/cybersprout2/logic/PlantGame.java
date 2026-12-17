package cs205.project.cybersprout2.logic;

import java.io.IOException;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The game rules, with no Android code, so they run in plain JVM tests.
 *
 * Every public method is synchronized: the game thread calls step(), the UI thread
 * calls setTools() and saves the state, so they all share this one lock.
 */
public final class PlantGame implements Serializable {
    private static final long serialVersionUID = 1L;

    public enum Weather { CLEAR, HEAT_WAVE, STORM }
    public enum Result { PLAYING, WON, LOST }
    public enum Level { LOW, OK, HIGH }
    public enum Event { STAGE_UP, STAGE_DOWN, WEATHER_WARNING, HEAT_START, STORM_START, WEATHER_END, WON, LOST }

    /** Rules advance in fixed steps of this many simulated seconds. */
    public static final double STEP_SECONDS = 0.1;
    /** Seven plant pictures: stage 0 (seed) to stage 6 (full bloom). */
    public static final int STAGES = 7;
    /** Water and nutrients must both stay inside this band for the plant to grow. */
    public static final double IDEAL_LOW = 40;
    public static final double IDEAL_HIGH = 80;
    /** One full day plus night, in simulated seconds. The first 60% is daylight. */
    public static final double DAY_LENGTH = 90;
    static final double DAYLIGHT_SHARE = 0.6;
    /** A weather event is announced this many seconds before it starts. */
    public static final double WARNING_SECONDS = 4;

    static final double WATER_RATE = 15;      // per second while the can is held
    static final double FEED_RATE = 12;       // per second while the fertiliser is held
    static final double WATER_LOSS = 3.0;     // per second, before difficulty and weather
    static final double NUTRIENT_LOSS = 2.2;  // per second, before difficulty and weather
    static final double STORM_RAIN = 5;       // water added per second during a storm
    static final double HEAT_FACTOR = 2;      // water loss multiplier in a heat wave
    static final double WASHOUT_FACTOR = 2.5; // nutrient loss multiplier in a storm
    static final double GROW_DAY = 5;         // growth per second when healthy in daylight
    static final double GROW_NIGHT = 2;       // growth per second when healthy at night
    static final double WILT = 4;             // growth lost per second when unhealthy
    static final double FIRST_WEATHER_AT = 25;
    static final int STAGE_POINTS = 300;
    static final int WIN_BONUS = 2000;

    private final Random random;
    private int stage = 0;
    private double growth = 30;
    private double water = 70;
    private double nutrients = 70;
    private double time = 0;
    private Weather weather = Weather.CLEAR;
    private double weatherLeft = 0;
    private Weather upcoming = null;
    private double untilNextWeather = FIRST_WEATHER_AT;
    private Result result = Result.PLAYING;
    private int score = 0;
    private int bestStage = 0;
    private boolean watering;
    private boolean feeding;
    private final ArrayList<Event> events = new ArrayList<>();

    public PlantGame(long seed) {
        random = new Random(seed);
    }

    /** Input from the UI thread: which tools the player is holding right now. */
    public synchronized void setTools(boolean watering, boolean feeding) {
        this.watering = watering;
        this.feeding = feeding;
    }

    /** Advance the rules by one fixed step. Called only by the game thread. */
    public synchronized void step() {
        if (result != Result.PLAYING) return;
        double dt = STEP_SECONDS;
        time += dt;
        updateWeather(dt);

        double difficulty = difficulty();
        boolean day = isDay(time);
        double waterLoss = WATER_LOSS * difficulty * (day ? 1 : 0.6)
                * (weather == Weather.HEAT_WAVE ? HEAT_FACTOR : 1);
        double rain = weather == Weather.STORM ? STORM_RAIN : 0;
        double nutrientLoss = NUTRIENT_LOSS * difficulty * (weather == Weather.STORM ? WASHOUT_FACTOR : 1);
        water = clamp(water + dt * ((watering ? WATER_RATE : 0) + rain - waterLoss));
        nutrients = clamp(nutrients + dt * ((feeding ? FEED_RATE : 0) - nutrientLoss));

        if (healthy()) {
            growth += dt * (day ? GROW_DAY : GROW_NIGHT);
        } else {
            growth -= dt * WILT;
        }

        if (growth >= 100) {
            if (stage == STAGES - 1) {
                growth = 100;
                // win bonus, plus a speed bonus for blooming in under ten minutes
                score += WIN_BONUS + (int) Math.round(5 * Math.max(0, 600 - time));
                finish(Result.WON, Event.WON);
            } else {
                stage++;
                growth = 0;
                if (stage > bestStage) { // only new heights score, so shrinking and regrowing earns nothing
                    bestStage = stage;
                    score += STAGE_POINTS;
                }
                events.add(Event.STAGE_UP);
            }
        } else if (growth < 0) {
            if (stage == 0) {
                growth = 0;
                finish(Result.LOST, Event.LOST);
            } else {
                stage--;
                growth = 50;
                events.add(Event.STAGE_DOWN);
            }
        }
    }

    private void finish(Result r, Event e) {
        result = r;
        watering = false;
        feeding = false;
        events.add(e);
    }

    private void updateWeather(double dt) {
        if (weather != Weather.CLEAR) {
            weatherLeft -= dt;
            if (weatherLeft <= 0) {
                weather = Weather.CLEAR;
                untilNextWeather = (15 + random.nextDouble() * 20) / weatherPace();
                events.add(Event.WEATHER_END);
            }
            return;
        }
        untilNextWeather -= dt;
        if (upcoming == null && untilNextWeather <= WARNING_SECONDS) {
            // Heat waves need the sun; at night only storms come.
            boolean dayAtStart = isDay(time + WARNING_SECONDS);
            upcoming = dayAtStart && random.nextBoolean() ? Weather.HEAT_WAVE : Weather.STORM;
            events.add(Event.WEATHER_WARNING);
        }
        if (upcoming != null && untilNextWeather <= 0) {
            weather = upcoming;
            upcoming = null;
            weatherLeft = 7 + random.nextDouble() * 5;
            events.add(weather == Weather.STORM ? Event.STORM_START : Event.HEAT_START);
        }
    }

    /**
     * Weather comes more often as the garden ages. It depends on the clock and the seed only,
     * never on how the player is doing, so one seed gives everyone the same forecast.
     */
    private double weatherPace() {
        return Math.min(1.6, 1 + time / 500);
    }

    /** Rises with every stage, so the last stages need the most care. */
    private double difficulty() {
        return 1 + 0.1 * stage;
    }

    private boolean healthy() {
        return level(water) == Level.OK && level(nutrients) == Level.OK;
    }

    public static boolean isDay(double time) {
        return dayPhase(time) < DAYLIGHT_SHARE;
    }

    /** 0..1 position through the day-night cycle; daylight is the first 60%. */
    public static double dayPhase(double time) {
        return (time % DAY_LENGTH) / DAY_LENGTH;
    }

    public static Level level(double value) {
        if (value < IDEAL_LOW) return Level.LOW;
        if (value > IDEAL_HIGH) return Level.HIGH;
        return Level.OK;
    }

    /**
     * A level as a whole percentage that never contradicts level(): 39.6 shows as 39 (too low),
     * not 40, and 80.4 as 81 (too high), not 80.
     */
    public static int displayPercent(double value) {
        int shown = (int) Math.round(value);
        switch (level(value)) {
            case LOW:
                return Math.min(shown, (int) Math.ceil(IDEAL_LOW) - 1);
            case HIGH:
                return Math.max(shown, (int) Math.floor(IDEAL_HIGH) + 1);
            default:
                return shown;
        }
    }

    /** What to do in the current weather, given where the levels are now. */
    public enum Advice { NONE, HEAT_WATER, HEAT_WAIT, STORM_FEED, STORM_WAIT }

    public static Advice advice(Weather weather, double water, double nutrients) {
        if (weather == Weather.HEAT_WAVE) {
            // The heat only drains water; topping up an already high level overwaters.
            return level(water) == Level.HIGH ? Advice.HEAT_WAIT : Advice.HEAT_WATER;
        }
        if (weather == Weather.STORM) {
            return level(nutrients) == Level.HIGH ? Advice.STORM_WAIT : Advice.STORM_FEED;
        }
        return Advice.NONE;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(100, v));
    }

    /** Events since the last call, oldest first. The game thread forwards them to the UI. */
    public synchronized List<Event> drainEvents() {
        List<Event> out = new ArrayList<>(events);
        events.clear();
        return out;
    }

    /** An immutable copy of the state, safe to read on any thread. */
    public synchronized Snapshot snapshot() {
        return new Snapshot(this);
    }

    // Test hooks (package-private): put the game in a known situation.
    synchronized void setLevels(double water, double nutrients) {
        this.water = water;
        this.nutrients = nutrients;
    }

    synchronized void forceWeather(Weather w, double seconds) {
        weather = w;
        weatherLeft = seconds;
        upcoming = null;
        untilNextWeather = 1e9;
    }

    synchronized void setStage(int stage, double growth) {
        this.stage = stage;
        this.growth = growth;
    }

    synchronized void setTime(double time) {
        this.time = time;
    }

    // Saving happens on the UI thread while the game thread may still be stepping.
    private synchronized void writeObject(ObjectOutputStream out) throws IOException {
        out.defaultWriteObject();
    }

    public static final class Snapshot {
        public final int stage;
        public final double growth;
        public final double water;
        public final double nutrients;
        public final double time;
        public final Weather weather;
        public final Weather upcoming;
        public final Result result;
        public final int score;
        /** Highest stage reached; a lost game always ends back at stage 0. */
        public final int bestStage;
        public final boolean watering;
        public final boolean feeding;
        public final boolean healthy;
        public final double dayPhase;
        public final boolean day;

        private Snapshot(PlantGame g) {
            stage = g.stage;
            growth = g.growth;
            water = g.water;
            nutrients = g.nutrients;
            time = g.time;
            weather = g.weather;
            upcoming = g.upcoming;
            result = g.result;
            score = g.score;
            bestStage = g.bestStage;
            watering = g.watering;
            feeding = g.feeding;
            healthy = g.healthy();
            dayPhase = dayPhase(g.time);
            day = isDay(g.time);
        }
    }
}
