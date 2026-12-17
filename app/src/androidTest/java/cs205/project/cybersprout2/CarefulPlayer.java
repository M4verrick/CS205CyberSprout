package cs205.project.cybersprout2;

import android.app.Instrumentation;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import cs205.project.cybersprout2.logic.PlantGame.Snapshot;
import cs205.project.cybersprout2.logic.PlantGame.Weather;

/** A careful one-finger player that plays through real touch events: left feeds, right waters. */
final class CarefulPlayer {
    static final int NONE = 0;
    static final int FEED = 1;
    static final int WATER = 2;

    private final Instrumentation ins;
    private final View area;
    private int held = NONE;
    private long downTime;

    CarefulPlayer(Instrumentation ins, View playArea) {
        this.ins = ins;
        area = playArea;
    }

    /** Looks at the garden and holds what it needs. Returns what it is now holding. */
    int play(Snapshot s) {
        // Plan like a player: dry out before a storm, keep extra water in a heat wave.
        double waterTarget = s.weather == Weather.STORM || s.upcoming == Weather.STORM ? 48
                : s.weather == Weather.HEAT_WAVE ? 68 : 60;
        int want = NONE;
        if (s.water < waterTarget && s.water - waterTarget <= s.nutrients - 60) want = WATER;
        else if (s.nutrients < 60) want = FEED;
        hold(want);
        return want;
    }

    /** Press, move or lift the finger. */
    void hold(int side) {
        if (side == held) return;
        long now = SystemClock.uptimeMillis();
        if (held != NONE) send(now, MotionEvent.ACTION_UP, held);
        held = side;
        if (side != NONE) {
            downTime = now;
            send(now, MotionEvent.ACTION_DOWN, side);
        }
    }

    private void send(long now, int action, int side) {
        // Measured on every touch: the screen size may still be settling when the test starts.
        int w = area.getWidth();
        float x = side == WATER ? w * 0.78f : w * 0.22f;
        MotionEvent e = MotionEvent.obtain(downTime, now, action, x, area.getHeight() * 0.62f, 0);
        ins.sendPointerSync(e);
        e.recycle();
    }
}
