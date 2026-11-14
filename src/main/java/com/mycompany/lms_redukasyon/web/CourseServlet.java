package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.Course;
import com.mycompany.lms_redukasyon.models.CourseStatus;
import com.mycompany.lms_redukasyon.models.NotificationType;
import com.mycompany.lms_redukasyon.models.PermissionType;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.CourseCoverRepository;
import com.mycompany.lms_redukasyon.repositories.CourseRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.security.HtmlSanitizer;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * JSON API for courses. Every course belongs to a teacher (the owner).
 * <pre>
 * GET    /api/courses            list what the caller may see
 * GET    /api/courses?id=5       one course, with its full rich-text description
 * POST   /api/courses            create (no id) or update (id)
 * DELETE /api/courses?id=5       soft delete
 * </pre>
 * Rules (enforced here, never only in the UI):
 * <ul>
 *   <li>Everyone must be signed in.</li>
 *   <li>Admins see and change every course; students see published courses only;
 *       teachers see published courses plus their own drafts.</li>
 *   <li>Teachers and admins may create. New courses belong to the creator.</li>
 *   <li>Edit/delete: the owning teacher or an admin. A course you cannot see answers 404, not 403.</li>
 *   <li>Only an admin may hand a course to another teacher (parameter teacherId).</li>
 *   <li>POST/DELETE must carry X-Requested-With: XMLHttpRequest (cross-site request guard).</li>
 * </ul>
 */
