package cs205.project.cybersprout2.logic;

/**
 * Turns uneven frame times into a whole number of fixed rule steps (an accumulator).
 *
 * Frames on a phone arrive every 8 to 50 ms, but the rules must advance by exactly
 * STEP_SECONDS each time so that the game plays the same at any frame rate.
 * Integer nanoseconds avoid floating-point drift.
 */
public final class FixedStepLoop {
    private final long stepNanos;
    private final long maxFrameNanos;
    private long lastNanos = -1;
    private long accumulator = 0;
    private double frameSeconds = 0;

    /**
     * @param stepSeconds  simulated time per rule step
     * @param maxFrameSeconds a longer frame (a stall or a debugger) is cut to this,
     *                        so the game never tries to catch up with hundreds of steps
     */
    public FixedStepLoop(double stepSeconds, double maxFrameSeconds) {
        this.stepNanos = Math.round(stepSeconds * 1e9);
        this.maxFrameNanos = Math.round(maxFrameSeconds * 1e9);
    }

    /** Call once per frame. Returns how many rule steps to run now. */
    public int advance(long nowNanos, double timeScale) {
        if (lastNanos < 0) {
            lastNanos = nowNanos;
            frameSeconds = 0;
            return 0;
        }
        long frame = Math.min(Math.max(0, nowNanos - lastNanos), maxFrameNanos);
        lastNanos = nowNanos;
        frameSeconds = frame / 1e9;
        accumulator += Math.round(frame * timeScale);
        int steps = (int) (accumulator / stepNanos);
        accumulator -= steps * stepNanos;
        return steps;
    }

    /** Real seconds since the previous frame (after the cap), for smooth animation. */
    public double frameSeconds() {
        return frameSeconds;
    }

    /** Forget the last frame time, so time spent paused is not replayed on resume. */
    public void reset() {
        lastNanos = -1;
        accumulator = 0;
    }
}
