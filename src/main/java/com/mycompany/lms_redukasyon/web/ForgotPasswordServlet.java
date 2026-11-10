package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.PasswordResetTokenRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Handles the "forgot password" form (forgot-password.html posts to "forgot-password").
 *
 * <p>The answer is always the same ("if that email exists, a link was sent"), whether or not the email
 * belongs to an account, so the form cannot be used to find out who is registered.
 *
 * <p><b>No email is sent yet:</b> the project has no mail server configured, so the reset link is written
 * to the server log instead (see {@link #deliver}). Replace that method with real email sending
 * (e.g. Jakarta Mail) before going live.
 */
@WebServlet("/forgot-password")
public class ForgotPasswordServlet extends HttpServlet {

    /** How long a reset link stays valid. */
    private static final int TOKEN_MINUTES = 30;

    private static final Logger LOG = Logger.getLogger(ForgotPasswordServlet.class.getName());

    private final UserRepository users = new UserRepository();
    private final PasswordResetTokenRepository tokens = new PasswordResetTokenRepository();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.sendRedirect(req.getContextPath() + "/forgot-password.html");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        String email = req.getParameter("email") == null ? "" : req.getParameter("email").trim().toLowerCase();

        if (email.isEmpty() || email.length() > 255) {
            resp.sendRedirect(req.getContextPath() + "/forgot-password.html?error=invalid");
            return;
        }
        try {
            Optional<User> user = users.findByEmail(email);
            if (user.isPresent()) {
                String raw = tokens.issue(user.get(), TOKEN_MINUTES);
                deliver(user.get(), buildLink(req, raw));
            }
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Password reset request failed", e);
            resp.sendRedirect(req.getContextPath() + "/forgot-password.html?error=server");
            return;
        }
        resp.sendRedirect(req.getContextPath() + "/forgot-password.html?sent=1");
    }

    /** Hook for sending the link. Currently logs it; swap for an email sender. */
    private static void deliver(User user, String link) {
        LOG.log(Level.INFO, "Password reset link for {0} (valid {1} min): {2}",
                new Object[] {user.getUsername(), TOKEN_MINUTES, link});
    }

    private static String buildLink(HttpServletRequest req, String rawToken) {
        StringBuilder url = new StringBuilder(req.getScheme()).append("://").append(req.getServerName());
        int port = req.getServerPort();
        if (port != 80 && port != 443) {
            url.append(':').append(port);
        }
        return url.append(req.getContextPath()).append("/reset-password.html?token=").append(rawToken).toString();
    }
}
