package cs205.project.cybersprout2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.MotionEvent;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

/** The first-game lessons wait for the player and give the band lesson its full four seconds. */
@RunWith(AndroidJUnit4.class)
public class CoachTest {
    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();

    @Test
    public void lessonsKeepTheirPace() {
        Context ctx = ins.getTargetContext();
        ctx.getSharedPreferences("cybersprout", Context.MODE_PRIVATE).edit().clear()
                .putBoolean("sound", false).putBoolean("vibration", false).commit();
        GameActivity a = (GameActivity) ins.startActivitySync(new Intent(ctx, GameActivity.class)
                .putExtra(GameActivity.EXTRA_SEED, 7L).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(1000);
        assertEquals(1, a.coachStep);
        int w = a.findViewById(R.id.game_view).getWidth();
        int h = a.findViewById(R.id.game_view).getHeight();

        SystemClock.sleep(1500);
        assertEquals("lesson moved on without the player", 1, a.coachStep);
        long down = touch(MotionEvent.ACTION_DOWN, w * 0.8f, h * 0.6f, 0);
        assertTrue(waitFor(a, 2, 5000));
        touch(MotionEvent.ACTION_UP, w * 0.8f, h * 0.6f, down);

        down = touch(MotionEvent.ACTION_DOWN, w * 0.2f, h * 0.6f, 0);
        long feedStart = SystemClock.uptimeMillis();
        assertTrue(waitFor(a, 3, 5000));
        long feedTook = SystemClock.uptimeMillis() - feedStart;
        touch(MotionEvent.ACTION_UP, w * 0.2f, h * 0.6f, down);
        assertTrue("feeding lesson took " + feedTook + " ms", feedTook >= 600);

        long bandStart = SystemClock.uptimeMillis();
        assertTrue(waitFor(a, 0, 10000));
        long bandTook = SystemClock.uptimeMillis() - bandStart;
        assertTrue("band lesson took " + bandTook + " ms", bandTook >= 3800);
        a.finish();
    }

    private long touch(int action, float x, float y, long downTime) {
        long now = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(downTime == 0 ? now : downTime, now, action, x, y, 0);
        ins.sendPointerSync(e);
        e.recycle();
        return downTime == 0 ? now : downTime;
    }

    private static boolean waitFor(GameActivity a, int step, long timeoutMs) {
        long end = SystemClock.uptimeMillis() + timeoutMs;
        while (SystemClock.uptimeMillis() < end) {
            if (a.coachStep == step) return true;
            SystemClock.sleep(20);
        }
        return false;
    }
}
