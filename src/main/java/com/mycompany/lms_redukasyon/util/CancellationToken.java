package com.mycompany.lms_redukasyon.util;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Cooperative cancellation, in the style of .NET's {@code CancellationToken}.
 *
 * <p>The code that owns the work creates a {@link CancellationTokenSource} and hands out its
 * {@link CancellationTokenSource#getToken() token}. The worker only <em>observes</em> the token:
 * it checks {@link #isCancellationRequested()} / {@link #throwIfCancellationRequested()} at safe
 * points (for example between batches), or {@link #register(Runnable) registers} a callback to
 * release something (close a connection, cancel a statement) the moment cancellation happens.
 * Only the source can cancel; a token cannot.
 *
 * <pre>
 * try (CancellationTokenSource source = new CancellationTokenSource(30, TimeUnit.SECONDS)) {   // auto-cancel after 30 s
 *     repository.forEachActive(100, source.getToken(), row -&gt; export(row));
 * } catch (OperationCancelledException e) {
 *     // stopped early: timeout, or someone called source.cancel()
 * }
 * </pre>
 *
 * Cancellation is cooperative: nothing is interrupted by force, work stops only where the code checks.
 * Thread-safe; callbacks run once, on the thread that calls {@code cancel()} (or immediately on the
 * registering thread if the token is already cancelled).
 */
public final class CancellationToken {

    private static final Logger LOG = Logger.getLogger(CancellationToken.class.getName());

    /** A token that can never be cancelled: pass it where an API wants a token but you have none. */
    public static final CancellationToken NONE = new CancellationToken(false);

    private final boolean cancellable;
    private final CountDownLatch cancelled = new CountDownLatch(1);
    private final Queue<Runnable> callbacks = new ConcurrentLinkedQueue<>();

    CancellationToken(boolean cancellable) {
        this.cancellable = cancellable;
    }

    /** False for {@link #NONE}: callers can skip cancellation plumbing. */
    public boolean canBeCancelled() {
        return cancellable;
    }

    public boolean isCancellationRequested() {
        return cancelled.getCount() == 0;
    }

    /** Call at safe points; throws {@link OperationCancelledException} once cancellation was requested. */
    public void throwIfCancellationRequested() {
        if (isCancellationRequested()) {
            throw new OperationCancelledException();
        }
    }

    /**
     * Blocks until the token is cancelled or the time runs out (like waiting on .NET's WaitHandle),
     * so a worker can sleep between polls and still wake instantly on cancellation.
     *
     * @return true if cancelled, false if the timeout elapsed first
     */
    public boolean awaitCancellation(long timeout, TimeUnit unit) throws InterruptedException {
        return cancelled.await(timeout, unit);
    }

    /**
     * Runs {@code callback} when the token is cancelled (once). If it is already cancelled the callback
     * runs immediately. Close the returned {@link Registration} when you no longer need it, so the
     * callback is not kept alive for the lifetime of a long-lived token.
     */
    public Registration register(final Runnable callback) {
        if (!cancellable) {
            return Registration.NOOP;
        }
        if (isCancellationRequested()) {
            run(callback);
            return Registration.NOOP;
        }
        callbacks.add(callback);
        // Cancellation may have happened between the check and the add. Whoever removes the callback
        // from the queue runs it, so it runs exactly once.
        if (isCancellationRequested() && callbacks.remove(callback)) {
            run(callback);
            return Registration.NOOP;
        }
        return new Registration() {
            @Override
            public void close() {
                callbacks.remove(callback);
            }
        };
    }

    /** Package-private: only {@link CancellationTokenSource} can cancel. Returns false if already cancelled. */
    boolean cancel() {
        if (!cancellable || cancelled.getCount() == 0) {
            return false;
        }
        synchronized (this) {
            if (cancelled.getCount() == 0) {
                return false;
            }
            cancelled.countDown();
        }
        Runnable callback;
        while ((callback = callbacks.poll()) != null) {
            run(callback);
        }
        return true;
    }

    private static void run(Runnable callback) {
        try {
            callback.run();
        } catch (RuntimeException e) { // one bad callback must not stop the others
            LOG.log(Level.WARNING, "A cancellation callback failed", e);
        }
    }

    /** Handle for removing a callback registered with {@link #register(Runnable)}. */
    public interface Registration extends AutoCloseable {

        Registration NOOP = new Registration() {
            @Override
            public void close() {
            }
        };

        /** Unregisters the callback (no checked exception, so try-with-resources stays tidy). */
        @Override
        void close();
    }
}