@WebServlet("/api/courses")
public class CourseServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(CourseServlet.class.getName());
    private static final int MAX_TITLE = 200;
    private static final int MAX_DESCRIPTION = 100_000;
    private static final int EXCERPT_LENGTH = 160;

    private final CourseRepository courses = new CourseRepository();
    private final CourseCoverRepository covers = new CourseCoverRepository();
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

            String idParam = req.getParameter("id");
            if (idParam != null) {
                Course course = find(idParam, user);
                if (course == null) {
                    error(resp, HttpServletResponse.SC_NOT_FOUND, "Course not found.");
                    return;
                }
                json(resp, HttpServletResponse.SC_OK, toJson(course, true, user, covers.versionOf(course.getId())));
                return;
            }

            List<Course> list = Auth.can(user, PermissionType.COURSE_VIEW_ALL)
                    ? courses.findAll() : courses.findVisibleTo(user.getId());
            Map<Long, Long> coverVersions = covers.versionsByCourse();
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",")
                   .append(toJson(list.get(i), false, user, coverVersions.get(list.get(i).getId())));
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
            if (!Auth.isManager(user) || !Auth.isAjax(req)) {
                error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }

            // Which course? (none = create). Permission is checked before anything is validated.
            Course course;
            String idParam = req.getParameter("id");
            boolean isNew = idParam == null || idParam.trim().isEmpty();
            if (isNew) {
                course = new Course();
                course.setTeacher(user); // the creator owns it
            } else {
                course = find(idParam, user);
                if (course == null) {
                    error(resp, HttpServletResponse.SC_NOT_FOUND, "Course not found.");
                    return;
                }
                if (!Auth.canEdit(user, course)) {
                    error(resp, HttpServletResponse.SC_FORBIDDEN, "You can only edit your own courses.");
                    return;
                }
            }

            String title = trim(req.getParameter("title"));
            String description = req.getParameter("description");
            boolean published = "true".equals(req.getParameter("published")) || "on".equals(req.getParameter("published"));
            CourseStatus status = parseStatus(req.getParameter("status"));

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
            if (status == null) {
                error(resp, HttpServletResponse.SC_BAD_REQUEST, "Unknown status.");
                return;
            }
            if (published && status == CourseStatus.ARCHIVED) {
                error(resp, HttpServletResponse.SC_BAD_REQUEST, "An archived course cannot be published.");
                return;
            }

            final Long previousOwnerId = course.getTeacher().getId();
            final boolean wasPublished = !isNew && course.isPublished();

            // Changing the owner: admins only, and only to an active teacher/admin.
            String teacherParam = req.getParameter("teacherId");
            if (teacherParam != null && !teacherParam.trim().isEmpty()) {
                Long teacherId = parseId(teacherParam);
                if (!Auth.can(user, PermissionType.COURSE_MANAGE_ANY)) {
                    if (teacherId == null || !teacherId.equals(course.getTeacher().getId())) {
                        error(resp, HttpServletResponse.SC_FORBIDDEN, "Only an admin can assign a course to another teacher.");
                        return;
                    }
                } else {
                    User newOwner = teacherId == null ? null : users.findById(teacherId).orElse(null);
                    if (newOwner == null || !Auth.isManager(newOwner)) {
                        error(resp, HttpServletResponse.SC_BAD_REQUEST, "Choose an existing teacher.");
                        return;
                    }
                    course.setTeacher(newOwner);
                }
            }

            course.setTitle(title);
            course.setDescription(description); // sanitized inside the entity
            course.setPublished(published);
            course.setStatus(status);
            Course saved = courses.save(course);
            notifyAboutChanges(user, saved, previousOwnerId, wasPublished);

            json(resp, isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK,
                    toJson(saved, true, user, covers.versionOf(saved.getId())));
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
            Course course = find(req.getParameter("id"), user);
            if (course == null) {
                error(resp, HttpServletResponse.SC_NOT_FOUND, "Course not found.");
                return;
            }
            if (!Auth.canEdit(user, course)) {
                error(resp, HttpServletResponse.SC_FORBIDDEN, "You can only delete your own courses.");
                return;
            }
            courses.softDelete(course);
            json(resp, HttpServletResponse.SC_OK, "{\"deleted\":true}");
        } catch (RuntimeException e) {
            serverError(resp, e);
        }
    }

    // ------------------------------------------------------------------ helpers

    /** Live notifications for the two events people care about. Never throws (see NotificationService). */
    private static void notifyAboutChanges(User actor, Course saved, Long previousOwnerId, boolean wasPublished) {
        String link = "course.html?id=" + saved.getId();
        Long ownerId = saved.getTeacher().getId();
        String actorName = actor.getFirstName() + " " + actor.getLastName();

        if (!ownerId.equals(previousOwnerId) && !ownerId.equals(actor.getId())) {
            NotificationService.notifyUserQuietly(ownerId, NotificationType.COURSE, "Course assigned to you",
                    actorName + " assigned you the course \"" + saved.getTitle() + "\".", link);
        }
        if (saved.isPublished() && !wasPublished) {
            NotificationService.notifyAdminsQuietly(actor.getId(), NotificationType.COURSE, "Course published",
                    actorName + " published \"" + saved.getTitle() + "\".", link);
        }
    }

    /** The course if it exists, is not deleted and {@code user} may see it; otherwise null. */
    private Course find(String idParam, User user) {
        Long id = parseId(idParam);
        Optional<Course> found = id == null ? Optional.<Course>empty() : courses.findById(id);
        return found.isPresent() && Auth.canView(user, found.get()) ? found.get() : null;
    }

    /**
     * List items carry a short plain-text excerpt; the single-course view carries the full HTML.
     * {@code canEdit} tells the UI what to show; the server re-checks on every write.
     */
    private static String toJson(Course c, boolean full, User viewer, Long coverVersion) {
        User t = c.getTeacher();
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"id\":").append(c.getId());
        // The version in the URL changes when the image does, so a replaced cover skips the browser cache.
        sb.append(",\"coverUrl\":").append(coverVersion == null ? "null"
                : Json.quote("api/course-cover?id=" + c.getId() + "&v=" + coverVersion));
        sb.append(",\"title\":").append(Json.quote(c.getTitle()));
        sb.append(",\"published\":").append(c.isPublished());
        sb.append(",\"status\":").append(Json.quote(c.getStatus().name()));
        sb.append(",\"teacherId\":").append(t.getId());
        sb.append(",\"teacherName\":").append(Json.quote(t.getFirstName() + " " + t.getLastName()));
        sb.append(",\"canEdit\":").append(Auth.canEdit(viewer, c));
        sb.append(",\"dateUpdated\":").append(Json.quote(String.valueOf(c.getDateUpdated())));
        if (full) {
            sb.append(",\"description\":").append(Json.quote(c.getDescription() == null ? "" : c.getDescription()));
        } else {
            String text = HtmlSanitizer.plainText(c.getDescription());
            if (text.length() > EXCERPT_LENGTH) {
                text = text.substring(0, EXCERPT_LENGTH).trim() + "…";
            }
            sb.append(",\"excerpt\":").append(Json.quote(text));
        }
        return sb.append('}').toString();
    }

    private static Long parseId(String s) {
        try {
            return s == null ? null : Long.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Missing/blank means DRAFT; an unknown value returns null (rejected by the caller). */
    private static CourseStatus parseStatus(String s) {
        if (s == null || s.trim().isEmpty()) {
            return CourseStatus.DRAFT;
        }
        try {
            return CourseStatus.valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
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
        LOG.log(Level.SEVERE, "Course request failed", e);
        error(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Something went wrong. Please try again.");
    }
}
