package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.repositories.UserRepository;
import java.io.IOException;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.annotation.WebFilter;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Locks the whole API: every {@code /api/*} request must come from a signed-in user, either
 * through the login session (browser pages) or an {@code Authorization: Bearer <JWT>} header
 * (API clients). Only {@code /api/token...} (where tokens are obtained) is public.
 * New API servlets are protected automatically; they still check permissions themselves.
 */
@WebFilter(urlPatterns = {"/api/*"})
public class ApiAuthFilter implements Filter {

    private final UserRepository users = new UserRepository();

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        if (isPublic(req) || Auth.currentUser(req, users) != null) {
            chain.doFilter(request, response);
            return;
        }

        resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        resp.setHeader("WWW-Authenticate", "Bearer");
        resp.setHeader("Cache-Control", "no-store");
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.getWriter().write("{\"error\":\"Not signed in.\"}");
    }

    /** The token endpoints are how a client signs in, so they cannot require sign-in. */
    private static boolean isPublic(HttpServletRequest req) {
        String path = req.getServletPath();
        return "/api/token".equals(path) || "/api/token/refresh".equals(path) || "/api/token/revoke".equals(path);
    }
}
