package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.JPAUtil;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

/**
 * GET /api/me: the signed-in user as JSON, used by dashboard.html.
 * 401 when nobody is signed in. Head-counts per role are only included for ADMIN.
 */
@WebServlet("/api/me")
public class MeServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(MeServlet.class.getName());

    private final UserRepository users = new UserRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-store");

        try {
            // Session (browser pages) or "Authorization: Bearer <JWT>" (API clients), see Auth.
            User user = Auth.currentUser(req, users);
            if (user == null) { // not signed in, or the account was removed while signed in
                HttpSession session = req.getSession(false);
                if (session != null && Auth.bearerToken(req) == null) {
                    session.invalidate();
                }
                resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                resp.getWriter().write("{\"error\":\"not signed in\"}");
                return;
            }

            String role = user.getRole().getName();
            StringBuilder json = new StringBuilder("{");
            json.append("\"id\":").append(user.getId());
            json.append(",\"firstName\":").append(quote(user.getFirstName()));
            json.append(",\"lastName\":").append(quote(user.getLastName()));
            json.append(",\"username\":").append(quote(user.getUsername()));
            json.append(",\"role\":").append(quote(role));
            // The permission codes the pages use to decide what to show. The server still checks on every request.
            json.append(",\"permissions\":[");
            boolean firstPermission = true;
            for (PermissionType p : PermissionType.values()) {
                if (Auth.can(user, p)) {
                    json.append(firstPermission ? "" : ",").append(quote(p.name()));
                    firstPermission = false;
                }
            }
            json.append(']');
            if (Auth.can(user, PermissionType.STATS_VIEW)) {
                json.append(",\"stats\":{\"students\":").append(countByRole("STUDENT"))
                    .append(",\"teachers\":").append(countByRole("TEACHER"))
                    .append(",\"admins\":").append(countByRole("ADMIN")).append('}');
            }
            json.append('}');
            resp.getWriter().write(json.toString());
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Could not load the signed-in user", e);
            resp.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            resp.getWriter().write("{\"error\":\"server error\"}");
        }
    }

    private long countByRole(String roleName) {
        EntityManager em = JPAUtil.getEntityManager();
        try {
            return em.createQuery("SELECT COUNT(u) FROM User u WHERE u.deleted = false AND u.role.name = :name", Long.class)
                    .setParameter("name", roleName)
                    .getSingleResult();
        } finally {
            em.close();
        }
    }

    /** JSON string literal with the required escapes. */
    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : (s == null ? "" : s).toCharArray()) {
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }
}
