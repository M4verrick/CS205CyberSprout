package cs205.project.cybersprout2.logic;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class FixedStepLoopTest {
    private static final long MS = 1_000_000L;

    @Test
    public void firstFrameRunsNoSteps() {
        FixedStepLoop loop = new FixedStepLoop(0.1, 0.25);
        assertEquals(0, loop.advance(5_000 * MS, 1));
    }

    @Test
    public void unevenFramesGiveTheSameStepsAsEvenOnes() {
        FixedStepLoop even = new FixedStepLoop(0.1, 0.25);
        FixedStepLoop uneven = new FixedStepLoop(0.1, 0.25);
        even.advance(0, 1);
        uneven.advance(0, 1);
        int evenSteps = 0;
        int unevenSteps = 0;
        long t = 0;
        for (int i = 1; i <= 600; i++) {
            evenSteps += even.advance(i * 16_666_667L, 1);
            t += (i % 3 == 0) ? 40 * MS : 5 * MS; // jittery frames, 50 ms per 3 frames
            unevenSteps += uneven.advance(t, 1);
        }
        assertEquals(100, evenSteps);       // 10 s of frames, 0.1 s per step
        assertEquals(100, unevenSteps);     // 10 s too
    }

    @Test
    public void longStallIsCapped() {
        FixedStepLoop loop = new FixedStepLoop(0.1, 0.25);
        loop.advance(0, 1);
        assertEquals(2, loop.advance(10_000 * MS, 1)); // 10 s stall counts as 0.25 s
        assertEquals(0.25, loop.frameSeconds(), 1e-9);
    }

    @Test
    public void resetForgetsPausedTime() {
        FixedStepLoop loop = new FixedStepLoop(0.1, 10);
        loop.advance(0, 1);
        loop.advance(50 * MS, 1);
        loop.reset();
        assertEquals(0, loop.advance(60_000 * MS, 1)); // a minute paused is not replayed
        assertEquals(1, loop.advance(60_100 * MS, 1));
    }

    @Test
    public void timeScaleSpeedsUpTheRules() {
        FixedStepLoop loop = new FixedStepLoop(0.1, 0.25);
        loop.advance(0, 4);
        assertEquals(8, loop.advance(200 * MS, 4));
    }

    @Test
    public void clockGoingBackwardsDoesNothing() {
        FixedStepLoop loop = new FixedStepLoop(0.1, 0.25);
        loop.advance(1_000 * MS, 1);
        assertEquals(0, loop.advance(500 * MS, 1));
    }
}
