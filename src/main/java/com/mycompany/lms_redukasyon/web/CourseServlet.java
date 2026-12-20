package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.Course;
import com.mycompany.lms_redukasyon.models.CourseStatus;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.security.AccessRules;
import com.mycompany.lms_redukasyon.security.HtmlSanitizer;
import com.mycompany.lms_redukasyon.services.CourseService;
import com.mycompany.lms_redukasyon.services.CourseService.CourseForm;
import com.mycompany.lms_redukasyon.util.Json;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import javax.servlet.annotation.WebServlet;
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
 * Rules (enforced by {@link CourseService}, never only in the UI):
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
public class CourseServlet extends ApiServlet {

    private static final int EXCERPT_LENGTH = 160;

    private final CourseService courses = new CourseService();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        read(req, resp, user -> {
            if (req.getParameter("id") != null) {
                Course course = courses.get(user, Api.parseId(req.getParameter("id")));
                Api.json(resp, HttpServletResponse.SC_OK,
                        toJson(course, true, user, courses.coverVersion(course.getId())));
                return;
            }
            List<Course> list = courses.list(user);
            Map<Long, Long> coverVersions = courses.coverVersions();
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",")
                   .append(toJson(list.get(i), false, user, coverVersions.get(list.get(i).getId())));
            }
            Api.json(resp, HttpServletResponse.SC_OK, out.append(']').toString());
        });
    }

    /** Create (no id) or update (id). */
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        write(req, resp, user -> {
            String idParam = req.getParameter("id");
            boolean isNew = Api.isBlank(idParam);
            Course saved = isNew
                    ? courses.create(user, form(req))
                    : courses.update(user, Api.parseId(idParam), form(req));
            Api.json(resp, isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK,
                    toJson(saved, true, user, courses.coverVersion(saved.getId())));
        });
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        write(req, resp, user -> {
            courses.delete(user, Api.parseId(req.getParameter("id")));
            Api.json(resp, HttpServletResponse.SC_OK, "{\"deleted\":true}");
        });
    }

    // ------------------------------------------------------------------ helpers

    private static CourseForm form(HttpServletRequest req) {
        String published = req.getParameter("published");
        String teacher = req.getParameter("teacherId");
        return new CourseForm(
                Api.trim(req.getParameter("title")),
                req.getParameter("description"),
                "true".equals(published) || "on".equals(published),
                parseStatus(req.getParameter("status")),
                !Api.isBlank(teacher),
                Api.parseId(teacher));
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
        sb.append(",\"canEdit\":").append(AccessRules.canEdit(viewer, c));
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
}
