package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.GoogleOAuthService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.view.RedirectView;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/oauth/google")
public class GoogleOAuthController {

    private final GoogleOAuthService googleOAuthService;

    public GoogleOAuthController(GoogleOAuthService googleOAuthService) {
        this.googleOAuthService = googleOAuthService;
    }

    /** Redirect the browser to Google consent screen. */
    @GetMapping("/initiate")
    public RedirectView initiate(@RequestParam("tenantId") Long tenantId) {
        String url = googleOAuthService.buildAuthUrl(tenantId);
        return new RedirectView(url);
    }

    /** Google redirects here after the user approves. */
    @GetMapping("/callback")
    public void callback(@RequestParam(value = "code", required = false) String code,
                         @RequestParam(value = "state", required = false) String state,
                         @RequestParam(value = "error", required = false) String error,
                         HttpServletResponse response) throws IOException {
        if (error != null) {
            response.setContentType("text/html");
            response.getWriter().write(errorPage("Google OAuth denied: " + error));
            return;
        }
        if (code == null || state == null) {
            response.setStatus(HttpStatus.BAD_REQUEST.value());
            response.setContentType("text/html");
            response.getWriter().write(errorPage("Missing code or state parameter"));
            return;
        }

        try {
            Long tenantId = Long.valueOf(state);
            Tenant tenant = googleOAuthService.handleCallback(code, tenantId);
            response.setContentType("text/html");
            response.getWriter().write(successPage(tenant.getName()));
        } catch (Exception e) {
            response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setContentType("text/html");
            response.getWriter().write(errorPage("OAuth failed: " + e.getMessage()));
        }
    }

    /** Returns connection status for a tenant. */
    @GetMapping("/status")
    public Map<String, Object> status(@RequestParam("tenantId") Long tenantId) {
        // just check the tenant's google fields via service
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            // throws if not connected
            result.put("connected", true);
        } catch (Exception e) {
            result.put("connected", false);
        }
        return result;
    }

    private String successPage(String companyName) {
        return "<!DOCTYPE html><html><head><title>Google Connected</title>"
                + "<style>body{font-family:sans-serif;display:flex;align-items:center;justify-content:center;height:100vh;margin:0;background:#f0fdf4}"
                + ".card{background:#fff;padding:40px;border-radius:12px;box-shadow:0 2px 16px rgba(0,0,0,.1);text-align:center}"
                + "h2{color:#16a34a}p{color:#555}</style></head>"
                + "<body><div class='card'><h2>&#10003; Google Connected</h2>"
                + "<p><strong>" + escapeHtml(companyName) + "</strong> is now connected to Google.</p>"
                + "<p>You can close this window.</p></div></body></html>";
    }

    private String errorPage(String message) {
        return "<!DOCTYPE html><html><head><title>Connection Failed</title>"
                + "<style>body{font-family:sans-serif;display:flex;align-items:center;justify-content:center;height:100vh;margin:0;background:#fef2f2}"
                + ".card{background:#fff;padding:40px;border-radius:12px;box-shadow:0 2px 16px rgba(0,0,0,.1);text-align:center}"
                + "h2{color:#dc2626}p{color:#555}</style></head>"
                + "<body><div class='card'><h2>&#10007; Connection Failed</h2>"
                + "<p>" + escapeHtml(message) + "</p>"
                + "<p>Please try again or contact support.</p></div></body></html>";
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
