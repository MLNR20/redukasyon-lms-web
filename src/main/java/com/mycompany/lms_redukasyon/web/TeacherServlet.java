package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.User;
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
 * GET /api/teachers: the people a course can be assigned to (active teachers and admins),
 * for the admin's owner picker. Admins only; never includes passwords or emails.
 */
@WebServlet("/api/teachers")
public class TeacherServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(TeacherServlet.class.getName());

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
            if (!Auth.can(user, PermissionType.COURSE_MANAGE_ANY)) {
                resp.setStatus(HttpServletResponse.SC_FORBIDDEN);
                resp.getWriter().write("{\"error\":\"Not allowed.\"}");
                return;
            }
            List<User> list = users.findActiveByPermissionOrAdmin(PermissionType.COURSE_CREATE.name());
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                User u = list.get(i);
                out.append(i == 0 ? "" : ",").append("{\"id\":").append(u.getId())
                   .append(",\"name\":").append(Json.quote(u.getFirstName() + " " + u.getLastName()))
                   .append(",\"role\":").append(Json.quote(u.getRole().getName())).append('}');
            }
            resp.getWriter().write(out.append(']').toString());
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Could not list teachers", e);
            resp.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            resp.getWriter().write("{\"error\":\"Something went wrong. Please try again.\"}");
        }
    }
}
