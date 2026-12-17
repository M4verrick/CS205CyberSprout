package cs205.project.cybersprout2;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowInsets;

import cs205.project.cybersprout2.logic.DoubleBuffer;
import cs205.project.cybersprout2.logic.PlantGame;

/**
 * The play area. It owns the game thread and the sky thread: both start when the
 * surface has a size and are stopped and joined when the surface goes away, so no
 * thread outlives the screen. Touches on the right half water, on the left half feed.
 */
public final class GameView extends SurfaceView implements SurfaceHolder.Callback {

    interface Listener {
        /** Called on the UI thread. */
        void onGameEvent(PlantGame.Event event);
    }

    /** What the player is holding and where. Written by the UI thread, read by the game thread. */
    static final class Tools {
        boolean water;
        boolean feed;
        float waterX;
        float waterY;
        float feedX;
        float feedY;

        void copyFrom(Tools o) {
            water = o.water;
            feed = o.feed;
            waterX = o.waterX;
            waterY = o.waterY;
            feedX = o.feedX;
            feedY = o.feedY;
        }
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final WorldPainter painter;
    private final Tools tools = new Tools(); // guarded by itself
    private PlantGame game;
    private Listener listener;
    private double timeScale = 1;
    private boolean paused;
    private volatile int coachStep;
    private int width;
    private int height;
    private GameThread gameThread;
    private SkyThread skyThread;

    public GameView(Context context, AttributeSet attrs) {
        super(context, attrs);
        painter = new WorldPainter(context.getResources());
        getHolder().addCallback(this);
        setFocusable(true);
    }

    /** Start (or restart) with this game. UI thread only. */
    void start(PlantGame game, double timeScale, boolean paused, Listener listener) {
        this.game = game;
        this.timeScale = timeScale;
        this.paused = paused;
        this.listener = listener;
        releaseTools();
        restartThreads();
    }

    void setPaused(boolean p) {
        paused = p;
        if (p) releaseTools();
        if (gameThread != null) gameThread.setPaused(p);
    }

    /** The first-game lesson to show: 0 none, 1 water, 2 feed, 3 the ideal band. */
    void setCoachStep(int step) {
        coachStep = step;
    }

    int coachStep() {
        return coachStep;
    }

    /** Bottom of the status panel in pixels, measured from below the camera cutout. */
    int panelBottom() {
        return painter.panelBottom();
    }

    void copyTools(Tools out) {
        synchronized (tools) {
            out.copyFrom(tools);
        }
    }

    private void releaseTools() {
        synchronized (tools) {
            tools.water = false;
            tools.feed = false;
        }
        if (game != null) game.setTools(false, false);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (game == null || paused || game.snapshot().result != PlantGame.Result.PLAYING) {
            releaseTools();
            return true;
        }
        int action = e.getActionMasked();
        boolean water = false;
        boolean feed = false;
        synchronized (tools) {
            if (action != MotionEvent.ACTION_CANCEL) {
                for (int i = 0; i < e.getPointerCount(); i++) {
                    boolean lifting = (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)
                            && i == e.getActionIndex();
                    if (lifting) continue;
                    float x = e.getX(i);
                    float y = e.getY(i);
                    if (x > getWidth() / 2f) {
                        water = true;
                        tools.waterX = x;
                        tools.waterY = y;
                    } else {
                        feed = true;
                        tools.feedX = x;
                        tools.feedY = y;
                    }
                }
            }
            tools.water = water;
            tools.feed = feed;
        }
        game.setTools(water, feed);
        if (action == MotionEvent.ACTION_UP) performClick();
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        // Threads start in surfaceChanged, once the size is known.
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        width = w;
        height = h;
        restartThreads();
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        width = 0;
        height = 0;
        stopThreads();
    }

    private void restartThreads() {
        stopThreads();
        if (game == null || width == 0 || height == 0) return;
        WindowInsets insets = getRootWindowInsets();
        int top = insets == null ? 0 : insets.getInsets(WindowInsets.Type.displayCutout()).top;
        painter.resize(width, height, top);
        int sw = Math.max(1, width / 2);
        int sh = Math.max(1, height / 2);
        DoubleBuffer<Bitmap> sky = new DoubleBuffer<>(
                Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888),
                Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888));
        skyThread = new SkyThread(new SkyPainter(getResources(), sw, sh), game, sky);
        skyThread.renderNow();
        skyThread.start();
        gameThread = new GameThread(getHolder(), game, painter, sky, this, ui, listener, timeScale, paused);
        gameThread.start();
    }

    private void stopThreads() {
        if (gameThread != null) {
            gameThread.shutdown();
            gameThread = null;
        }
        if (skyThread != null) {
            skyThread.shutdown();
            skyThread = null;
        }
    }
}
