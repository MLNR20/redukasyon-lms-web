package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.models.RefreshToken;
import com.mycompany.lms_redukasyon.models.User;
import com.mycompany.lms_redukasyon.repositories.RefreshTokenRepository;
import com.mycompany.lms_redukasyon.repositories.UserRepository;
import com.mycompany.lms_redukasyon.security.JwtService;
import com.mycompany.lms_redukasyon.security.PasswordHasher;
import java.io.IOException;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Where API clients get their JWT. All three are POST with form fields:
 * <pre>
 * POST /api/token          username, password  -> access token (JWT) + refresh token
 * POST /api/token/refresh  refreshToken        -> a new pair; the old refresh token stops working
 * POST /api/token/revoke   refreshToken        -> sign this client out
 * </pre>
 * Then call the API with {@code Authorization: Bearer <accessToken>}. Access tokens last
 * 15 minutes; refresh tokens {@value #REFRESH_DAYS} days and are single-use (rotated).
 * These are the only public API endpoints (see ApiAuthFilter). Note: like the login form,
 * there is no rate limiting yet, so put one in front before exposing this to the internet.
 */
@WebServlet({"/api/token", "/api/token/refresh", "/api/token/revoke"})
public class TokenServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(TokenServlet.class.getName());
    private static final int REFRESH_DAYS = 7;

    /** Verified against when the username does not exist, so a wrong username and a wrong password look the same. */
    private static final String DUMMY_HASH = PasswordHasher.hash("not-a-real-password");

    private final UserRepository users = new UserRepository();
    private final RefreshTokenRepository refreshTokens = new RefreshTokenRepository();

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        try {
            String path = req.getServletPath();
            if ("/api/token/refresh".equals(path)) {
                refresh(req, resp);
            } else if ("/api/token/revoke".equals(path)) {
                revoke(req, resp);
            } else {
                login(req, resp);
            }
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Token request failed", e);
            error(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Something went wrong. Please try again.");
        }
    }

    private void login(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String username = trim(req.getParameter("username"));
        String password = req.getParameter("password") == null ? "" : req.getParameter("password");

        User user = null;
        if (!username.isEmpty() && username.length() <= 50) {
            user = users.findByUsername(username).orElse(null); // active users only
        }
        boolean passwordOk = PasswordHasher.verify(password, user != null ? user.getPassword() : DUMMY_HASH);
        if (user == null || !passwordOk) {
            error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Invalid username or password.");
            return;
        }
        pair(resp, user, refreshTokens.issue(user, REFRESH_DAYS));
    }

    private void refresh(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String raw = trim(req.getParameter("refreshToken"));
        Optional<RefreshToken> current = refreshTokens.findActive(raw);
        // The user must still exist (not soft-deleted), otherwise the token is useless.
        User user = current.isPresent() ? users.findById(current.get().getUser().getId()).orElse(null) : null;
        Optional<String> next = user == null ? Optional.<String>empty() : refreshTokens.rotate(raw, REFRESH_DAYS);
        if (user == null || !next.isPresent()) {
            error(resp, HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired refresh token.");
            return;
        }
        pair(resp, user, next.get());
    }

    private void revoke(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        boolean revoked = refreshTokens.revoke(trim(req.getParameter("refreshToken")));
        json(resp, HttpServletResponse.SC_OK, "{\"revoked\":" + revoked + "}");
    }

    private static void pair(HttpServletResponse resp, User user, String refreshToken) throws IOException {
        json(resp, HttpServletResponse.SC_OK, "{\"accessToken\":" + Json.quote(JwtService.issue(user.getId()))
                + ",\"tokenType\":\"Bearer\""
                + ",\"expiresIn\":" + JwtService.ACCESS_TOKEN_SECONDS
                + ",\"refreshToken\":" + Json.quote(refreshToken)
                + ",\"refreshExpiresInDays\":" + REFRESH_DAYS + "}");
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static void json(HttpServletResponse resp, int status, String body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-store"); // tokens must never be cached
        resp.setHeader("Pragma", "no-cache");
        resp.getWriter().write(body);
    }

    private static void error(HttpServletResponse resp, int status, String message) throws IOException {
        json(resp, status, "{\"error\":" + Json.quote(message) + "}");
    }
}
