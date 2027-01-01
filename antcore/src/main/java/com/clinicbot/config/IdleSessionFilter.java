package com.clinicbot.config;

import com.clinicbot.service.PortalAuthService;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/** Rejects a portal token that has had no use for the stored login kick-out. */
@Component
public class IdleSessionFilter extends OncePerRequestFilter {

    private final PortalAuthService portalAuthService;

    public IdleSessionFilter(PortalAuthService portalAuthService) {
        this.portalAuthService = portalAuthService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (portalAuthService.idleMinutes() > 0 && guarded(request)) {
            if (!portalAuthService.keepAlive(request.getHeader("Authorization"))) {
                response.setStatus(401);
                response.setCharacterEncoding("UTF-8");
                response.setContentType("application/json");
                response.getWriter().write("{\"message\":\"Signed out after inactivity.\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static boolean guarded(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path == null || !path.startsWith("/api/") || path.startsWith("/api/auth/login")
                || path.startsWith("/api/public/") || path.startsWith("/api/meta/data-deletion/")
                || path.startsWith("/api/integrations/inbound/")) {
            return false;
        }
        String authorization = request.getHeader("Authorization");
        return authorization != null && authorization.trim().length() > 0;
    }
}
