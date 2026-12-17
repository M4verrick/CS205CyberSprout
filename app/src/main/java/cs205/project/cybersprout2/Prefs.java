package cs205.project.cybersprout2;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.LocalDate;

/** Settings, the best score and today's daily-garden best, in SharedPreferences. */
final class Prefs {
    private static final String SOUND = "sound";
    private static final String VIBRATION = "vibration";
    private static final String BEST = "best_score";
    private static final String TUTORIAL_SEEN = "tutorial_seen";
    private static final String DAILY_DATE = "daily_date";
    private static final String DAILY_SCORE = "daily_score";
    private static final String DAILY_SECONDS = "daily_seconds";
    private static final String DAILY_BLOOMED = "daily_bloomed";

    /** The best daily-garden run of one day. */
    static final class DailyBest {
        final int score;
        final int seconds;
        final boolean bloomed;

        DailyBest(int score, int seconds, boolean bloomed) {
            this.score = score;
            this.seconds = seconds;
            this.bloomed = bloomed;
        }
    }

    private Prefs() {
    }

    private static SharedPreferences of(Context c) {
        return c.getSharedPreferences("cybersprout", Context.MODE_PRIVATE);
    }

    static boolean sound(Context c) {
        return of(c).getBoolean(SOUND, true);
    }

    static void setSound(Context c, boolean on) {
        of(c).edit().putBoolean(SOUND, on).apply();
    }

    static boolean vibration(Context c) {
        return of(c).getBoolean(VIBRATION, true);
    }

    static void setVibration(Context c, boolean on) {
        of(c).edit().putBoolean(VIBRATION, on).apply();
    }

    static int best(Context c) {
        return of(c).getInt(BEST, 0);
    }

    /** Saves the score if it beats the best one. Returns true when it is a new best. */
    static boolean offerScore(Context c, int score) {
        if (score <= best(c)) return false;
        of(c).edit().putInt(BEST, score).apply();
        return true;
    }

    /** The best run of the daily garden for that day, or null if it has not been played. */
    static DailyBest dailyBest(Context c, LocalDate day) {
        SharedPreferences p = of(c);
        if (!day.toString().equals(p.getString(DAILY_DATE, null))) return null;
        return new DailyBest(p.getInt(DAILY_SCORE, 0), p.getInt(DAILY_SECONDS, 0), p.getBoolean(DAILY_BLOOMED, false));
    }

    /** Keeps the run if it is that day's best. Returns true when it is. */
    static boolean offerDaily(Context c, LocalDate day, int score, int seconds, boolean bloomed) {
        DailyBest old = dailyBest(c, day);
        if (old != null && score <= old.score) return false;
        of(c).edit().putString(DAILY_DATE, day.toString()).putInt(DAILY_SCORE, score)
                .putInt(DAILY_SECONDS, seconds).putBoolean(DAILY_BLOOMED, bloomed).apply();
        return true;
    }

    static boolean tutorialSeen(Context c) {
        return of(c).getBoolean(TUTORIAL_SEEN, false);
    }

    static void setTutorialSeen(Context c) {
        of(c).edit().putBoolean(TUTORIAL_SEEN, true).apply();
    }
}
