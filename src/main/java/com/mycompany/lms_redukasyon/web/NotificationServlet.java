package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.services.NotificationHub;
import com.mycompany.lms_redukasyon.services.NotificationService;
import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.Notification;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.NotificationRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * The caller's own notifications over plain HTTP (also the fallback when WebSockets are blocked):
 * <pre>
 * GET    /api/notifications?limit=20        {"unread":n,"notifications":[...]}, newest first
 * POST   /api/notifications  action=read&amp;id=5 | action=readAll
 * DELETE /api/notifications?id=5            dismiss (soft delete)
 * POST   /api/notifications/negotiate       {"ticket":"...","expiresIn":30} for the WebSocket
 * </pre>
 * Everything is scoped to the signed-in user (session or JWT; see ApiAuthFilter), so nobody can
 * touch another user's notifications. Changes use the same CSRF rule as the other APIs.
 */
@WebServlet({"/api/notifications", "/api/notifications/negotiate"})
public class NotificationServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(NotificationServlet.class.getName());
    private static final int DEFAULT_LIMIT = 20;
    private static final int MAX_LIMIT = 100;

    private final NotificationRepository notifications = new NotificationRepository();
    private final UserRepository users = new UserRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            int limit = parseLimit(req.getParameter("limit"));
            List<Notification> list = notifications.findRecent(user.getId(), limit);
            StringBuilder out = new StringBuilder("{\"unread\":").append(notifications.countUnread(user.getId()))
                    .append(",\"notifications\":[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",").append(NotificationService.toJson(list.get(i)));
            }
            json(resp, HttpServletResponse.SC_OK, out.append("]}").toString());
        } catch (RuntimeException e) {
            serverError(resp, e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.isAjax(req)) {
                error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }

            if ("/api/notifications/negotiate".equals(req.getServletPath())) {
                String ticket = NotificationHub.INSTANCE.issueTicket(user.getId());
                if (ticket == null) {
                    error(resp, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Try again in a moment.");
                    return;
                }
                json(resp, HttpServletResponse.SC_OK, "{\"ticket\":" + Json.quote(ticket)
                        + ",\"expiresIn\":" + (NotificationHub.TICKET_TTL_MILLIS / 1000) + "}");
                return;
            }

            String action = req.getParameter("action");
            if ("readAll".equals(action)) {
                notifications.markAllRead(user.getId());
            } else if ("read".equals(action)) {
                Long id = parseId(req.getParameter("id"));
                if (id == null || !notifications.markRead(id, user.getId())) {
                    error(resp, HttpServletResponse.SC_NOT_FOUND, "Notification not found.");
                    return;
                }
            } else {
                error(resp, HttpServletResponse.SC_BAD_REQUEST, "Unknown action.");
                return;
            }
            NotificationService.pushUnread(user.getId()); // keep the user's other tabs in step
            json(resp, HttpServletResponse.SC_OK, "{\"unread\":" + notifications.countUnread(user.getId()) + "}");
        } catch (RuntimeException e) {
            serverError(resp, e);
        }
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.isAjax(req)) {
                error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }
            Long id = parseId(req.getParameter("id"));
            if (id == null || !notifications.dismiss(id, user.getId())) {
                error(resp, HttpServletResponse.SC_NOT_FOUND, "Notification not found.");
                return;
            }
            NotificationService.pushUnread(user.getId());
            json(resp, HttpServletResponse.SC_OK, "{\"unread\":" + notifications.countUnread(user.getId()) + "}");
        } catch (RuntimeException e) {
            serverError(resp, e);
        }
    }

    private static int parseLimit(String s) {
        try {
            int n = s == null ? DEFAULT_LIMIT : Integer.parseInt(s.trim());
            return Math.max(1, Math.min(n, MAX_LIMIT));
        } catch (NumberFormatException e) {
            return DEFAULT_LIMIT;
        }
    }

    private static Long parseId(String s) {
        try {
            return s == null ? null : Long.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void json(HttpServletResponse resp, int status, String body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-store");
        resp.getWriter().write(body);
    }

    private static void error(HttpServletResponse resp, int status, String message) throws IOException {
        json(resp, status, "{\"error\":" + Json.quote(message) + "}");
    }

    private static void serverError(HttpServletResponse resp, RuntimeException e) throws IOException {
        LOG.log(Level.SEVERE, "Notification request failed", e);
        error(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Something went wrong. Please try again.");
    }
}
