package com.clinicbot.controller;

import com.clinicbot.domain.ExpertProfile;
import com.clinicbot.domain.MarketplaceJob;
import com.clinicbot.domain.MarketplaceMessage;
import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.MarketplaceService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.util.HashMap;
import java.util.Map;

/**
 * Human Marketplace API.
 * - Public: approved-expert listing + expert signup/login/verify (/expert portal).
 * - Expert: Bearer expert token (separate from tenant portal sessions).
 * - Tenant: existing portal session; browse/hire/quote-accept/pay/review.
 * - Admin: platform superuser only; approval queue, commission, payouts.
 * Only APPROVED + email-verified experts are ever listed. No sample people.
 */
@RestController
@RequestMapping("/api/marketplace")
public class MarketplaceController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final MarketplaceService marketplaceService;

    public MarketplaceController(PortalAuthService portalAuthService,
                                 PortalAccessService portalAccessService,
                                 MarketplaceService marketplaceService) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.marketplaceService = marketplaceService;
    }

    // ---------- public ----------

    @GetMapping("/public/config")
    public Map<String, Object> publicConfig() {
        return marketplaceService.config();
    }

    @PostMapping("/expert/signup")
    public ResponseEntity<?> signup(@RequestBody Map<String, Object> body) {
        return wrap(() -> marketplaceService.signup(body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/expert/login")
    public ResponseEntity<?> expertLogin(@RequestBody Map<String, Object> body) {
        return wrap(() -> marketplaceService.expertLogin(
                body == null ? null : str(body.get("email")),
                body == null ? null : str(body.get("password"))));
    }

    @PostMapping("/expert/verify")
    public ResponseEntity<?> verify(@RequestBody Map<String, Object> body) {
        return wrap(() -> marketplaceService.verifyEmail(body == null ? null : str(body.get("token"))));
    }

    @PostMapping("/stripe-webhook")
    public ResponseEntity<?> stripeWebhook(@RequestBody String payload,
                                           @RequestHeader(value = "Stripe-Signature", required = false) String signature) {
        return wrap(() -> marketplaceService.stripeWebhook(payload, signature));
    }

    // ---------- expert (own token) ----------

    @GetMapping("/expert/me")
    public ResponseEntity<?> expertMe(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return wrap(() -> marketplaceService.expertSelfView(marketplaceService.requireExpert(authorization)));
    }

    @PutMapping("/expert/me")
    public ResponseEntity<?> updateMe(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @RequestBody Map<String, Object> body) {
        return wrap(() -> marketplaceService.updateProfile(
                marketplaceService.requireExpert(authorization),
                body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/expert/me/resume")
    public ResponseEntity<?> uploadResume(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @RequestParam("file") MultipartFile file) {
        return wrap(() -> {
            try {
                return marketplaceService.uploadResume(marketplaceService.requireExpert(authorization),
                        file.getOriginalFilename(), file.getContentType(), file.getBytes());
            } catch (java.io.IOException e) {
                throw new IllegalArgumentException("That resume could not be read.");
            }
        });
    }

    @DeleteMapping("/expert/me/resume")
    public ResponseEntity<?> removeResume(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return wrap(() -> marketplaceService.removeResume(marketplaceService.requireExpert(authorization)));
    }

    @GetMapping("/expert/me/resume")
    public ResponseEntity<byte[]> myResume(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return resumeResponse(marketplaceService.resumeFor(marketplaceService.requireExpert(authorization)));
    }

    @GetMapping("/{tenantCode}/experts/{id}/resume")
    public ResponseEntity<byte[]> tenantResume(@RequestHeader(value = "Authorization", required = false) String authorization,
                                               @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireMarketplaceAdmin(authorization, tenantCode);
        return resumeResponse(marketplaceService.tenantResume(tenant, id));
    }

    @GetMapping("/admin/experts/{id}/resume")
    public ResponseEntity<byte[]> adminResume(@RequestHeader(value = "Authorization", required = false) String authorization,
                                              @PathVariable Long id) {
        requireSuperuser(authorization);
        return resumeResponse(marketplaceService.adminResume(id));
    }

    private ResponseEntity<byte[]> resumeResponse(MarketplaceService.ResumeFile file) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename.replace("\"", "") + "\"")
                .contentType(MediaType.parseMediaType(file.contentType))
                .body(file.bytes);
    }

    @PostMapping("/expert/logout")
    public Map<String, Object> expertLogout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        marketplaceService.expertLogout(authorization);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        return out;
    }

    @PostMapping("/expert/resend-verification")
    public ResponseEntity<?> resendVerification(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return wrap(() -> marketplaceService.resendVerification(marketplaceService.requireExpert(authorization)));
    }

    @GetMapping("/expert/dashboard")
    public ResponseEntity<?> expertDashboard(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return wrap(() -> marketplaceService.expertDashboard(marketplaceService.requireExpert(authorization)));
    }

    @GetMapping("/expert/jobs")
    public ResponseEntity<?> expertJobs(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return wrap(() -> marketplaceService.expertJobs(marketplaceService.requireExpert(authorization)));
    }

    @GetMapping("/expert/jobs/{id}")
    public ResponseEntity<?> expertJob(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable Long id) {
        return wrap(() -> marketplaceService.expertJobDetail(marketplaceService.requireExpert(authorization), id));
    }

    @PostMapping("/expert/jobs/{id}/quote")
    public ResponseEntity<?> quote(@RequestHeader(value = "Authorization", required = false) String authorization,
                                   @PathVariable Long id,
                                   @RequestBody Map<String, Object> body) {
        return wrap(() -> marketplaceService.quote(marketplaceService.requireExpert(authorization), id,
                body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/expert/jobs/{id}/decline")
    public ResponseEntity<?> decline(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable Long id,
                                     @RequestBody(required = false) Map<String, Object> body) {
        return wrap(() -> marketplaceService.decline(marketplaceService.requireExpert(authorization), id,
                body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/expert/jobs/{id}/deliver")
    public ResponseEntity<?> deliver(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable Long id,
                                     @RequestBody Map<String, Object> body) {
        return wrap(() -> marketplaceService.deliver(marketplaceService.requireExpert(authorization), id,
                body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/expert/jobs/{id}/message")
    public ResponseEntity<?> expertMessage(@RequestHeader(value = "Authorization", required = false) String authorization,
                                           @PathVariable Long id,
                                           @RequestBody Map<String, Object> body) {
        return wrap(() -> {
            ExpertProfile expert = marketplaceService.requireExpert(authorization);
            MarketplaceJob job = marketplaceService.expertJob(expert, id);
            return marketplaceService.postMessage(MarketplaceMessage.EXPERT,
                    expert.getDisplayName(), job,
                    body == null ? new HashMap<String, Object>() : body);
        });
    }

    // ---------- tenant ----------

    @GetMapping("/{tenantCode}")
    public Map<String, Object> browse(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode,
                                      @RequestParam(required = false) String q,
                                      @RequestParam(required = false) String category,
                                      @RequestParam(required = false) String language,
                                      @RequestParam(required = false) Long maxHourlySen,
                                      @RequestParam(required = false) Boolean availableOnly,
                                      @RequestParam(required = false) String sort,
                                      @RequestParam(required = false) String location) {
        portalAuthService.requireMarketplaceAdmin(authorization, tenantCode);
        return marketplaceService.browse(q, category, language, maxHourlySen,
                Boolean.TRUE.equals(availableOnly), sort, location);
    }

    @GetMapping("/{tenantCode}/experts/{id}")
    public ResponseEntity<?> tenantExpertDetail(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id) {
        portalAuthService.requireMarketplaceAdmin(authorization, tenantCode);
        return wrap(() -> marketplaceService.expertDetail(id));
    }

    @PostMapping("/hire")
    public ResponseEntity<?> hire(@RequestHeader(value = "Authorization", required = false) String authorization,
                                  @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireMarketplaceAdmin(authorization,
                body == null ? null : str(body.get("tenantCode")));
        return wrap(() -> marketplaceService.hire(tenant, portalAuthService.actorLabel(authorization),
                body == null ? new HashMap<String, Object>() : body));
    }

    @GetMapping("/{tenantCode}/jobs")
    public Map<String, Object> tenantJobs(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireMarketplaceAdmin(authorization, tenantCode);
        return marketplaceService.tenantJobs(tenant);
    }

    @GetMapping("/{tenantCode}/jobs/{id}")
    public ResponseEntity<?> tenantJob(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireMarketplaceAdmin(authorization, tenantCode);
        return wrap(() -> marketplaceService.tenantJobDetail(tenant,
                portalAuthService.actorLabel(authorization), id));
    }

    @PostMapping("/jobs/{id}/accept")
    public ResponseEntity<?> accept(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable Long id,
                                    @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = tenantOf(authorization, body);
        return wrap(() -> marketplaceService.acceptQuote(tenant,
                portalAuthService.actorLabel(authorization), id));
    }

    @PostMapping("/jobs/{id}/cancel")
    public ResponseEntity<?> cancel(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable Long id,
                                    @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = tenantOf(authorization, body);
        return wrap(() -> marketplaceService.cancel(tenant,
                portalAuthService.actorLabel(authorization), id,
                body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/jobs/{id}/confirm")
    public ResponseEntity<?> confirm(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable Long id,
                                     @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = tenantOf(authorization, body);
        return wrap(() -> marketplaceService.confirmDelivery(tenant,
                portalAuthService.actorLabel(authorization), id));
    }

    @PostMapping("/jobs/{id}/dispute")
    public ResponseEntity<?> dispute(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable Long id,
                                     @RequestBody Map<String, Object> body) {
        Tenant tenant = tenantOf(authorization, body);
        return wrap(() -> marketplaceService.dispute(tenant,
                portalAuthService.actorLabel(authorization), id,
                body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/jobs/{id}/review")
    public ResponseEntity<?> review(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable Long id,
                                    @RequestBody Map<String, Object> body) {
        Tenant tenant = tenantOf(authorization, body);
        return wrap(() -> marketplaceService.review(tenant,
                portalAuthService.actorLabel(authorization), id,
                body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/jobs/{id}/message")
    public ResponseEntity<?> tenantMessage(@RequestHeader(value = "Authorization", required = false) String authorization,
                                           @PathVariable Long id,
                                           @RequestBody Map<String, Object> body) {
        Tenant tenant = tenantOf(authorization, body);
        return wrap(() -> {
            MarketplaceJob job = marketplaceService.tenantJob(tenant, id);
            return marketplaceService.postMessage(MarketplaceMessage.TENANT,
                    tenant.getName() == null ? tenant.getCode() : tenant.getName(), job,
                    body == null ? new HashMap<String, Object>() : body);
        });
    }

    @PostMapping("/jobs/{id}/pay")
    public ResponseEntity<?> pay(@RequestHeader(value = "Authorization", required = false) String authorization,
                                 @PathVariable Long id,
                                 @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = tenantOf(authorization, body);
        return wrap(() -> marketplaceService.pay(tenant,
                portalAuthService.actorLabel(authorization), id,
                body == null ? null : str(body.get("kind"))));
    }

    @PostMapping("/confirm-payment")
    public ResponseEntity<?> confirmPayment(@RequestHeader(value = "Authorization", required = false) String authorization,
                                            @RequestBody Map<String, Object> body) {
        Tenant tenant = tenantOf(authorization, body);
        return wrap(() -> marketplaceService.confirmPayment(tenant,
                portalAuthService.actorLabel(authorization),
                body == null ? null : str(body.get("sessionId"))));
    }

    // ---------- admin (superuser) ----------

    @GetMapping("/admin/overview")
    public Map<String, Object> adminOverview(@RequestHeader(value = "Authorization", required = false) String authorization) {
        requireSuperuser(authorization);
        return marketplaceService.adminOverview();
    }

    @PutMapping("/admin/config")
    public ResponseEntity<?> saveConfig(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @RequestBody Map<String, Object> body) {
        String actor = requireSuperuser(authorization);
        return wrap(() -> marketplaceService.saveConfig(actor,
                body == null ? null : intOrNull(body.get("commissionPercent")),
                body == null ? null : intOrNull(body.get("depositPercent"))));
    }

    @PostMapping("/admin/experts/{id}/reveal-payout")
    public ResponseEntity<?> revealPayout(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable Long id) {
        String actor = requireSuperuser(authorization);
        return wrap(() -> marketplaceService.adminRevealPayout(actor, id));
    }

    @PostMapping("/admin/experts/{id}/{action}")
    public ResponseEntity<?> expertDecision(@RequestHeader(value = "Authorization", required = false) String authorization,
                                            @PathVariable Long id, @PathVariable String action,
                                            @RequestBody(required = false) Map<String, Object> body) {
        String actor = requireSuperuser(authorization);
        return wrap(() -> marketplaceService.adminExpertDecision(actor, id, action,
                body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/admin/jobs/{id}/payout")
    public ResponseEntity<?> markPayout(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable Long id,
                                        @RequestBody Map<String, Object> body) {
        String actor = requireSuperuser(authorization);
        return wrap(() -> marketplaceService.adminMarkPayout(actor, id,
                body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/admin/jobs/{id}/resolve-dispute")
    public ResponseEntity<?> resolveDispute(@RequestHeader(value = "Authorization", required = false) String authorization,
                                            @PathVariable Long id,
                                            @RequestBody Map<String, Object> body) {
        String actor = requireSuperuser(authorization);
        return wrap(() -> marketplaceService.adminResolveDispute(actor, id,
                body == null ? new HashMap<String, Object>() : body));
    }

    @PostMapping("/admin/reviews/{id}/visibility")
    public ResponseEntity<?> reviewVisibility(@RequestHeader(value = "Authorization", required = false) String authorization,
                                              @PathVariable Long id,
                                              @RequestBody(required = false) Map<String, Object> body) {
        String actor = requireSuperuser(authorization);
        boolean visible = body != null && Boolean.TRUE.equals(body.get("visible"));
        return wrap(() -> marketplaceService.adminHideReview(actor, id, visible));
    }

    // ---------- helpers ----------

    private Tenant tenantOf(String authorization, Map<String, Object> body) {
        return portalAuthService.requireMarketplaceAdmin(authorization,
                body == null ? null : str(body.get("tenantCode")));
    }

    private String requireSuperuser(String authorization) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        if (!portalAccessService.isSuperuser(actor)) {
            throw new PortalForbiddenException("Only the platform superuser can manage the marketplace.");
        }
        return portalAuthService.actorLabel(authorization);
    }

    private interface Call {
        Map<String, Object> run();
    }

    private ResponseEntity<?> wrap(Call call) {
        try {
            return ResponseEntity.ok(call.run());
        } catch (PortalForbiddenException ex) {
            return error(HttpStatus.FORBIDDEN, ex.getMessage());
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        }
    }

    private ResponseEntity<?> error(HttpStatus status, String message) {
        Map<String, Object> err = new HashMap<String, Object>();
        err.put("message", message == null ? status.getReasonPhrase() : message);
        return ResponseEntity.status(status).body(err);
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Integer intOrNull(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return Integer.valueOf(((Number) value).intValue());
        try {
            return Integer.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
