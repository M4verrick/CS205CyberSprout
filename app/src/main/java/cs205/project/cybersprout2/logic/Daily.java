package cs205.project.cybersprout2.logic;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** The daily garden: one seed per Singapore calendar day, so everyone gets the same weather. */
public final class Daily {
    public static final ZoneId SINGAPORE = ZoneId.of("Asia/Singapore");

    private Daily() {
    }

    public static LocalDate dateAt(Instant now) {
        return now.atZone(SINGAPORE).toLocalDate();
    }

    public static long seed(LocalDate date) {
        // Spread consecutive days apart; java.util.Random gives similar first draws for close seeds.
        return date.toEpochDay() * 0x9E3779B97F4A7C15L;
    }
}
