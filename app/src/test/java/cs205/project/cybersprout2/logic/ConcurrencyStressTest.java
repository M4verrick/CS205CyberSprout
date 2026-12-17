package cs205.project.cybersprout2.logic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

/** Hammers the shared state from several threads at once, like the real app does. */
public class ConcurrencyStressTest {

    @Test(timeout = 20_000)
    public void gameStaysConsistentUnderConcurrentAccess() throws Exception {
        PlantGame game = new PlantGame(99);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicBoolean stop = new AtomicBoolean(false);
        AtomicInteger snapshots = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(4);

        Runnable gameThread = () -> {
            for (int i = 0; i < 200_000 && failure.get() == null; i++) {
                // keep the plant alive and mid-game, so every step does real work
                if (i % 50 == 0) {
                    game.setLevels(60, 60);
                    game.setStage(3, 50);
                }
                game.step();
            }
            stop.set(true);
        };
        Runnable uiThread = () -> {
            int i = 0;
            while (!stop.get()) game.setTools(i % 3 == 0, i++ % 5 == 0);
        };
        Runnable reader = () -> {
            while (!stop.get()) {
                PlantGame.Snapshot s = game.snapshot();
                if (s.water < 0 || s.water > 100 || s.nutrients < 0 || s.nutrients > 100
                        || s.stage < 0 || s.stage >= PlantGame.STAGES) {
                    failure.set(new AssertionError("bad snapshot at t=" + s.time));
                }
                snapshots.incrementAndGet();
            }
        };
        Runnable eventDrainer = () -> {
            while (!stop.get()) game.drainEvents();
        };

        for (Runnable r : new Runnable[]{gameThread, uiThread, reader, eventDrainer}) {
            new Thread(() -> {
                try {
                    r.run();
                } catch (Throwable t) {
                    failure.set(t);
                    stop.set(true);
                } finally {
                    done.countDown();
                }
            }).start();
        }
        assertTrue(done.await(15, TimeUnit.SECONDS));
        if (failure.get() != null) throw new AssertionError(failure.get());
        assertTrue(snapshots.get() > 0);
        assertEquals(PlantGame.Result.PLAYING, game.snapshot().result);
        assertEquals(20_000, game.snapshot().time, 1); // all 200,000 steps ran
    }

    @Test(timeout = 20_000)
    public void consumerNeverSeesAHalfWrittenBuffer() throws Exception {
        int size = 10_000;
        DoubleBuffer<int[]> buffer = new DoubleBuffer<>(new int[size], new int[size]);
        AtomicBoolean stop = new AtomicBoolean(false);
        AtomicInteger torn = new AtomicInteger();
        AtomicInteger reads = new AtomicInteger();

        Thread producer = new Thread(() -> {
            for (int frame = 1; frame <= 5_000; frame++) {
                int[] back = buffer.back();
                for (int i = 0; i < back.length; i++) back[i] = frame;
                buffer.publish();
            }
            stop.set(true);
        });
        Thread consumer = new Thread(() -> {
            while (!stop.get()) {
                buffer.withFront(front -> {
                    int first = front[0];
                    for (int v : front) {
                        if (v != first) {
                            torn.incrementAndGet();
                            break;
                        }
                    }
                });
                reads.incrementAndGet();
            }
        });
        producer.start();
        consumer.start();
        producer.join();
        consumer.join();
        assertEquals(0, torn.get());
        assertTrue(reads.get() > 0);
    }
}
