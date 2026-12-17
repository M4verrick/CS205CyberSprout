package cs205.project.cybersprout2;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import cs205.project.cybersprout2.logic.DoubleBuffer;
import cs205.project.cybersprout2.logic.PlantGame;
import cs205.project.cybersprout2.logic.PlantGame.Snapshot;
import cs205.project.cybersprout2.logic.PlantGame.Weather;

/**
 * Background worker that repaints the sky into the back buffer ten times a second, then
 * publishes it. It works at half the screen resolution because the sky is soft; the game
 * thread scales it up when drawing. Nothing here touches the game thread's objects.
 */
final class SkyThread extends Thread {
    private final PlantGame game;
    private final DoubleBuffer<Bitmap> buffer;
    private final SkyPainter painter;
    private volatile boolean running = true;
    private double lastTime = -1;
    private Weather lastWeather;

    SkyThread(SkyPainter painter, PlantGame game, DoubleBuffer<Bitmap> buffer) {
        super("SkyThread");
        this.painter = painter;
        this.game = game;
        this.buffer = buffer;
    }

    /** Paint one frame straight away, before start(), so the first frame is not empty. */
    void renderNow() {
        render(game.snapshot());
    }

    @Override
    public void run() {
        while (running) {
            Snapshot s = game.snapshot();
            // While paused the clock stands still, so there is nothing new to paint.
            if (s.time != lastTime || s.weather != lastWeather) render(s);
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    void shutdown() {
        running = false;
        interrupt();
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

    private void render(Snapshot s) {
        lastTime = s.time;
        lastWeather = s.weather;
        painter.paint(new Canvas(buffer.back()), s.time, s.weather);
        buffer.publish();
    }
}
