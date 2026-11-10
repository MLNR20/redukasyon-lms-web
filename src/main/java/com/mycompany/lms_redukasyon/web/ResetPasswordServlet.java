package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.repositories.PasswordResetTokenRepository;
import com.mycompany.lms_redukasyon.security.PasswordHasher;
import jakarta.persistence.PersistenceException;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Handles reset-password.html. The page checks the link with {@code GET reset-password?token=...}
 * (answers {@code 200 ok} or {@code 400 invalid}) and the form posts the new password to the same URL.
 * On success the user is signed out of every device and sent to the login page.
 */
@WebServlet("/reset-password")
public class ResetPasswordServlet extends HttpServlet {

    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final Logger LOG = Logger.getLogger(ResetPasswordServlet.class.getName());

    private final PasswordResetTokenRepository tokens = new PasswordResetTokenRepository();

    /** Lets the page tell a good link from a dead one before showing the form. */
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setHeader("Cache-Control", "no-store");
        resp.setContentType("text/plain");
        try {
            boolean valid = tokens.isValid(req.getParameter("token"));
            resp.setStatus(valid ? HttpServletResponse.SC_OK : HttpServletResponse.SC_BAD_REQUEST);
            resp.getWriter().write(valid ? "ok" : "invalid");
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Reset token check failed", e);
            resp.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            resp.getWriter().write("server");
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        String token = req.getParameter("token") == null ? "" : req.getParameter("token");
        String password = req.getParameter("password");
        String confirm = req.getParameter("confirmPassword");

        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            fail(req, resp, token, "Password must be at least " + MIN_PASSWORD_LENGTH + " characters.");
            return;
        }
        if (!password.equals(confirm)) {
            fail(req, resp, token, "Passwords do not match.");
            return;
        }

        boolean changed;
        try {
            changed = tokens.redeem(token, PasswordHasher.hash(password));
        } catch (PersistenceException e) {
            LOG.log(Level.SEVERE, "Password reset failed", e);
            fail(req, resp, token, "Something went wrong. Please try again.");
            return;
        }
        if (!changed) {
            resp.sendRedirect(req.getContextPath() + "/forgot-password.html?error=expired");
            return;
        }
        resp.sendRedirect(req.getContextPath() + "/login.html?reset=1");
    }

    private static void fail(HttpServletRequest req, HttpServletResponse resp, String token, String message)
            throws IOException {
        resp.sendRedirect(req.getContextPath() + "/reset-password.html?token="
                + URLEncoder.encode(token, "UTF-8") + "&error=" + URLEncoder.encode(message, "UTF-8"));
    }
}
