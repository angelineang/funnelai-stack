package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.ChannelConnectService;
import com.clinicbot.service.GoogleBusinessProfileService;
import com.clinicbot.service.GoogleCalendarService;
import com.clinicbot.service.GoogleOAuthService;
import com.clinicbot.service.GoogleSearchConsoleService;
import com.clinicbot.service.GoogleSignInService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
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
    private final TenantRepository tenantRepository;
    private final ChannelConnectService channelConnectService;
    private final GoogleSignInService googleSignInService;
    private final GoogleCalendarService googleCalendarService;
    private final GoogleSearchConsoleService googleSearchConsoleService;
    private final GoogleBusinessProfileService googleBusinessProfileService;
    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;

    public GoogleOAuthController(GoogleOAuthService googleOAuthService,
                                 TenantRepository tenantRepository,
                                 ChannelConnectService channelConnectService,
                                 GoogleSignInService googleSignInService,
                                 GoogleCalendarService googleCalendarService,
                                 GoogleSearchConsoleService googleSearchConsoleService,
                                 GoogleBusinessProfileService googleBusinessProfileService,
                                 PortalAuthService portalAuthService,
                                 PortalAccessService portalAccessService) {
        this.googleOAuthService = googleOAuthService;
        this.tenantRepository = tenantRepository;
        this.channelConnectService = channelConnectService;
        this.googleSignInService = googleSignInService;
        this.googleCalendarService = googleCalendarService;
        this.googleSearchConsoleService = googleSearchConsoleService;
        this.googleBusinessProfileService = googleBusinessProfileService;
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
    }

    /** Redirect the browser to Google consent screen. Accepts tenantId or company code. */
    @GetMapping("/initiate")
    public RedirectView initiate(@RequestParam(value = "tenantId", required = false) Long tenantId,
                                 @RequestParam(value = "company", required = false) String company,
                                 @RequestParam(value = "features", required = false) String features) {
        Long id = resolveTenantId(tenantId, company);
        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Tenant not found"));
        String url = googleOAuthService.buildUnifiedAuthUrl(
                tenant, GoogleOAuthService.parseFeatures(features));
        return new RedirectView(url);
    }

    /** Unified Google hub status (Dashboard Google card). Company session. */
    @GetMapping("/hub")
    public Map<String, Object> hub(@RequestHeader(value = "Authorization", required = false) String auth,
                                   @RequestParam(value = "company", required = false) String company) {
        Tenant tenant = portalAuthService.requireTenant(auth, company);
        return googleOAuthService.status(tenant);
    }

    /** One-login connect URL for the selected features. Owner/admin only. */
    @GetMapping("/connect-url")
    public Map<String, Object> connectUrl(@RequestHeader(value = "Authorization", required = false) String auth,
                                          @RequestParam(value = "company", required = false) String company,
                                          @RequestParam(value = "features", required = false) String features) {
        Tenant tenant = requireManager(auth, company);
        Map<String, Object> out = googleOAuthService.status(tenant);
        out.put("url", googleOAuthService.buildUnifiedAuthUrl(
                tenant, GoogleOAuthService.parseFeatures(features)));
        return out;
    }

    /** Disconnect all Google features. Owner/admin only. */
    @org.springframework.web.bind.annotation.PostMapping("/disconnect-all")
    public Map<String, Object> disconnectAll(@RequestHeader(value = "Authorization", required = false) String auth,
                                             @RequestParam(value = "company", required = false) String company) {
        Tenant tenant = requireManager(auth, company);
        googleOAuthService.disconnectAll(tenant);
        return googleOAuthService.status(tenant);
    }

    /** Disable one feature locally (calendar|gsc|gbp). Owner/admin only. */
    @org.springframework.web.bind.annotation.PostMapping("/disable")
    public Map<String, Object> disable(@RequestHeader(value = "Authorization", required = false) String auth,
                                       @RequestParam(value = "company", required = false) String company,
                                       @RequestParam(value = "feature", required = false) String feature) {
        Tenant tenant = requireManager(auth, company);
        googleOAuthService.disableFeature(tenant, feature == null ? "" : feature.trim().toLowerCase());
        return googleOAuthService.status(tenant);
    }

    private Tenant requireManager(String auth, String company) {
        Tenant tenant = portalAuthService.requireTenant(auth, company);
        PortalUser user = portalAuthService.findSessionUser(auth);
        if (user == null || !(portalAccessService.isSuperuser(user)
                || portalAccessService.canManageUsers(user))) {
            throw new PortalForbiddenException("Only the company owner/admin can manage the Google connection.");
        }
        return tenant;
    }

    /** Google redirects here after the user approves. */
    @GetMapping("/callback")
    public void callback(@RequestParam(value = "code", required = false) String code,
                         @RequestParam(value = "state", required = false) String state,
                         @RequestParam(value = "error", required = false) String error,
                         HttpServletResponse response) throws IOException {
        if (GoogleSignInService.isPortalState(state)) {
            if (error != null) {
                response.sendRedirect("/login?google_error=denied");
                return;
            }
            response.sendRedirect(googleSignInService.finish(code, state));
            return;
        }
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

        if (state != null && state.startsWith(GoogleOAuthService.STATE_PREFIX)) {
            try {
                String rest = state.substring(GoogleOAuthService.STATE_PREFIX.length());
                String[] parts = rest.split(":", 2);
                Long tenantId = Long.valueOf(parts[0]);
                googleOAuthService.handleUnifiedCallback(code, tenantId,
                        GoogleOAuthService.parseFeatures(parts.length > 1 ? parts[1] : null));
                response.setContentType("text/html");
                response.getWriter().write(successPage("Google"));
            } catch (Exception e) {
                response.setContentType("text/html");
                response.getWriter().write(errorPage("Google connect failed: " + e.getMessage()));
            }
            return;
        }
        if (state != null && state.startsWith(GoogleSearchConsoleService.STATE_PREFIX)) {
            if (error != null || code == null) {
                response.sendRedirect("/?page=dashboard#google-connection");
                return;
            }
            try {
                Long tenantId = Long.valueOf(state.substring(GoogleSearchConsoleService.STATE_PREFIX.length()));
                googleSearchConsoleService.handleCallback(code, tenantId);
                response.setContentType("text/html");
                response.getWriter().write(successPage("Google Search Console"));
            } catch (Exception e) {
                response.setContentType("text/html");
                response.getWriter().write(errorPage("Google Search Console connect failed: " + e.getMessage()));
            }
            return;
        }
        if (state != null && state.startsWith(GoogleBusinessProfileService.STATE_PREFIX)) {
            if (error != null || code == null) {
                response.sendRedirect("/?page=dashboard#google-connection");
                return;
            }
            try {
                Long tenantId = Long.valueOf(state.substring(GoogleBusinessProfileService.STATE_PREFIX.length()));
                googleBusinessProfileService.handleCallback(code, tenantId);
                response.setContentType("text/html");
                response.getWriter().write(successPage("Google Business Profile"));
            } catch (Exception e) {
                response.setContentType("text/html");
                response.getWriter().write(errorPage("Google Business Profile connect failed: " + e.getMessage()));
            }
            return;
        }
        if (state != null && state.startsWith(GoogleCalendarService.STATE_PREFIX)) {
            if (error != null || code == null) {
                response.sendRedirect("/?page=dashboard#google-connection");
                return;
            }
            try {
                Long tenantId = Long.valueOf(state.substring(GoogleCalendarService.STATE_PREFIX.length()));
                googleCalendarService.handleCallback(code, tenantId);
                response.setContentType("text/html");
                response.getWriter().write(successPage("Google Calendar"));
            } catch (Exception e) {
                response.setContentType("text/html");
                response.getWriter().write(errorPage("Google Calendar connect failed: " + e.getMessage()));
            }
            return;
        }
        if (state != null && !state.matches("\\d+")) {
            response.sendRedirect(channelConnectService.finishFromState(code, state));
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

    /** Returns connection status for a tenant by tenantId or company code. */
    @GetMapping("/status")
    public Map<String, Object> status(@RequestParam(value = "tenantId", required = false) Long tenantId,
                                      @RequestParam(value = "company", required = false) String company) {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            Long id = resolveTenantId(tenantId, company);
            Tenant tenant = tenantRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Tenant not found"));
            result.putAll(googleOAuthService.status(tenant));
        } catch (Exception e) {
            result.put("connected", false);
            result.put("error", e.getMessage());
        }
        return result;
    }

    /** Disconnect Google from a tenant. */
    @org.springframework.web.bind.annotation.PostMapping("/disconnect")
    public Map<String, Object> disconnect(@RequestParam(value = "tenantId", required = false) Long tenantId,
                                          @RequestParam(value = "company", required = false) String company) {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            Long id = resolveTenantId(tenantId, company);
            Tenant tenant = tenantRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Tenant not found"));
            googleOAuthService.disconnectAll(tenant);
            result.put("disconnected", true);
        } catch (Exception e) {
            result.put("disconnected", false);
            result.put("error", e.getMessage());
        }
        return result;
    }

    private Long resolveTenantId(Long tenantId, String company) {
        if (tenantId != null) return tenantId;
        if (company != null && !company.isEmpty()) {
            return tenantRepository.findByCode(company)
                    .orElseThrow(() -> new RuntimeException("Company not found: " + company))
                    .getId();
        }
        throw new RuntimeException("Either tenantId or company is required");
    }

    private String successPage(String companyName) {
        return "<!DOCTYPE html><html><head><title>Google Connected</title>"
                + "<style>body{font-family:sans-serif;display:flex;align-items:center;justify-content:center;height:100vh;margin:0;background:#f0fdf4}"
                + ".card{background:#fff;padding:40px;border-radius:12px;box-shadow:0 2px 16px rgba(0,0,0,.1);text-align:center}"
                + "h2{color:#16a34a}p{color:#555}</style></head>"
                + "<body><div class='card'><h2>&#10003; Google Connected</h2>"
                + "<p><strong>" + escapeHtml(companyName) + "</strong> is now connected to Google.</p>"
                + "<p>This window will close.</p>"
                + "<p><a href='/?page=dashboard#google-connection'>Manage Google in Dashboard</a></p></div>"
                + "<script>setTimeout(function(){if(window.opener&&!window.opener.closed){window.close();}else{window.location.replace('/?page=dashboard#google-connection');}},900);</script>"
                + "</body></html>";
    }

    private String errorPage(String message) {
        return "<!DOCTYPE html><html><head><title>Connection Failed</title>"
                + "<style>body{font-family:sans-serif;display:flex;align-items:center;justify-content:center;height:100vh;margin:0;background:#fef2f2}"
                + ".card{background:#fff;padding:40px;border-radius:12px;box-shadow:0 2px 16px rgba(0,0,0,.1);text-align:center}"
                + "h2{color:#dc2626}p{color:#555}</style></head>"
                + "<body><div class='card'><h2>&#10007; Connection Failed</h2>"
                + "<p>" + escapeHtml(message) + "</p>"
                + "<p>Please try again or contact support.</p>"
                + "<p><a href='/?page=dashboard#google-connection'>Manage Google in Dashboard</a></p></div></body></html>";
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
