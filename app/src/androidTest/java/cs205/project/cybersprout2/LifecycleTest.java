package cs205.project.cybersprout2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;
import org.junit.runner.RunWith;

import cs205.project.cybersprout2.logic.PlantGame;

/** Recreating the activity (rotation, or coming back after process death) keeps the garden. */
@RunWith(AndroidJUnit4.class)
public class LifecycleTest {

    private static long threadsNamed(String name) {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.getName().equals(name) && t.isAlive()).count();
    }

    @Test
    public void recreateKeepsStatePausesAndDoesNotLeakThreads() {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ctx.getSharedPreferences("cybersprout", Context.MODE_PRIVATE).edit().clear()
                .putBoolean("tutorial_seen", true).putBoolean("sound", false).commit();
        Intent intent = new Intent(ctx, GameActivity.class)
                .putExtra(GameActivity.EXTRA_TIME_SCALE, 4.0);
        try (ActivityScenario<GameActivity> scenario = ActivityScenario.launch(intent)) {
            SystemClock.sleep(3000);
            AtomicReference<PlantGame.Snapshot> before = new AtomicReference<>();
            scenario.onActivity(a -> {
                assertEquals(GameActivity.Mode.PLAYING, a.mode);
                before.set(a.game.snapshot());
            });
            assertTrue("rules did not run", before.get().time > 5);

            for (int i = 0; i < 3; i++) {
                scenario.recreate();
                SystemClock.sleep(1000);
            }
            scenario.onActivity(a -> {
                PlantGame.Snapshot after = a.game.snapshot();
                assertEquals(GameActivity.Mode.PAUSED, a.mode);
                assertTrue(after.time >= before.get().time);
                assertEquals(before.get().stage, after.stage);
            });
            assertEquals(1, threadsNamed("GameThread"));
            assertEquals(1, threadsNamed("SkyThread"));
        }
    }
}
