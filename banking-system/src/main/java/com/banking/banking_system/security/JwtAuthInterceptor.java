package com.banking.banking_system.security;

import com.banking.banking_system.exception.ForbiddenException;
import com.banking.banking_system.exception.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Authenticates every /api request (except login/register) from the
 * "Authorization: Bearer &lt;jwt&gt;" header and enforces admin-only endpoints.
 * Per-resource ownership checks (own accounts / own history) live in {@link CurrentUser}.
 */
@Component
public class JwtAuthInterceptor implements HandlerInterceptor {

    public static final String PRINCIPAL_ATTRIBUTE = "authPrincipal";

    private final JwtService jwtService;

    public JwtAuthInterceptor(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true; // CORS preflight
        }

        // Prevent browsers from caching authenticated API responses across Back/Forward navigation
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0");
        response.setHeader("Pragma", "no-cache");
        response.setDateHeader("Expires", 0);

        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new UnauthorizedException("Authentication required. Please login.");
        }

        AuthPrincipal principal = jwtService.verify(header.substring(7).trim());
        request.setAttribute(PRINCIPAL_ATTRIBUTE, principal);

        if (isAdminOnly(request.getMethod(), request.getRequestURI()) && !principal.isAdmin()) {
            throw new ForbiddenException("Admin access required");
        }
        return true;
    }

    private boolean isAdminOnly(String method, String path) {
        boolean get = "GET".equalsIgnoreCase(method);

        if (path.startsWith("/api/audit")
                || path.startsWith("/api/failed-transactions")
                || path.startsWith("/api/customers")
                || path.startsWith("/api/auth/admin/")) {
            return true;
        }
        if (path.startsWith("/api/reports/")) {
            // customer-history / customer-failed are allowed for the owner (checked in controller)
            return !(path.startsWith("/api/reports/customer-history/")
                    || path.startsWith("/api/reports/customer-failed/"));
        }
        if (get && (path.equals("/api/accounts") || path.equals("/api/transactions"))) {
            return true;
        }
        return false;
    }
}
