package cs205.project.cybersprout2;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import cs205.project.cybersprout2.logic.Daily;
import cs205.project.cybersprout2.logic.PlantGame;
import cs205.project.cybersprout2.logic.PlantGame.Event;
import cs205.project.cybersprout2.logic.PlantGame.Level;
import cs205.project.cybersprout2.logic.PlantGame.Snapshot;
import cs205.project.cybersprout2.logic.PlantGame.Weather;

/**
 * Hosts the play area and the views over it: messages, first-game lessons, the pause card
 * and the results. The whole game state is saved in onSaveInstanceState, so rotation and
 * process death both come back to the same garden, paused.
 */
public class GameActivity extends Activity implements GameView.Listener {
    static final String EXTRA_TUTORIAL = "tutorial";
    static final String EXTRA_DAILY = "daily";
    /** Debug builds only: run the rules faster (used by the scripted emulator test). */
    static final String EXTRA_TIME_SCALE = "time_scale";
    static final String EXTRA_SEED = "seed";
    private static final String TAG = "CyberSprout";
    private static final long COACH_HOLD_MS = 700;
    private static final long COACH_BAND_MS = 4000;

    enum Mode { PLAYING, PAUSED, FINISHED }

    // Package-private so the instrumented tests can watch the game.
    PlantGame game;
    Mode mode;
    /** First-game lesson: 0 none, 1 water, 2 feed, 3 the ideal band. */
    int coachStep;

    private LocalDate daily; // null outside the daily garden
    private boolean newBest;
    private int previousBest;
    private long coachProgressMs;
    private long coachLastTick;
    private boolean coachWasDoing;
    private long toastUntil; // uptime when the current announcement ends
    private GameView gameView;
    private View pauseButton;
    private View messages;
    private TextView weather;
    private TextView toast;
    private View coach;
    private TextView coachText;
    private View cardScroll;
    private View results;
    private Feedback feedback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideToast = this::refreshMessages;
    private final Runnable statusTicker = new Runnable() {
        @Override
        public void run() {
            describeForAccessibility();
            refreshMessages(); // weather advice follows the levels as they change
            handler.postDelayed(this, 1000);
        }
    };
    private final Runnable coachTicker = new Runnable() {
        @Override
        public void run() {
            advanceCoach();
            scheduleCoachTick();
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_game);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowInsetsController bars = getWindow().getInsetsController();
        if (bars != null) {
            bars.hide(WindowInsets.Type.systemBars());
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
        View overlay = findViewById(R.id.overlay);
        View resultsContent = findViewById(R.id.results_content);
        findViewById(R.id.root).setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            overlay.setPadding(i.left, i.top, i.right, i.bottom);
            // The results' dark sky runs to the screen edge; only its content keeps clear.
            resultsContent.setPadding(i.left, i.top, i.right, i.bottom);
            return insets;
        });

        gameView = findViewById(R.id.game_view);
        pauseButton = findViewById(R.id.pause_button);
        messages = findViewById(R.id.messages);
        weather = findViewById(R.id.weather);
        toast = findViewById(R.id.toast);
        coach = findViewById(R.id.coach);
        coachText = findViewById(R.id.coach_text);
        cardScroll = findViewById(R.id.card_scroll);
        results = findViewById(R.id.results);
        feedback = new Feedback(this);
        pauseButton.setOnClickListener(v -> setMode(Mode.PAUSED));
        findViewById(R.id.coach_skip).setOnClickListener(v -> setCoachStep(0));
        findViewById(R.id.card_primary).setOnClickListener(v -> setMode(Mode.PLAYING));
        findViewById(R.id.card_secondary).setOnClickListener(v -> restart());
        findViewById(R.id.card_tertiary).setOnClickListener(v -> finish());
        findViewById(R.id.results_again).setOnClickListener(v -> restart());
        findViewById(R.id.results_menu).setOnClickListener(v -> finish());
        placeBelowPanel(messages);

