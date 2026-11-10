package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.AuditLog;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.AuditLogRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

/**
 * Audit-log middleware: writes one {@link AuditLog} row for every request that changes something
 * (POST, PUT, PATCH, DELETE) on the API and the sign-in / register / sign-out endpoints, including
 * the ones that were rejected (401/403/400...) and failed logins. Plain reads are skipped because they
 * are noisy and change nothing; set the filter init-param {@code logReads} to {@code true} to keep them.
 *
 * <p>What is stored: who (id, username, role), method, path, query string with secrets blanked,
 * the {@code id} parameter, HTTP status, duration, client address and user agent. <b>Never</b> request
 * bodies, passwords, tokens or cookies.
 *
 * <p>Registered in {@code web.xml} rather than with {@code @WebFilter} on purpose: the order of
 * annotated filters is undefined, and this one must be the outermost so it also sees the requests
 * that {@link ApiAuthFilter} turns away.
 *
 * <p>Writing never slows or breaks a request: rows are saved by one background thread (if its queue
 * of 1000 is ever full the request thread saves its own row, so nothing is dropped), and any failure
 * is only logged. On shutdown the queue is flushed.
 */
public class AuditFilter implements Filter {

    private static final Logger LOG = Logger.getLogger(AuditFilter.class.getName());
    private static final int QUEUE_SIZE = 1000;
    private static final int FLUSH_SECONDS = 10;

    /** A parameter whose name contains one of these has its value replaced by {@code ***}. */
    private static final String[] SECRET_WORDS = {"pass", "token", "secret", "key", "auth", "credential"};
    private static final Set<String> SAFE_METHODS = new HashSet<>(Arrays.asList("GET", "HEAD", "OPTIONS", "TRACE"));

    private final UserRepository users = new UserRepository();
    private final AuditLogRepository audit = new AuditLogRepository();

    private boolean logReads;
    private ThreadPoolExecutor writer;

    @Override
    public void init(FilterConfig config) {
        logReads = Boolean.parseBoolean(config.getInitParameter("logReads"));
        writer = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<Runnable>(QUEUE_SIZE),
                runnable -> {
                    Thread t = new Thread(runnable, "audit-log-writer");
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy()); // full queue: slow down, never lose a row
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            chain.doFilter(request, response);
            return;
        }
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        if (!logReads && SAFE_METHODS.contains(req.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        // Who is calling, resolved BEFORE the chain: a sign-out invalidates the session inside it.
        // (Auth caches the user on the request, so the real filters/servlets do not query again.)
        User actor = currentUserOrNull(req);
        long started = System.nanoTime();
        boolean completed = false;
        try {
            chain.doFilter(request, response);
            completed = true;
        } finally {
            // An exception has not been turned into a 500 yet at this point, so say it ourselves.
            int status = completed ? resp.getStatus() : HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
            long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            record(req, actor, status, millis);
        }
    }

    @Override
    public void destroy() {
        if (writer == null) {
            return;
        }
        writer.shutdown(); // already queued rows are still written
        try {
            if (!writer.awaitTermination(FLUSH_SECONDS, TimeUnit.SECONDS)) {
                LOG.warning("Audit log queue not flushed in time; " + writer.getQueue().size() + " entries lost.");
                writer.shutdownNow();
            }
        } catch (InterruptedException e) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------------ building the row

    /** Collects everything from the request on the request thread, then hands the row to the writer. */
    private void record(HttpServletRequest req, User actor, int status, long millis) {
        try {
            Long userId = null;
            String username = null;
            String role = null;
            if (actor != null) {
                userId = actor.getId();
                username = actor.getUsername();
                role = actor.getRole() == null ? null : actor.getRole().getName();
            } else {
                // Signed in by this very request (login), or a failed/anonymous attempt: keep the name tried.
                userId = sessionUserId(req);
                username = req.getParameter("username");
            }

            String path = req.getServletPath() + (req.getPathInfo() == null ? "" : req.getPathInfo());
            final AuditLog entry = new AuditLog(userId, username, role, req.getMethod(), path,
                    redact(req.getQueryString()), idParameter(req), status, millis,
                    req.getRemoteAddr(), req.getHeader("User-Agent")); // remote address only: X-Forwarded-For is spoofable

            writer.execute(() -> store(entry));
        } catch (RuntimeException e) {
            // Auditing must never break the request it describes.
            LOG.log(Level.SEVERE, "Could not build audit entry for " + req.getMethod() + " " + req.getServletPath(), e);
        }
    }

    /** Saves one row; runs on the writer thread (or the request thread if the queue is full). */
    private void store(AuditLog entry) {
        try {
            audit.save(entry);
        } catch (Throwable e) { // incl. a failed database start-up (ExceptionInInitializerError)
            // Keep the facts somewhere even though the database refused them.
            LOG.log(Level.SEVERE, "Could not store audit entry " + entry, e);
        }
    }

    private User currentUserOrNull(HttpServletRequest req) {
        try {
            return Auth.currentUser(req, users);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Audit could not resolve the user", e);
            return null;
        }
    }

    /** The user id in the session, read without touching the database; null if none (or session gone). */
    private static Long sessionUserId(HttpServletRequest req) {
        try {
            HttpSession session = req.getSession(false);
            Object id = session == null ? null : session.getAttribute(LoginServlet.SESSION_USER_ID);
            return id instanceof Long ? (Long) id : null;
        } catch (IllegalStateException e) { // session was invalidated meanwhile
            return null;
        }
    }

    /**
     * Which record was touched. Read only AFTER the chain: asking for a parameter earlier would make
     * the container parse the form body before servlets call {@code setCharacterEncoding("UTF-8")}.
     */
    private static String idParameter(HttpServletRequest req) {
        try {
            String id = req.getParameter("id");
            return id == null || id.trim().isEmpty() ? null : id.trim();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** {@code a=1&password=x} becomes {@code a=1&password=***}. */
    static String redact(String query) {
        if (query == null || query.isEmpty()) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        for (String pair : query.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String name = eq < 0 ? pair : pair.substring(0, eq);
            if (out.length() > 0) {
                out.append('&');
            }
            out.append(eq >= 0 && isSecret(name) ? name + "=***" : pair);
        }
        return out.length() == 0 ? null : out.toString();
    }

    private static boolean isSecret(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String word : SECRET_WORDS) {
            if (lower.contains(word)) {
                return true;
            }
        }
        return false;
    }
}
