package cs205.project.cybersprout2;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Switch;
import android.widget.TextView;

import java.time.Instant;
import java.time.LocalDate;

import cs205.project.cybersprout2.logic.Daily;

/** Main menu: play, the daily garden, how to play, best scores, sound and vibration. */
public class MainActivity extends Activity {
    private TextView best;
    private TextView dailyLine;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        best = findViewById(R.id.best_score);
        dailyLine = findViewById(R.id.daily_line);

        findViewById(R.id.play).setOnClickListener(v -> startActivity(new Intent(this, GameActivity.class)));
        findViewById(R.id.daily).setOnClickListener(v -> startActivity(
                new Intent(this, GameActivity.class).putExtra(GameActivity.EXTRA_DAILY, true)));
        findViewById(R.id.how_to_play).setOnClickListener(v -> startActivity(
                new Intent(this, GameActivity.class).putExtra(GameActivity.EXTRA_TUTORIAL, true)));

        Switch sound = findViewById(R.id.sound);
        sound.setChecked(Prefs.sound(this));
        sound.setOnCheckedChangeListener((b, on) -> Prefs.setSound(this, on));
        Switch vibration = findViewById(R.id.vibration);
        vibration.setChecked(Prefs.vibration(this));
        vibration.setOnCheckedChangeListener((b, on) -> Prefs.setVibration(this, on));

        // Android 15+ draws behind the system bars; keep the menu clear of them, but let the
        // dark ground under the buttons run to the bottom edge.
        View root = findViewById(R.id.menu_root);
        View controls = findViewById(R.id.controls);
        int controlsBottom = controls.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, 0);
            controls.setPadding(controls.getPaddingLeft(), controls.getPaddingTop(),
                    controls.getPaddingRight(), controlsBottom + i.bottom);
            return insets;
        });
        // The planter in the backdrop stands on the buttons, wherever the layout puts them.
        MenuScene scene = findViewById(R.id.scene);
        View tagline = findViewById(R.id.tagline);
        ((View) controls.getParent()).addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            View above = best.getVisibility() == View.VISIBLE ? best : tagline;
            int offset = root.getPaddingTop() - root.getScrollY();
            scene.setSpace(above.getBottom() + offset, controls.getTop() + offset);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        int score = Prefs.best(this);
        best.setVisibility(score == 0 ? View.GONE : View.VISIBLE);
        best.setText(getString(R.string.menu_best, score));

        LocalDate today = Daily.dateAt(Instant.now());
        String date = GameActivity.shortDate(today);
        Prefs.DailyBest run = Prefs.dailyBest(this, today);
        if (run == null) dailyLine.setText(getString(R.string.menu_daily_new, date));
        else if (run.bloomed) dailyLine.setText(getString(R.string.menu_daily_bloomed, date, run.score,
                GameActivity.clock(run.seconds)));
        else dailyLine.setText(getString(R.string.menu_daily_best, date, run.score));
    }
}
