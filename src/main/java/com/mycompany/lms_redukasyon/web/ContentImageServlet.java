package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.Module;
import com.mycompany.lms_redukasyon.models.ModuleContent;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.ModuleContentRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.storage.ImageStorage;
import java.io.IOException;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Serves the picture of an IMAGE material.
 * <pre>
 * GET /api/content-image?id=4     the image (anyone who may see the course)
 * </pre>
 * The picture is read from the image storage container and streamed through here, so the container is
 * never exposed to browsers and the course's visibility rules apply. The content type comes from what
 * was found in the file's first bytes at upload time. Uploading, replacing and removing go through
 * {@link ModuleContentServlet}. Hidden or missing items answer 404.
 */
@WebServlet("/api/content-image")
public class ContentImageServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(ContentImageServlet.class.getName());

    private final ModuleContentRepository contents = new ModuleContentRepository();
    private final UserRepository users = new UserRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            Long id = Api.parseId(req.getParameter("id"));
            Optional<ModuleContent> found = id == null ? Optional.<ModuleContent>empty() : contents.findById(id);
            ModuleContent content = found.isPresent() ? found.get() : null;
            if (content != null) {
                Module module = content.getModule();
                if (module.isDeleted() || module.getCourse().isDeleted() || !Auth.canView(user, module.getCourse())) {
                    content = null;
                }
            }
            if (content == null || content.getImageKey() == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "No image.");
                return;
            }

            ImageStorage.Stored stored;
            try {
                stored = ImageStorage.get(content.getImageKey());
            } catch (IOException e) {
                LOG.log(Level.WARNING, "Could not read the image from storage", e);
                Api.error(resp, HttpServletResponse.SC_BAD_GATEWAY, "The image storage container is not reachable.");
                return;
            }
            if (stored == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "No image.");
                return;
            }
            resp.setStatus(HttpServletResponse.SC_OK);
            resp.setContentType(content.getImageType());
            resp.setContentLength(stored.data.length);
            resp.setHeader("X-Content-Type-Options", "nosniff");
            resp.setHeader("Content-Security-Policy", "default-src 'none'; sandbox");
            // The page puts a version in the URL (?v=), so a replaced image has a new URL.
            resp.setHeader("Cache-Control", "private, max-age=86400");
            resp.getOutputStream().write(stored.data);
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }
}
