package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.AuditLog;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.AuditLogRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Read-only view of the audit trail, for admins only (teachers and students get 403):
 * <pre>
 * GET /api/audit-logs?limit=200&amp;username=ana&amp;method=POST&amp;failed=true
 *     {"auditLogs":[{id,dateCreated,userId,username,role,method,path,query,resourceId,status,durationMs,ip,userAgent}...]}
 * </pre>
 * Newest first. There is deliberately no POST/PUT/DELETE: the trail cannot be edited or erased through the API.
 */
@WebServlet("/api/audit-logs")
public class AuditLogServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(AuditLogServlet.class.getName());
    private static final int DEFAULT_LIMIT = 200;
    private static final int MAX_LIMIT = 1000;
    private static final Set<String> METHODS = new HashSet<>(Arrays.asList("POST", "PUT", "PATCH", "DELETE", "GET"));

    private final AuditLogRepository audit = new AuditLogRepository();
    private final UserRepository users = new UserRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-store");
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                resp.getWriter().write("{\"error\":\"Not signed in.\"}");
                return;
            }
            if (!Auth.can(user, PermissionType.AUDIT_VIEW)) {
                resp.setStatus(HttpServletResponse.SC_FORBIDDEN);
                resp.getWriter().write("{\"error\":\"Not allowed.\"}");
                return;
            }

            String username = blankToNull(req.getParameter("username"));
            String method = blankToNull(req.getParameter("method"));
            method = method == null ? null : method.toUpperCase(Locale.ROOT);
            if (method != null && !METHODS.contains(method)) {
                resp.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                resp.getWriter().write("{\"error\":\"Unknown method.\"}");
                return;
            }
            Integer minStatus = Boolean.parseBoolean(req.getParameter("failed")) ? 400 : null;

            List<AuditLog> list = audit.findFiltered(username, method, minStatus, parseLimit(req.getParameter("limit")));
            StringBuilder out = new StringBuilder("{\"auditLogs\":[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",").append(toJson(list.get(i)));
            }
            resp.getWriter().write(out.append("]}").toString());
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Could not list audit logs", e);
            resp.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            resp.getWriter().write("{\"error\":\"Something went wrong. Please try again.\"}");
        }
    }

    private static String toJson(AuditLog a) {
        return "{\"id\":" + a.getId()
                + ",\"dateCreated\":" + Json.quote(String.valueOf(a.getDateCreated()))
                + ",\"userId\":" + a.getUserId()
                + ",\"username\":" + str(a.getUsername())
                + ",\"role\":" + str(a.getUserRole())
                + ",\"method\":" + str(a.getMethod())
                + ",\"path\":" + str(a.getPath())
                + ",\"query\":" + str(a.getQueryString())
                + ",\"resourceId\":" + str(a.getResourceId())
                + ",\"status\":" + a.getStatusCode()
                + ",\"durationMs\":" + a.getDurationMs()
                + ",\"ip\":" + str(a.getIpAddress())
                + ",\"userAgent\":" + str(a.getUserAgent()) + "}";
    }

    private static String str(String s) {
        return s == null ? "null" : Json.quote(s);
    }

    private static String blankToNull(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }

    private static int parseLimit(String s) {
        try {
            int n = s == null ? DEFAULT_LIMIT : Integer.parseInt(s.trim());
            return Math.max(1, Math.min(n, MAX_LIMIT));
        } catch (NumberFormatException e) {
            return DEFAULT_LIMIT;
        }
    }
}
