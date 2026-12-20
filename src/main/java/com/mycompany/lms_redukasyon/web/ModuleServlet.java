package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.Course;
import com.mycompany.lms_redukasyon.models.Module;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.CourseRepository;
import com.mycompany.lms_redukasyon.repositories.ModuleRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * JSON API for the modules (sections) of a course.
 * <pre>
 * GET    /api/modules?courseId=3   the course's modules, in order
 * GET    /api/modules?id=9         one module
 * POST   /api/modules              create (courseId + title) or update (id + title)
 * DELETE /api/modules?id=9         soft delete
 * </pre>
 * A module follows its course's rules (see {@link CourseServlet}): whoever may see the
 * course may read its modules; only the course's owner or an admin may create, change or
 * delete them. A module whose course you cannot see answers 404. A module cannot be moved
 * to another course. POST/DELETE need the X-Requested-With: XMLHttpRequest header.
 */
@WebServlet("/api/modules")
public class ModuleServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(ModuleServlet.class.getName());
    private static final int MAX_TITLE = 200;
    private static final int MAX_DESCRIPTION = 100_000;
    private static final int MAX_POSITION = 10_000;

    private final ModuleRepository modules = new ModuleRepository();
    private final CourseRepository courses = new CourseRepository();
    private final UserRepository users = new UserRepository();

    // ------------------------------------------------------------------ GET

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }

            if (req.getParameter("id") != null) {
                Module module = findModule(req.getParameter("id"), user);
                if (module == null) {
                    error(resp, HttpServletResponse.SC_NOT_FOUND, "Module not found.");
                    return;
                }
                json(resp, HttpServletResponse.SC_OK, toJson(module, user));
                return;
            }

            Course course = findCourse(req.getParameter("courseId"), user);
            if (course == null) {
                error(resp, HttpServletResponse.SC_NOT_FOUND, "Course not found.");
                return;
            }
            List<Module> list = modules.findByCourse(course.getId());
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",").append(toJson(list.get(i), user));
            }
            json(resp, HttpServletResponse.SC_OK, out.append(']').toString());
        } catch (RuntimeException e) {
            serverError(resp, e);
        }
    }

    // ------------------------------------------------------------------ POST (create / update)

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

            // Which module (update) or which course (create)? Permission comes before validation.
            String idParam = req.getParameter("id");
            boolean isNew = idParam == null || idParam.trim().isEmpty();
            Module module;
            Course course;
            if (isNew) {
                course = findCourse(req.getParameter("courseId"), user);
                if (course == null) {
                    error(resp, HttpServletResponse.SC_NOT_FOUND, "Course not found.");
                    return;
                }
                module = new Module();
                module.setCourse(course);
            } else {
                module = findModule(idParam, user);
                if (module == null) {
                    error(resp, HttpServletResponse.SC_NOT_FOUND, "Module not found.");
                    return;
                }
                course = module.getCourse();
            }
            if (!Auth.canEdit(user, course)) {
                error(resp, HttpServletResponse.SC_FORBIDDEN, "You can only change modules of your own courses.");
                return;
            }

            String title = trim(req.getParameter("title"));
            String description = req.getParameter("description");
            if (title.isEmpty()) {
                error(resp, HttpServletResponse.SC_BAD_REQUEST, "Please enter a title.");
                return;
            }
            if (title.length() > MAX_TITLE) {
                error(resp, HttpServletResponse.SC_BAD_REQUEST, "The title is too long (max " + MAX_TITLE + " characters).");
                return;
            }
            if (description != null && description.length() > MAX_DESCRIPTION) {
                error(resp, HttpServletResponse.SC_BAD_REQUEST, "The description is too long.");
                return;
            }

            // Position: blank = last on create, unchanged on update.
            String positionParam = trim(req.getParameter("position"));
            if (!positionParam.isEmpty()) {
                Integer position = parsePosition(positionParam);
                if (position == null) {
                    error(resp, HttpServletResponse.SC_BAD_REQUEST, "Position must be a number from 1 to " + MAX_POSITION + ".");
                    return;
                }
                module.setPosition(position);
            } else if (isNew) {
                module.setPosition(modules.nextPosition(course.getId()));
            }

            module.setTitle(title);
            module.setDescription(description); // sanitized inside the entity
            Module saved = modules.save(module);

            json(resp, isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK, toJson(saved, user));
        } catch (RuntimeException e) {
            serverError(resp, e);
        }
    }

    // ------------------------------------------------------------------ DELETE (soft)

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
            Module module = findModule(req.getParameter("id"), user);
            if (module == null) {
                error(resp, HttpServletResponse.SC_NOT_FOUND, "Module not found.");
                return;
            }
            if (!Auth.canEdit(user, module.getCourse())) {
                error(resp, HttpServletResponse.SC_FORBIDDEN, "You can only delete modules of your own courses.");
                return;
            }
            modules.softDelete(module);
            json(resp, HttpServletResponse.SC_OK, "{\"deleted\":true}");
        } catch (RuntimeException e) {
            serverError(resp, e);
        }
    }

    // ------------------------------------------------------------------ helpers

    /** The course if it exists, is not deleted and {@code user} may see it; otherwise null. */
    private Course findCourse(String idParam, User user) {
        Long id = parseId(idParam);
        Optional<Course> found = id == null ? Optional.<Course>empty() : courses.findById(id);
        return found.isPresent() && Auth.canView(user, found.get()) ? found.get() : null;
    }

    /** The module if it is not deleted, its course is not deleted and {@code user} may see that course. */
    private Module findModule(String idParam, User user) {
        Long id = parseId(idParam);
        Optional<Module> found = id == null ? Optional.<Module>empty() : modules.findById(id);
        if (!found.isPresent()) {
            return null;
        }
        Course course = found.get().getCourse();
        return !course.isDeleted() && Auth.canView(user, course) ? found.get() : null;
    }

    private static String toJson(Module m, User viewer) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"id\":").append(m.getId());
        sb.append(",\"courseId\":").append(m.getCourse().getId());
        sb.append(",\"title\":").append(Json.quote(m.getTitle()));
        sb.append(",\"position\":").append(m.getPosition());
        sb.append(",\"description\":").append(Json.quote(m.getDescription() == null ? "" : m.getDescription()));
        sb.append(",\"canEdit\":").append(Auth.canEdit(viewer, m.getCourse()));
        return sb.append('}').toString();
    }

    private static Long parseId(String s) {
        try {
            return s == null ? null : Long.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer parsePosition(String s) {
        try {
            int p = Integer.parseInt(s);
            return p >= 1 && p <= MAX_POSITION ? p : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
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
        LOG.log(Level.SEVERE, "Module request failed", e);
        error(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Something went wrong. Please try again.");
    }
}
