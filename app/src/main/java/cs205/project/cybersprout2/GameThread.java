package cs205.project.cybersprout2;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.util.Log;
import android.view.SurfaceHolder;

import java.util.List;

import cs205.project.cybersprout2.logic.DoubleBuffer;
import cs205.project.cybersprout2.logic.FixedStepLoop;
import cs205.project.cybersprout2.logic.PlantGame;
import cs205.project.cybersprout2.logic.PlantGame.Event;
import cs205.project.cybersprout2.logic.PlantGame.Snapshot;

/**
 * The game loop. Each frame it runs the fixed rule steps that are due, forwards rule
 * events to the UI thread through its Handler (a message queue), and draws.
 * While paused it draws one frame, then waits on a monitor instead of spinning.
 */
final class GameThread extends Thread {
    private static final long FRAME_NANOS = 16_666_667L; // cap at about 60 frames a second

    private final SurfaceHolder holder;
    private final PlantGame game;
    private final WorldPainter painter;
    private final DoubleBuffer<Bitmap> sky;
    private final GameView view;
    private final Handler ui;
    private final GameView.Listener listener;
    private final double timeScale;
    private final FixedStepLoop loop = new FixedStepLoop(PlantGame.STEP_SECONDS, 0.25);
    private final GameView.Tools tools = new GameView.Tools();
    private final Object lock = new Object();
    private boolean paused;            // guarded by lock
    private volatile boolean running = true;

    GameThread(SurfaceHolder holder, PlantGame game, WorldPainter painter, DoubleBuffer<Bitmap> sky,
               GameView view, Handler ui, GameView.Listener listener, double timeScale, boolean paused) {
        super("GameThread");
        this.holder = holder;
        this.game = game;
        this.painter = painter;
        this.sky = sky;
        this.view = view;
        this.ui = ui;
        this.listener = listener;
        this.timeScale = timeScale;
        this.paused = paused;
    }

    void setPaused(boolean p) {
        synchronized (lock) {
            paused = p;
            lock.notifyAll();
        }
    }

    void shutdown() {
        running = false;
        setPaused(false); // wake it if it is waiting
        boolean interrupted = false;
        while (isAlive()) {
            try {
                join();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    @Override
    public void run() {
        long fpsStart = System.nanoTime();
        int frames = 0;
        while (running) {
            long frameStart = System.nanoTime();
            boolean isPaused;
            synchronized (lock) {
                isPaused = paused;
            }
            int steps = isPaused ? 0 : loop.advance(frameStart, timeScale);
            for (int i = 0; i < steps; i++) game.step();
            if (steps > 0) {
                List<Event> events = game.drainEvents();
                if (!events.isEmpty()) ui.post(() -> {
                    for (Event e : events) listener.onGameEvent(e);
                });
            }
            Snapshot s = game.snapshot();
            view.copyTools(tools);
            drawFrame(s, isPaused ? 0 : (float) loop.frameSeconds());
            frames++;

            if (isPaused) {
                waitWhilePaused();
                loop.reset(); // time spent paused must not count as game time
                continue;
            }
            long left = FRAME_NANOS - (System.nanoTime() - frameStart);
            if (left > 0) {
                try {
                    Thread.sleep(left / 1_000_000, (int) (left % 1_000_000));
                } catch (InterruptedException e) {
                    return;
                }
            }
            long now = System.nanoTime();
            if (now - fpsStart >= 5_000_000_000L) {
                Log.d("CyberSprout", "fps=" + Math.round(frames * 1e9 / (now - fpsStart)));
                frames = 0;
                fpsStart = now;
            }
        }
    }

    private void waitWhilePaused() {
        synchronized (lock) {
            while (paused && running) {
                try {
                    lock.wait();
                } catch (InterruptedException e) {
                    running = false;
                }
            }
        }
    }

    private void drawFrame(Snapshot s, float dt) {
        Canvas c = holder.lockHardwareCanvas();
        if (c == null) return;
        try {
            painter.draw(c, s, dt, tools, sky, view.coachStep());
        } finally {
            holder.unlockCanvasAndPost(c);
        }
    }
}