        PlantGame restored = saved == null ? null : saved.getSerializable("game", PlantGame.class);
        if (restored != null) {
            game = restored;
            mode = Mode.valueOf(saved.getString("mode", Mode.PAUSED.name()));
            if (mode == Mode.PLAYING) mode = Mode.PAUSED;
            String day = saved.getString("daily");
            daily = day == null ? null : LocalDate.parse(day);
            newBest = saved.getBoolean("new_best");
            previousBest = saved.getInt("previous_best");
            coachStep = saved.getInt("coach_step");
            Log.i(TAG, "restored " + summary(game.snapshot()));
        } else {
            daily = getIntent().getBooleanExtra(EXTRA_DAILY, false) ? Daily.dateAt(Instant.now()) : null;
            game = new PlantGame(seed());
            mode = Mode.PLAYING;
            boolean tutorial = getIntent().getBooleanExtra(EXTRA_TUTORIAL, false) || !Prefs.tutorialSeen(this);
            coachStep = tutorial ? 1 : 0;
            if (daily != null) showToast(getString(R.string.daily_start, shortDate(daily)), 2500);
        }
        gameView.start(game, timeScale(), mode != Mode.PLAYING, this);
        setCoachStep(coachStep);
        setMode(mode);
        if (restored != null) Log.i(TAG, "restored mode=" + mode);

        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
                    if (mode == Mode.PLAYING) setMode(Mode.PAUSED);
                    else finish();
                });
    }

    private long seed() {
        if (daily != null) return Daily.seed(daily);
        return getIntent().getLongExtra(EXTRA_SEED, System.nanoTime());
    }

    private double timeScale() {
        boolean debuggable = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        double scale = getIntent().getDoubleExtra(EXTRA_TIME_SCALE, 1);
        return debuggable && scale > 0 && scale <= 10 ? scale : 1;
    }

    @Override
    protected void onResume() {
        super.onResume();
        feedback.startMusic();
        handler.post(statusTicker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mode == Mode.PLAYING) setMode(Mode.PAUSED);
        feedback.pauseMusic();
        handler.removeCallbacks(statusTicker);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putSerializable("game", game);
        out.putString("mode", mode.name());
        out.putString("daily", daily == null ? null : daily.toString());
        out.putBoolean("new_best", newBest);
        out.putInt("previous_best", previousBest);
        out.putInt("coach_step", coachStep);
        Log.i(TAG, "saved " + summary(game.snapshot()));
    }

    /** One line that tools/emulator_run.sh compares before and after a process kill. */
    private static String summary(Snapshot s) {
        return String.format(Locale.ROOT, "stage=%d growth=%.4f water=%.4f nutrients=%.4f time=%.1f"
                        + " weather=%s upcoming=%s score=%d", s.stage, s.growth, s.water, s.nutrients,
                s.time, s.weather, s.upcoming, s.score);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        feedback.release();
        super.onDestroy();
    }

    @Override
    public void onGameEvent(Event e) {
        if (isFinishing() || isDestroyed()) return;
        feedback.onEvent(e);
        Snapshot s = game.snapshot();
        switch (e) {
            case WEATHER_WARNING:
            case HEAT_START:
            case STORM_START:
                refreshMessages();
                break;
            case WEATHER_END:
                showToast(getString(R.string.weather_none), 2000);
                break;
            case STAGE_UP:
                showToast(getString(R.string.event_stage_up, s.stage + 1, PlantGame.STAGES), 2000);
                break;
            case STAGE_DOWN:
                showToast(getString(R.string.event_stage_down, s.stage + 1), 2500);
                break;
            case WON:
            case LOST:
                Prefs.DailyBest today = daily == null ? null : Prefs.dailyBest(this, daily);
                previousBest = daily == null ? Prefs.best(this) : today == null ? 0 : today.score;
                newBest = Prefs.offerScore(this, s.score);
                if (daily != null) {
                    newBest = Prefs.offerDaily(this, daily, s.score, (int) s.time, e == Event.WON);
                }
                setMode(Mode.FINISHED);
                break;
        }
    }

    /** The weather line for the current state, or 0 for none; advice follows the levels. */
    private static int weatherLine(Snapshot s) {
        switch (PlantGame.advice(s.weather, s.water, s.nutrients)) {
            case HEAT_WATER:
                return R.string.weather_heat;
            case HEAT_WAIT:
                return R.string.weather_heat_wait;
            case STORM_FEED:
                return R.string.weather_storm;
            case STORM_WAIT:
                return R.string.weather_storm_wait;
            default:
                if (s.upcoming == Weather.HEAT_WAVE) return R.string.weather_warn_heat;
                if (s.upcoming == Weather.STORM) return R.string.weather_warn_storm;
                return 0;
        }
    }

    /**
     * One message at a time under the panel: the weather line first, then the lesson, then a
     * short announcement. All three are rebuilt from the current state, so a pause loses none.
     */
    private void refreshMessages() {
        boolean playing = mode == Mode.PLAYING;
        int line = weatherLine(game.snapshot());
        if (line != 0) weather.setText(line);
        boolean showWeather = playing && line != 0;
        boolean showCoach = playing && !showWeather && coachStep != 0;
        boolean showToast = playing && !showWeather && !showCoach && SystemClock.uptimeMillis() < toastUntil;
        weather.setVisibility(showWeather ? View.VISIBLE : View.GONE);
        coach.setVisibility(showCoach ? View.VISIBLE : View.GONE);
        toast.setVisibility(showToast ? View.VISIBLE : View.GONE);
    }

    /** A short announcement, shown if nothing more important is on screen. */
    private void showToast(String message, long hideAfterMs) {
        handler.removeCallbacks(hideToast);
        toast.setText(message);
        toastUntil = SystemClock.uptimeMillis() + hideAfterMs;
        refreshMessages();
        handler.postDelayed(hideToast, hideAfterMs);
    }

    private void setCoachStep(int step) {
        coachStep = step;
        coachProgressMs = 0;
        coachLastTick = SystemClock.uptimeMillis();
        coachWasDoing = false;
        gameView.setCoachStep(step);
        if (step == 0) Prefs.setTutorialSeen(this);
        else coachText.setText(new int[]{R.string.coach_water, R.string.coach_feed, R.string.coach_band}[step - 1]);
        refreshMessages();
        scheduleCoachTick();
    }

    /** The only place the lesson tick is posted, so there is never more than one pending. */
    private void scheduleCoachTick() {
        handler.removeCallbacks(coachTicker);
        if (coachStep != 0) handler.postDelayed(coachTicker, 100);
    }

    /**
     * Lessons move on when the player has done them: held the can, held the bag, then a short
     * look at the marks. Progress counts real time while the game is running.
     */
    private void advanceCoach() {
        long now = SystemClock.uptimeMillis();
        long elapsed = now - coachLastTick;
        coachLastTick = now;
        Snapshot s = game.snapshot();
        // The ripple and the pulsing marks stay on the garden even while a weather line takes the
        // text's place, so the lesson keeps counting while the game runs.
        boolean doing = mode == Mode.PLAYING
                && (coachStep == 1 ? s.watering : coachStep == 2 ? s.feeding : coachStep == 3);
        // Only time spent doing it from one tick to the next counts, never a partial interval.
        if (doing && coachWasDoing) coachProgressMs += elapsed;
        coachWasDoing = doing;
        long needed = coachStep == 3 ? COACH_BAND_MS : COACH_HOLD_MS;
        if (coachProgressMs >= needed) setCoachStep(coachStep == 3 ? 0 : coachStep + 1);
    }

    /** Just below the status panel, so the bars stay readable. */
    private void placeBelowPanel(View v) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        lp.gravity = Gravity.TOP;
        lp.topMargin = gameView.panelBottom() + Math.round(10 * getResources().getDisplayMetrics().density);
        v.setLayoutParams(lp);
    }

    /** The pause card leaves the bars in view; short screens have no room, so it centres. */
    private void placeCard() {
        Configuration screen = getResources().getConfiguration();
        if (screen.screenHeightDp >= 700 && screen.fontScale <= 1.15f) {
            placeBelowPanel(cardScroll);
            return;
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) cardScroll.getLayoutParams();
        lp.gravity = Gravity.CENTER;
        lp.topMargin = 0;
        cardScroll.setLayoutParams(lp);
    }

    private void setMode(Mode m) {
        mode = m;
        gameView.setPaused(m != Mode.PLAYING);
        boolean playing = m == Mode.PLAYING;
        pauseButton.setVisibility(playing ? View.VISIBLE : View.GONE);
        messages.setVisibility(playing ? View.VISIBLE : View.GONE);
        cardScroll.setVisibility(m == Mode.PAUSED ? View.VISIBLE : View.GONE);
        results.setVisibility(m == Mode.FINISHED ? View.VISIBLE : View.GONE);
        refreshMessages();
        Snapshot s = game.snapshot();
        if (m == Mode.PAUSED) {
            placeCard();
            TextView body = findViewById(R.id.card_body);
            String line = getString(R.string.paused_body, s.stage + 1, PlantGame.STAGES, s.score);
            body.setText(daily == null ? line : getString(R.string.results_daily, shortDate(daily)) + "\n" + line);
            findViewById(R.id.card_image).sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED);
        } else if (m == Mode.FINISHED) {
            showResults(s);
        }
    }

    private void showResults(Snapshot s) {
        boolean won = s.result == PlantGame.Result.WON;
        TextView title = findViewById(R.id.results_title);
        title.setText(won ? R.string.won_title : R.string.lost_title);
        TextView day = findViewById(R.id.results_daily);
        day.setVisibility(daily == null ? View.GONE : View.VISIBLE);
        if (daily != null) day.setText(getString(R.string.results_daily, shortDate(daily)));
        ((TextView) findViewById(R.id.results_score)).setText(String.format(Locale.getDefault(), "%,d", s.score));
        findViewById(R.id.results_score_row).setContentDescription(getString(R.string.results_score_a11y, s.score)
                + (newBest ? ". " + getString(R.string.results_new_best) : ""));
        findViewById(R.id.results_new_best).setVisibility(newBest ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.results_stage)).setText(
                getString(R.string.results_stage_value, s.bestStage + 1, PlantGame.STAGES));
        ((TextView) findViewById(R.id.results_time)).setText(clock(s.time));
        // A new best shows what it beat; otherwise the best to beat.
        int label = newBest ? R.string.results_previous_best
                : daily != null ? R.string.results_best_today : R.string.results_best;
        Prefs.DailyBest today = daily == null ? null : Prefs.dailyBest(this, daily);
        int best = newBest ? previousBest : today != null ? today.score : Prefs.best(this);
        ((TextView) findViewById(R.id.results_best_label)).setText(label);
        ((TextView) findViewById(R.id.results_best)).setText(
                best == 0 ? "–" : String.format(Locale.getDefault(), "%,d", best));
        title.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED);
    }

    private void restart() {
        if (daily != null) daily = Daily.dateAt(Instant.now());
        game = new PlantGame(daily != null ? Daily.seed(daily) : System.nanoTime());
        newBest = false;
        gameView.start(game, timeScale(), false, this);
        setMode(Mode.PLAYING);
    }

    static String clock(double seconds) {
        int s = (int) seconds;
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    static String shortDate(LocalDate day) {
        return day.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()));
    }

    /**
     * TalkBack cannot see the canvas, so the play area's description is kept current once a
     * second; TalkBack reads it when the play area is focused.
     */
    private void describeForAccessibility() {
        Snapshot s = game.snapshot();
        int line = weatherLine(s);
        String weather = getString(line != 0 ? line : R.string.weather_none);
        String growth = getString(s.healthy ? R.string.hud_growing : R.string.hud_wilting);
        String text = getString(R.string.a11y_status, s.stage + 1, PlantGame.STAGES,
                (int) Math.round(s.growth), growth,
                PlantGame.displayPercent(s.water), word(s.water),
                PlantGame.displayPercent(s.nutrients), word(s.nutrients), weather, s.score);
        if (!text.contentEquals(gameView.getContentDescription())) gameView.setContentDescription(text);
    }

    private String word(double value) {
        Level l = PlantGame.level(value);
        return getString(l == Level.LOW ? R.string.hud_low : l == Level.HIGH ? R.string.hud_high : R.string.hud_ok);
    }
}
