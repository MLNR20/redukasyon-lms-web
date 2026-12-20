package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.util.Json;
import com.mycompany.lms_redukasyon.models.Module;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.ModuleRepository;
import java.io.IOException;
import java.net.URI;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.http.HttpServletResponse;

/** Small helpers shared by the module-content and quiz servlets. */
final class Api {

    private Api() {
    }

    static void json(HttpServletResponse resp, int status, String body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-store");
        resp.getWriter().write(body);
    }

    static void error(HttpServletResponse resp, int status, String message) throws IOException {
        json(resp, status, "{\"error\":" + Json.quote(message) + "}");
    }

    static void serverError(Logger log, HttpServletResponse resp, RuntimeException e) throws IOException {
        log.log(Level.SEVERE, "Request failed", e);
        error(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Something went wrong. Please try again.");
    }

    static Long parseId(String s) {
        try {
            return s == null ? null : Long.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The int in [min, max], or null if {@code s} is not a number or is out of range. */
    static Integer parseInt(String s, int min, int max) {
        try {
            int n = Integer.parseInt(s.trim());
            return n >= min && n <= max ? n : null;
        } catch (NumberFormatException | NullPointerException e) {
            return null;
        }
    }

    static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** True for an absolute http or https address (nothing else, so no javascript: links). */
    static boolean isWebUrl(String s) {
        try {
            URI uri = new URI(s);
            String scheme = uri.getScheme();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * The module if it is not deleted, its course is not deleted and {@code user} may see that
     * course; otherwise null (callers answer 404 so hidden courses are not revealed).
     */
    static Module visibleModule(String idParam, User user, ModuleRepository modules) {
        Long id = parseId(idParam);
        Optional<Module> found = id == null ? Optional.<Module>empty() : modules.findById(id);
        if (!found.isPresent()) {
            return null;
        }
        return !found.get().getCourse().isDeleted() && Auth.canView(user, found.get().getCourse())
                ? found.get() : null;
    }
}
