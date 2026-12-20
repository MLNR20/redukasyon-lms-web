package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.ContentType;
import com.mycompany.lms_redukasyon.models.Module;
import com.mycompany.lms_redukasyon.models.ModuleContent;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.ModuleContentRepository;
import com.mycompany.lms_redukasyon.repositories.ModuleRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.storage.ImageStorage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.ServletException;
import javax.servlet.annotation.MultipartConfig;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;

/**
 * JSON API for the learning material inside a module (text lessons, videos, links, images).
 * <pre>
 * GET    /api/contents?moduleId=9   the module's contents, in order
 * GET    /api/contents?id=4         one content item
 * POST   /api/contents              create (moduleId + title + type) or update (id + title + type)
 * DELETE /api/contents?id=4         soft delete
 * </pre>
 * Same rules as {@link ModuleServlet}: whoever may see the course may read its contents; only the
 * course's owner or an admin may create, change or delete them. An item cannot move to another
 * module. TEXT items carry {@code body} (sanitized HTML); VIDEO and LINK items carry an
 * http(s) {@code url}. IMAGE items carry an uploaded picture: send the POST as multipart form data
 * with the picture in the part named {@code file} (required on create, optional on update, where it
 * replaces the old one). The picture goes to the image storage container ({@link ImageStorage}), never
 * the database, and is read back through {@link ContentImageServlet}. Its type is found from the
 * file's first bytes (PNG, JPEG, GIF or WebP, max 5 MB). POST/DELETE need the
 * X-Requested-With: XMLHttpRequest header.
 */
@WebServlet("/api/contents")
@MultipartConfig(maxFileSize = ModuleContentServlet.MAX_IMAGE_BYTES, maxRequestSize = ModuleContentServlet.MAX_IMAGE_BYTES + 262_144)
public class ModuleContentServlet extends HttpServlet {

    static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;

    private static final Logger LOG = Logger.getLogger(ModuleContentServlet.class.getName());
    private static final int MAX_TITLE = 200;
    private static final int MAX_BODY = 200_000;
    private static final int MAX_URL = 1000;
    private static final int MAX_POSITION = 10_000;

