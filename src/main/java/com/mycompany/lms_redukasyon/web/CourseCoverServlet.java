package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.Course;
import com.mycompany.lms_redukasyon.models.CourseCover;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.CourseCoverRepository;
import com.mycompany.lms_redukasyon.repositories.CourseRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.logging.Logger;
import javax.servlet.ServletException;
import javax.servlet.annotation.MultipartConfig;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;

/**
 * The cover image of a course.
 * <pre>
 * GET    /api/course-cover?id=5     the image (anyone who may see the course)
 * POST   /api/course-cover?id=5     multipart form, file part named "file": set or replace   (course owner or admin)
 * DELETE /api/course-cover?id=5     remove                                                  (course owner or admin)
 * </pre>
 * The image type is decided here by looking at the file's first bytes (PNG, JPEG, GIF or WebP), never from
 * the file name or the browser's content type; anything else is refused, SVG included because it can carry
 * scripts. The size limit is {@value #MAX_BYTES} bytes. It is served with {@code nosniff} and a locked-down
 * content security policy. A course you may not see answers 404, like the course API does.
 * POST and DELETE need the X-Requested-With header (cross-site request guard).
 */
@WebServlet("/api/course-cover")
@MultipartConfig(maxFileSize = CourseCoverServlet.MAX_BYTES, maxRequestSize = CourseCoverServlet.MAX_BYTES + 65_536)
public class CourseCoverServlet extends HttpServlet {

    static final int MAX_BYTES = 2 * 1024 * 1024;

    private static final Logger LOG = Logger.getLogger(CourseCoverServlet.class.getName());

    private final CourseRepository courses = new CourseRepository();
    private final CourseCoverRepository covers = new CourseCoverRepository();
    private final UserRepository users = new UserRepository();

    // ------------------------------------------------------------------ GET

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            Course course = visibleCourse(req.getParameter("id"), user);
            Optional<CourseCover> cover = course == null ? Optional.<CourseCover>empty()
                    : covers.findActiveByCourse(course.getId());
            if (!cover.isPresent()) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "No cover image.");
                return;
            }
            byte[] data = cover.get().getData();
            resp.setStatus(HttpServletResponse.SC_OK);
            resp.setContentType(cover.get().getContentType());
            resp.setContentLength(data.length);
            resp.setHeader("X-Content-Type-Options", "nosniff");
            resp.setHeader("Content-Security-Policy", "default-src 'none'; sandbox");
            // The page puts a version in the URL (?v=), so a replaced image has a new URL.
            resp.setHeader("Cache-Control", "private, max-age=86400");
            resp.getOutputStream().write(data);
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ POST (set / replace)

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.isAjax(req)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }
            Course course = visibleCourse(req.getParameter("id"), user);
            if (course == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Course not found.");
                return;
            }
            if (!Auth.canEdit(user, course)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "You can only change the cover of your own courses.");
                return;
            }

            byte[] data;
            try {
                Part part = req.getPart("file");
                if (part == null || part.getSize() == 0) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Choose an image to upload.");
                    return;
                }
                data = readLimited(part.getInputStream());
            } catch (IllegalStateException tooBig) { // the container's size limit
                Api.error(resp, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "The image is too large (max 2 MB).");
                return;
            }
            if (data == null) {
                Api.error(resp, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "The image is too large (max 2 MB).");
                return;
            }
            String type = sniff(data);
            if (type == null) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Use a PNG, JPEG, GIF or WebP image.");
                return;
            }

            Optional<CourseCover> existing = covers.findByCourseIncludingDeleted(course.getId());
            CourseCover cover;
            if (existing.isPresent()) {
                cover = existing.get();
                cover.setContentType(type);
                cover.setData(data);
                cover.markRestored(); // no-op unless it had been removed
            } else {
                cover = new CourseCover(course, type, data);
            }
            covers.save(cover);
            Api.json(resp, HttpServletResponse.SC_OK,
                    "{\"coverUrl\":" + Json.quote("api/course-cover?id=" + course.getId() + "&v=" + covers.versionOf(course.getId())) + "}");
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ DELETE

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (!Auth.isAjax(req)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "Not allowed.");
                return;
            }
            Course course = visibleCourse(req.getParameter("id"), user);
            if (course == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Course not found.");
                return;
            }
            if (!Auth.canEdit(user, course)) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "You can only change the cover of your own courses.");
                return;
            }
            Optional<CourseCover> cover = covers.findActiveByCourse(course.getId());
            if (cover.isPresent()) {
                covers.softDelete(cover.get());
            }
            Api.json(resp, HttpServletResponse.SC_OK, "{\"removed\":true}");
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ helpers

    /** The course if it exists, is not deleted and {@code user} may see it; otherwise null. */
    private Course visibleCourse(String idParam, User user) {
        Long id = Api.parseId(idParam);
        Optional<Course> found = id == null ? Optional.<Course>empty() : courses.findById(id);
        return found.isPresent() && Auth.canView(user, found.get()) ? found.get() : null;
    }

    /** All bytes of the stream, or null if there are more than {@link #MAX_BYTES}. */
    private static byte[] readLimited(InputStream in) throws IOException {
        try (InputStream stream = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = stream.read(buffer)) != -1) {
                if (out.size() + n > MAX_BYTES) {
                    return null;
                }
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    /** The image type from the file's first bytes, or null if it is not one we accept. */
    static String sniff(byte[] b) {
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "image/png";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8'
                && (b[4] == '7' || b[4] == '9') && b[5] == 'a') {
            return "image/gif";
        }
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }
}
