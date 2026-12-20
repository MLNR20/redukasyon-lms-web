package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.services.AuthService;
import java.io.IOException;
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
 * belongs to an account, so the form cannot be used to find out who is registered. How the link is
 * delivered is up to {@link AuthService#requestPasswordReset}.
 */
@WebServlet("/forgot-password")
public class ForgotPasswordServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(ForgotPasswordServlet.class.getName());

    private final AuthService auth = new AuthService();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.sendRedirect(req.getContextPath() + "/forgot-password.html");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        String email = Api.trim(req.getParameter("email")).toLowerCase();

        if (email.isEmpty() || email.length() > 255) {
            resp.sendRedirect(req.getContextPath() + "/forgot-password.html?error=invalid");
            return;
        }
        try {
            auth.requestPasswordReset(email, token -> buildLink(req, token));
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Password reset request failed", e);
            resp.sendRedirect(req.getContextPath() + "/forgot-password.html?error=server");
            return;
        }
        resp.sendRedirect(req.getContextPath() + "/forgot-password.html?sent=1");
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
