package cs205.project.cybersprout2.logic;

import java.util.function.Consumer;

/**
 * Two buffers shared by one producer thread and one consumer thread.
 *
 * The producer draws into back() without holding the lock, then publish() swaps the
 * buffers. The consumer only reads the front buffer inside withFront(), which holds
 * the same lock, so it can never see a half-drawn frame.
 */
public final class DoubleBuffer<T> {
    private T front;
    private T back;

    public DoubleBuffer(T first, T second) {
        front = first;
        back = second;
    }

    /** The buffer the producer may write. Only the producer thread calls this. */
    public synchronized T back() {
        return back;
    }

    /** Make the finished back buffer visible to the consumer. */
    public synchronized void publish() {
        T t = front;
        front = back;
        back = t;
    }

    /** Read the latest finished buffer while holding the lock. */
    public synchronized void withFront(Consumer<T> reader) {
        reader.accept(front);
    }
}
