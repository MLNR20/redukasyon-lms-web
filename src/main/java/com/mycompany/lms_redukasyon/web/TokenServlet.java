package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.services.AuthService;
import com.mycompany.lms_redukasyon.services.AuthService.TokenPair;
import com.mycompany.lms_redukasyon.services.ServiceException;
import com.mycompany.lms_redukasyon.security.JwtService;
import com.mycompany.lms_redukasyon.util.Json;
import java.io.IOException;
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
 * 15 minutes; refresh tokens {@value AuthService#REFRESH_DAYS} days and are single-use (rotated).
 * These are the only public API endpoints (see ApiAuthFilter). Note: like the login form,
 * there is no rate limiting yet, so put one in front before exposing this to the internet.
 */
@WebServlet({"/api/token", "/api/token/refresh", "/api/token/revoke"})
public class TokenServlet extends HttpServlet {

    private static final Logger LOG = Logger.getLogger(TokenServlet.class.getName());

    private final AuthService auth = new AuthService();

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        try {
            String path = req.getServletPath();
            String refreshToken = Api.trim(req.getParameter("refreshToken"));
            if ("/api/token/refresh".equals(path)) {
                pair(resp, auth.refreshTokens(refreshToken));
            } else if ("/api/token/revoke".equals(path)) {
                json(resp, HttpServletResponse.SC_OK, "{\"revoked\":" + auth.revokeToken(refreshToken) + "}");
            } else {
                String password = req.getParameter("password") == null ? "" : req.getParameter("password");
                pair(resp, auth.issueTokens(Api.trim(req.getParameter("username")), password));
            }
        } catch (ServiceException e) {
            json(resp, e.getStatus(), "{\"error\":" + Json.quote(e.getMessage()) + "}");
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "Token request failed", e);
            json(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "{\"error\":\"Something went wrong. Please try again.\"}");
        }
    }

    private static void pair(HttpServletResponse resp, TokenPair tokens) throws IOException {
        json(resp, HttpServletResponse.SC_OK, "{\"accessToken\":" + Json.quote(tokens.accessToken)
                + ",\"tokenType\":\"Bearer\""
                + ",\"expiresIn\":" + JwtService.ACCESS_TOKEN_SECONDS
                + ",\"refreshToken\":" + Json.quote(tokens.refreshToken)
                + ",\"refreshExpiresInDays\":" + AuthService.REFRESH_DAYS + "}");
    }

    private static void json(HttpServletResponse resp, int status, String body) throws IOException {
        resp.setHeader("Pragma", "no-cache"); // tokens must never be cached
        Api.json(resp, status, body);
    }
}
