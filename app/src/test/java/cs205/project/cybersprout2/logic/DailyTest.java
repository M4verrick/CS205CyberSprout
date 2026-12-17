package cs205.project.cybersprout2.logic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.Test;

public class DailyTest {

    @Test
    public void theDayChangesAtSingaporeMidnight() {
        // 15:59 UTC is 23:59 in Singapore; one minute later it is the next day there.
        assertEquals(LocalDate.of(2026, 12, 17), Daily.dateAt(Instant.parse("2026-12-17T15:59:00Z")));
        assertEquals(LocalDate.of(2026, 12, 18), Daily.dateAt(Instant.parse("2026-12-17T16:00:00Z")));
    }

    @Test
    public void eachDayHasItsOwnSeed() {
        LocalDate day = LocalDate.of(2026, 12, 17);
        assertEquals(Daily.seed(day), Daily.seed(LocalDate.of(2026, 12, 17)));
        assertNotEquals(Daily.seed(day), Daily.seed(day.plusDays(1)));
    }
}
