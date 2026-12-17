package cs205.project.cybersprout2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;
import org.junit.runner.RunWith;

import cs205.project.cybersprout2.logic.PlantGame;
import cs205.project.cybersprout2.logic.PlantGame.Snapshot;
import cs205.project.cybersprout2.logic.PlantGame.Weather;

/**
 * Plays one whole first game through real touch events, like a careful one-finger player:
 * the first-game lessons, weather, a pause, the results and the menu afterwards. Rules run
 * 3x faster (debug-only extra) so a game takes about a minute and a half. Screenshots go to
 * the app's external files folder; tools/emulator_run.sh pulls them. Pass "-e daily true"
 * to play today's daily garden instead of a fixed seed, "-e lessons false" to skip the lessons.
 */
@RunWith(AndroidJUnit4.class)
public class FullGameTest {
    private final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    private final Set<String> taken = new HashSet<>();
    private File dir;

    @Test
    public void playOneFullGameToFullBloom() throws Exception {
        Context ctx = ins.getTargetContext();
        dir = new File(ctx.getExternalFilesDir(null), "screens");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        // "-e lessons false" plays as a returning player, without the first-game lessons.
        boolean lessons = !"false".equals(InstrumentationRegistry.getArguments().getString("lessons"));
        ctx.getSharedPreferences("cybersprout", Context.MODE_PRIVATE).edit().clear()
                .putBoolean("sound", false).putBoolean("vibration", false)
                .putBoolean("tutorial_seen", !lessons).commit();

        boolean daily = "true".equals(InstrumentationRegistry.getArguments().getString("daily"));
        Intent intent = new Intent(ctx, GameActivity.class)
                .putExtra(GameActivity.EXTRA_TIME_SCALE, 3.0)
                .putExtra(GameActivity.EXTRA_SEED, 7L)
                .putExtra(GameActivity.EXTRA_DAILY, daily)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        GameActivity a = (GameActivity) ins.startActivitySync(intent);
        SystemClock.sleep(1500);
        assertEquals(GameActivity.Mode.PLAYING, a.mode);
        assertEquals("first game starts with the watering lesson", lessons ? 1 : 0, a.coachStep);
        shot("01_first_lesson");

        CarefulPlayer player = new CarefulPlayer(ins, a.findViewById(R.id.game_view));
        long end = SystemClock.uptimeMillis() + 240_000;
        boolean paused = false;
        while (SystemClock.uptimeMillis() < end) {
            Snapshot s = a.game.snapshot();
            if (s.result != PlantGame.Result.PLAYING) break;
            int want = player.play(s);

            if (a.coachStep == 2) shotOnce("02_second_lesson");
            int[] shown = new int[1];
            ins.runOnMainSync(() -> shown[0] = messagesShown(a));
            assertTrue("more than one message under the panel", shown[0] <= 1);
            if (want == CarefulPlayer.WATER && s.stage >= 1) shotOnce("03_watering");
            if (want == CarefulPlayer.FEED && s.stage >= 2) shotOnce("04_feeding");
            if (s.weather == Weather.HEAT_WAVE) shotOnce("05_heat_wave");
            if (s.weather == Weather.STORM && s.time > 5) shotOnce("06_storm");
            if (!s.day && s.dayPhase > 0.75) shotOnce("07_night");
            if (s.upcoming != null && a.coachStep == 0 && !paused) {
                // Pause during a weather warning: the clock stops and the warning comes back.
                player.hold(CarefulPlayer.NONE);
                ins.runOnMainSync(() -> a.findViewById(R.id.pause_button).performClick());
                ins.waitForIdleSync();
                assertEquals(GameActivity.Mode.PAUSED, a.mode);
                double before = a.game.snapshot().time;
                SystemClock.sleep(1500);
                shot("08_paused");
                assertEquals("time moved while paused", before, a.game.snapshot().time, 0);
                ins.runOnMainSync(() -> a.findViewById(R.id.card_primary).performClick());
                ins.waitForIdleSync();
                TextView weather = a.findViewById(R.id.weather);
                assertEquals("weather warning lost after resume", View.VISIBLE, weather.getVisibility());
                assertTrue(weather.getText().length() > 0);
                paused = true;
            }
            SystemClock.sleep(80);
        }
        player.hold(CarefulPlayer.NONE);
        SystemClock.sleep(1500);
        Snapshot s = a.game.snapshot();
        Log.i("FullGameTest", "result=" + s.result + " stage=" + s.stage + " time=" + s.time + " score=" + s.score);
        shot("09_results");
        assertEquals(PlantGame.Result.WON, s.result);
        assertEquals(GameActivity.Mode.FINISHED, a.mode);
        assertTrue("never paused during a weather warning", paused);
        assertEquals(0, a.coachStep);
        assertTrue(Prefs.tutorialSeen(ctx));
        assertEquals(View.VISIBLE, a.findViewById(R.id.results).getVisibility());
        assertEquals(s.score, Prefs.best(ctx));
        a.finish();

        Activity menu = ins.startActivitySync(new Intent(ctx, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(1500);
        shot("10_menu");
        menu.finish();
    }

    private static int messagesShown(GameActivity a) {
        int n = 0;
        for (int id : new int[]{R.id.weather, R.id.toast, R.id.coach}) {
            if (a.findViewById(id).getVisibility() == View.VISIBLE) n++;
        }
        return n;
    }

    private void shotOnce(String name) throws Exception {
        if (taken.add(name)) shot(name);
    }

    private void shot(String name) throws Exception {
        Bitmap b = ins.getUiAutomation().takeScreenshot();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        b.recycle();
    }
}
