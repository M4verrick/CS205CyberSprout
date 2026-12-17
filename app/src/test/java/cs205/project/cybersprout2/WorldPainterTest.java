package cs205.project.cybersprout2;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WorldPainterTest {

    @Test
    public void emptyBarHasNoFill() {
        assertEquals(0, WorldPainter.fillWidth(300, 0), 0);
    }

    @Test
    public void fillIsProportionalAndClamped() {
        assertEquals(150, WorldPainter.fillWidth(300, 50), 1e-3);
        assertEquals(300, WorldPainter.fillWidth(300, 120), 1e-3);
    }
}