    private final ModuleContentRepository contents = new ModuleContentRepository();
    private final ModuleRepository modules = new ModuleRepository();
    private final UserRepository users = new UserRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            User user = Auth.currentUser(req, users);
            if (user == null) {
                Api.error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Not signed in.");
                return;
            }
            if (req.getParameter("id") != null) {
                ModuleContent content = findContent(req.getParameter("id"), user);
                if (content == null) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Content not found.");
                    return;
                }
                Api.json(resp, HttpServletResponse.SC_OK, toJson(content, user));
                return;
            }
            Module module = Api.visibleModule(req.getParameter("moduleId"), user, modules);
            if (module == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Module not found.");
                return;
            }
            List<ModuleContent> list = contents.findByModule(module.getId());
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ",").append(toJson(list.get(i), user));
            }
            Api.json(resp, HttpServletResponse.SC_OK, out.append(']').toString());
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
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

            // A multipart request carries the picture. Read the parts now so a too-large upload is
            // answered clearly (and the other form fields are available below).
            Part filePart = null;
            String requestType = req.getContentType();
            if (requestType != null && requestType.toLowerCase().startsWith("multipart/")) {
                try {
                    filePart = req.getPart("file");
                } catch (IllegalStateException tooBig) { // the container's size limit
                    Api.error(resp, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "The image is too large (max 5 MB).");
                    return;
                } catch (ServletException unreadable) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Could not read the upload.");
                    return;
                }
            }

            // Which item (update) or which module (create)? Permission comes before validation.
            boolean isNew = Api.isBlank(req.getParameter("id"));
            ModuleContent content;
            Module module;
            if (isNew) {
                module = Api.visibleModule(req.getParameter("moduleId"), user, modules);
                if (module == null) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Module not found.");
                    return;
                }
                content = new ModuleContent();
                content.setModule(module);
            } else {
                content = findContent(req.getParameter("id"), user);
                if (content == null) {
                    Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Content not found.");
                    return;
                }
                module = content.getModule();
            }
            if (!Auth.canEdit(user, module.getCourse())) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "You can only change content of your own courses.");
                return;
            }

            String title = Api.trim(req.getParameter("title"));
            if (title.isEmpty()) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Please enter a title.");
                return;
            }
            if (title.length() > MAX_TITLE) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "The title is too long (max " + MAX_TITLE + " characters).");
                return;
            }
            ContentType type = parseType(req.getParameter("type"));
            if (type == null) {
                Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Choose TEXT, VIDEO, LINK or IMAGE.");
                return;
            }

            byte[] newImage = null;   // a picture uploaded with this request
            String newImageType = null;
            if (type == ContentType.IMAGE) {
                if (filePart != null && filePart.getSize() > 0) {
                    newImage = readLimited(filePart.getInputStream());
                    if (newImage == null) {
                        Api.error(resp, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "The image is too large (max 5 MB).");
                        return;
                    }
                    newImageType = CourseCoverServlet.sniff(newImage);
                    if (newImageType == null) {
                        Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Use a PNG, JPEG, GIF or WebP image.");
                        return;
                    }
                    if (!ImageStorage.isConfigured()) {
                        Api.error(resp, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                                "Image storage is not set up. Start the storage container and set LMS_STORAGE_ACCESS_KEY and LMS_STORAGE_SECRET_KEY.");
                        return;
                    }
                } else if (content.getImageKey() == null) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Choose an image to upload.");
                    return;
                }
                content.setBody(null);
                content.setUrl(null);
            } else if (type == ContentType.TEXT) {
                String body = req.getParameter("body");
                if (body != null && body.length() > MAX_BODY) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "The text is too long.");
                    return;
                }
                content.setBody(body); // sanitized inside the entity
                content.setUrl(null);
                if (content.getBody() == null) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Please write the lesson text.");
                    return;
                }
            } else {
                String url = Api.trim(req.getParameter("url"));
                if (url.isEmpty() || url.length() > MAX_URL || !Api.isWebUrl(url)) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Please enter a valid http(s) address.");
                    return;
                }
                content.setUrl(url);
                content.setBody(null);
            }

            // Position: blank = last on create, unchanged on update.
            String positionParam = Api.trim(req.getParameter("position"));
            if (!positionParam.isEmpty()) {
                Integer position = Api.parseInt(positionParam, 1, MAX_POSITION);
                if (position == null) {
                    Api.error(resp, HttpServletResponse.SC_BAD_REQUEST, "Position must be a number from 1 to " + MAX_POSITION + ".");
                    return;
                }
                content.setPosition(position);
            } else if (isNew) {
                content.setPosition(contents.nextPosition(module.getId()));
            }

            content.setTitle(title);
            content.setType(type);

            // The picture goes to the storage container first; the database row only remembers its name.
            String oldKey = null;   // a stored picture this save makes obsolete
            String newKey = null;
            if (type != ContentType.IMAGE && content.getImageKey() != null) { // no longer an image
                oldKey = content.getImageKey();
                content.clearImage();
            }
            if (newImage != null) {
                newKey = "contents/" + UUID.randomUUID();
                try {
                    ImageStorage.put(newKey, newImage, newImageType);
                } catch (IOException e) {
                    LOG.log(Level.WARNING, "Could not store the image", e);
                    Api.error(resp, HttpServletResponse.SC_BAD_GATEWAY,
                            "The image storage container is not reachable. Is it running?");
                    return;
                }
                oldKey = content.getImageKey(); // replaced (null for a new item)
                content.setImage(newKey, newImageType, newImage.length);
            }
            ModuleContent saved;
            try {
                saved = contents.save(content);
            } catch (RuntimeException e) {
                deleteStored(newKey); // do not leave a file nothing points at
                throw e;
            }
            deleteStored(oldKey);
            Api.json(resp, isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK, toJson(saved, user));
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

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
            ModuleContent content = findContent(req.getParameter("id"), user);
            if (content == null) {
                Api.error(resp, HttpServletResponse.SC_NOT_FOUND, "Content not found.");
                return;
            }
            if (!Auth.canEdit(user, content.getModule().getCourse())) {
                Api.error(resp, HttpServletResponse.SC_FORBIDDEN, "You can only delete content of your own courses.");
                return;
            }
            contents.softDelete(content);
            Api.json(resp, HttpServletResponse.SC_OK, "{\"deleted\":true}");
        } catch (RuntimeException e) {
            Api.serverError(LOG, resp, e);
        }
    }

    // ------------------------------------------------------------------ helpers

    /** The item if it is not deleted, its module and course are not deleted and {@code user} may see the course. */
    private ModuleContent findContent(String idParam, User user) {
        Long id = Api.parseId(idParam);
        Optional<ModuleContent> found = id == null ? Optional.<ModuleContent>empty() : contents.findById(id);
        if (!found.isPresent()) {
            return null;
        }
        Module module = found.get().getModule();
        return !module.isDeleted() && !module.getCourse().isDeleted() && Auth.canView(user, module.getCourse())
                ? found.get() : null;
    }

    /** Removes a file from the storage container; a failure only leaves an unused file behind, so it is just logged. */
    private static void deleteStored(String key) {
        if (key == null) {
            return;
        }
        try {
            ImageStorage.delete(key);
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "Could not remove stored image " + key, e);
        }
    }

    /** All bytes of the stream, or null if there are more than {@link #MAX_IMAGE_BYTES}. */
    private static byte[] readLimited(InputStream in) throws IOException {
        try (InputStream stream = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = stream.read(buffer)) != -1) {
                if (out.size() + n > MAX_IMAGE_BYTES) {
                    return null;
                }
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static ContentType parseType(String s) {
        try {
            return s == null ? null : ContentType.valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String toJson(ModuleContent c, User viewer) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"id\":").append(c.getId());
        sb.append(",\"moduleId\":").append(c.getModule().getId());
        sb.append(",\"title\":").append(Json.quote(c.getTitle()));
        sb.append(",\"type\":").append(Json.quote(c.getType().name()));
        sb.append(",\"position\":").append(c.getPosition());
        sb.append(",\"body\":").append(Json.quote(c.getBody() == null ? "" : c.getBody()));
        sb.append(",\"url\":").append(Json.quote(c.getUrl() == null ? "" : c.getUrl()));
        // The key's last characters change with every new upload, so a replaced picture gets a new URL.
        String key = c.getImageKey();
        sb.append(",\"imageUrl\":").append(Json.quote(key == null ? ""
                : "api/content-image?id=" + c.getId() + "&v=" + key.substring(Math.max(0, key.length() - 8))));
        sb.append(",\"imageSize\":").append(c.getImageSize() == null ? 0 : c.getImageSize());
        sb.append(",\"canEdit\":").append(Auth.canEdit(viewer, c.getModule().getCourse()));
        return sb.append('}').toString();
    }
}
