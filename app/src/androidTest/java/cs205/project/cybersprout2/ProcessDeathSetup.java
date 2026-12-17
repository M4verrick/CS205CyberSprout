package cs205.project.cybersprout2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import cs205.project.cybersprout2.logic.PlantGame;
import cs205.project.cybersprout2.logic.PlantGame.Snapshot;
import cs205.project.cybersprout2.logic.PlantGame.Weather;

/**
 * First half of the process-death check in tools/emulator_run.sh: opens the app from the
 * launcher, plays until the garden has a score and a storm is raging, then goes home. The
 * script starts the app first and attaches this test with --no-restart, so Android does not
 * force-stop the app when the test process dies; it kills the process while this test waits,
 * then reopens the app.
 */
@RunWith(AndroidJUnit4.class)
public class ProcessDeathSetup {
    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();

    @Test
    public void playIntoAStormThenLeave() {
        Context ctx = ins.getTargetContext();
        ctx.getSharedPreferences("cybersprout", Context.MODE_PRIVATE).edit().clear()
                .putBoolean("sound", false).putBoolean("vibration", false)
                .putBoolean("tutorial_seen", true).commit();
        Activity menu = ins.startActivitySync(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(ctx, MainActivity.class.getName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        Instrumentation.ActivityMonitor monitor = ins.addMonitor(GameActivity.class.getName(), null, false);
        menu.startActivity(new Intent(menu, GameActivity.class)
                .putExtra(GameActivity.EXTRA_TIME_SCALE, 3.0)
                .putExtra(GameActivity.EXTRA_SEED, 7L));
        GameActivity a = (GameActivity) ins.waitForMonitorWithTimeout(monitor, 10_000);
        SystemClock.sleep(1000);

        CarefulPlayer player = new CarefulPlayer(ins, a.findViewById(R.id.game_view));
        long end = SystemClock.uptimeMillis() + 200_000;
        PlantGame game = (PlantGame) field(a, "game");
        Snapshot s = game.snapshot();
        while (SystemClock.uptimeMillis() < end && !(s.score > 0 && s.weather == Weather.STORM)) {
            assertEquals(PlantGame.Result.PLAYING, s.result);
            player.play(s);
            SystemClock.sleep(80);
            s = game.snapshot();
        }
        player.hold(CarefulPlayer.NONE);
        assertTrue("no storm after scoring", s.score > 0 && s.weather == Weather.STORM);
        ins.getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        SystemClock.sleep(3000);
        assertEquals("PAUSED", String.valueOf(field(a, "mode")));
        Log.i("ProcessDeathSetup", "ready: left the app in a storm with score " + s.score);
        // The script kills the process now. Returning would let the test runner close the
        // activities, which is not what Android does to an app it kills in the background.
        SystemClock.sleep(60_000);
    }

    /**
     * Attached to an already running app (--no-restart), this test lives in another class
     * loader, so package-private members of the app are reached by reflection.
     */
    private static Object field(Object owner, String name) {
        try {
            java.lang.reflect.Field f = owner.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
