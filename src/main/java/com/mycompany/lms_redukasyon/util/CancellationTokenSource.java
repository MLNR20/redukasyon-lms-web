package com.mycompany.lms_redukasyon.util;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * Owns a {@link CancellationToken} and is the only thing that can cancel it (like .NET's
 * {@code CancellationTokenSource}). Give workers {@link #getToken()}, keep the source.
 *
 * <p>Close the source (try-with-resources) when the work is finished: it stops a pending timeout and
 * detaches from any tokens it was linked to.
 */
public final class CancellationTokenSource implements AutoCloseable {

    /** One shared daemon thread runs all timeouts; it never keeps the server from stopping. */
    private static final ScheduledThreadPoolExecutor TIMER = createTimer();

    private final CancellationToken token = new CancellationToken(true);
    private final List<CancellationToken.Registration> links = new ArrayList<>();
    private ScheduledFuture<?> timeout; // guarded by this

    public CancellationTokenSource() {
    }

    /** A source that cancels itself after the given time. */
    public CancellationTokenSource(long delay, TimeUnit unit) {
        cancelAfter(delay, unit);
    }

    /**
     * A source that is cancelled as soon as <em>any</em> of the given tokens is cancelled (or when you cancel
     * it yourself). Use it to combine, say, "the client disconnected" with "took too long".
     */
    public static CancellationTokenSource createLinked(CancellationToken... tokens) {
        final CancellationTokenSource source = new CancellationTokenSource();
        for (CancellationToken t : tokens) {
            if (t != null && t.canBeCancelled()) {
                source.links.add(t.register(new Runnable() {
                    @Override
                    public void run() {
                        source.cancel();
                    }
                }));
            }
        }
        return source;
    }

    public CancellationToken getToken() {
        return token;
    }

    public boolean isCancellationRequested() {
        return token.isCancellationRequested();
    }

    /** Cancels the token and runs its callbacks. Safe to call more than once and from any thread. */
    public void cancel() {
        token.cancel();
        release();
    }

    /** Cancels after a delay; replaces an earlier timeout. A non-positive delay cancels right away. */
    public synchronized void cancelAfter(long delay, TimeUnit unit) {
        if (token.isCancellationRequested()) {
            return;
        }
        if (timeout != null) {
            timeout.cancel(false);
            timeout = null;
        }
        if (delay <= 0) {
            cancel();
            return;
        }
        timeout = TIMER.schedule(new Runnable() {
            @Override
            public void run() {
                cancel();
            }
        }, delay, unit);
    }

    /** Stops a pending timeout and unlinks from other tokens. Does not cancel the token. */
    @Override
    public void close() {
        release();
    }

    private synchronized void release() {
        if (timeout != null) {
            timeout.cancel(false);
            timeout = null;
        }
        for (CancellationToken.Registration link : links) {
            link.close();
        }
        links.clear();
    }

    private static ScheduledThreadPoolExecutor createTimer() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "lms-cancellation-timer");
                t.setDaemon(true);
                return t;
            }
        });
        executor.setRemoveOnCancelPolicy(true); // cancelled timeouts do not pile up in the queue
        return executor;
    }
}
