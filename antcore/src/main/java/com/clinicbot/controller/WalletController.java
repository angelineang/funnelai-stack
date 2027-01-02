package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.WalletConfigService;
import com.clinicbot.service.WalletPassService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Apple / Google Wallet stamp cards.
 * Portal (staff auth): status+setup, customer links, QR/manual scan redeem.
 * Public (signed token): landing data, .pkpass download, Google save link.
 * Apple PassKit web service: device registration + pass updates under
 * /api/wallet/apple/v1/... (webServiceURL in the pass points at /api/wallet/apple).
 * Unconfigured platforms answer 503 with the missing env names — no fake pass.
 */
@RestController
@RequestMapping("/api/wallet")
public class WalletController {

    private static final Logger log = LoggerFactory.getLogger(WalletController.class);

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final WalletPassService wallet;
    private final WalletConfigService walletConfig;

    public WalletController(PortalAuthService portalAuthService,
                            PortalAccessService portalAccessService,
                            WalletPassService wallet,
                            WalletConfigService walletConfig) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.wallet = wallet;
        this.walletConfig = walletConfig;
    }

    // ---------- admin setup (platform superuser only) ----------

    private String requireWalletAdmin(String authorization) {
        // Wallet issuer config is platform-global, so company owner/admin
        // (e.g. Raine Lim) and staff are rejected with 403; only the
        // platform superuser (angelineang/darryllim) may view or change it.
        // The Billing page shows the panel on the same gate.
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        if (!portalAccessService.isSuperuser(actor)) {
            throw new PortalForbiddenException("Only the platform superuser can manage Wallet setup.");
        }
        return portalAuthService.actorLabel(authorization);
    }

    /** Field set/source status + steps. Secret values are never returned. */
    @GetMapping("/admin/config")
    public Map<String, Object> adminConfig(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireWalletAdmin(authorization);
        return walletConfig.status();
    }

    @org.springframework.web.bind.annotation.PutMapping("/admin/config")
    public ResponseEntity<?> saveAdminConfig(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body) {
        String actor = requireWalletAdmin(authorization);
        try {
            return ResponseEntity.ok(walletConfig.save(actor, body));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        }
    }

    /** Platform-scoped test: ?platform=google checks Google only, apple checks Apple only. */
    @PostMapping("/admin/test")
    public ResponseEntity<?> adminTest(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(value = "platform", required = false) String platform) {
        String actor = requireWalletAdmin(authorization);
        try {
            return ResponseEntity.ok(walletConfig.test(actor, platform));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    private ResponseEntity<?> error(HttpStatus status, String message) {
        Map<String, Object> err = new LinkedHashMap<String, Object>();
        err.put("message", message == null ? status.getReasonPhrase() : message);
        return ResponseEntity.status(status).body(err);
    }

    // ---------- portal ----------

    @GetMapping("/{tenantCode}/status")
    public Map<String, Object> status(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode) {
        portalAuthService.requireTenant(authorization, tenantCode);
        return wallet.status();
    }

    /** Company Wallet tab: KPI + Apple/Google status + toggles/design. Company owner/admin only;
     *  platform Wallet setup (certs/issuer) stays superuser-only above. */
    @GetMapping("/{tenantCode}/overview")
    public Map<String, Object> overview(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        requireCompanyAdmin(authorization);
        Map<String, Object> out = wallet.overview(tenant);
        out.put("canManage", Boolean.TRUE);
        return out;
    }

    @org.springframework.web.bind.annotation.PutMapping("/{tenantCode}/settings")
    public ResponseEntity<?> saveSettings(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode,
                                          @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        requireCompanyAdmin(authorization);
        try {
            Map<String, Object> out = wallet.saveSettings(tenant, body);
            out.put("canManage", Boolean.TRUE);
            return ResponseEntity.ok(out);
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    private void requireCompanyAdmin(String authorization) {
        PortalUser actor = portalAuthService.findSessionUser(authorization);
        if (actor == null || !portalAccessService.canManageUsers(actor)) {
            throw new PortalForbiddenException("Only the company owner or admin can manage Wallet.");
        }
    }

    @PostMapping("/{tenantCode}/links")
    public Map<String, Object> links(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode,
                                     @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return wallet.links(tenant, text(body, "waUser"), text(body, "programId"));
    }

    @PostMapping("/{tenantCode}/scan")
    public Map<String, Object> scan(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode,
                                    @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return wallet.scanPreview(tenant, text(body, "code"));
    }

    @PostMapping("/{tenantCode}/scan/action")
    public Map<String, Object> scanAction(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode,
                                          @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        boolean notify = body == null || body.get("notify") == null
                || Boolean.parseBoolean(String.valueOf(body.get("notify")));
        return wallet.scanAction(tenant, text(body, "code"), text(body, "action"), notify);
    }

    // ---------- public signed-token endpoints ----------

    @GetMapping("/add/{token}")
    public Map<String, Object> landing(@PathVariable String token) {
        return wallet.landing(token);
    }

    @GetMapping("/add/{token}/apple.pkpass")
    public ResponseEntity<?> applePass(@PathVariable String token) {
        try {
            return pkpass(wallet.applePass(token));
        } catch (WalletPassService.NotConfigured ex) {
            return notConfigured(ex);
        }
    }

    @GetMapping("/add/{token}/google")
    public ResponseEntity<?> google(@PathVariable String token,
                                    @RequestParam(value = "redirect", required = false) String redirect) {
        try {
            String url = wallet.googleSaveUrl(token);
            if ("1".equals(redirect) || "true".equalsIgnoreCase(String.valueOf(redirect))) {
                return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(url)).build();
            }
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("url", url);
            return ResponseEntity.ok(out);
        } catch (WalletPassService.NotConfigured ex) {
            return notConfigured(ex);
        } catch (IllegalStateException ex) {
            // Admin diagnostic in logs only; customer gets plain wording.
            log.warn("Google Wallet save failed: {}", ex.getMessage());
            return error(HttpStatus.SERVICE_UNAVAILABLE,
                    "Google Wallet is temporarily unavailable. Your stamp card and manual code still work — show the code to staff, or try again later.");
        }
    }

    // ---------- Apple PassKit web service ----------

    @PostMapping("/apple/v1/devices/{deviceId}/registrations/{passTypeId}/{serial}")
    public ResponseEntity<Map<String, Object>> register(
            @PathVariable String deviceId, @PathVariable String passTypeId,
            @PathVariable String serial,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody(required = false) Map<String, Object> body) {
        boolean created = wallet.registerDevice(deviceId, passTypeId, serial,
                authorization, text(body, "pushToken"));
        return new ResponseEntity<Map<String, Object>>(
                new LinkedHashMap<String, Object>(),
                created ? HttpStatus.CREATED : HttpStatus.OK);
    }

    @DeleteMapping("/apple/v1/devices/{deviceId}/registrations/{passTypeId}/{serial}")
    public ResponseEntity<Map<String, Object>> unregister(
            @PathVariable String deviceId, @PathVariable String passTypeId,
            @PathVariable String serial,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        wallet.unregisterDevice(deviceId, serial, authorization);
        return ResponseEntity.ok(new LinkedHashMap<String, Object>());
    }

    @GetMapping("/apple/v1/devices/{deviceId}/registrations/{passTypeId}")
    public ResponseEntity<Map<String, Object>> registrations(
            @PathVariable String deviceId, @PathVariable String passTypeId,
            @RequestParam(value = "passesUpdatedSince", required = false) String since) {
        Map<String, Object> out = wallet.registrationsSince(deviceId, passTypeId, since);
        if (out == null) {
            return new ResponseEntity<Map<String, Object>>(HttpStatus.NO_CONTENT);
        }
        return ResponseEntity.ok(out);
    }

    @GetMapping("/apple/v1/passes/{passTypeId}/{serial}")
    public ResponseEntity<?> latestPass(@PathVariable String passTypeId,
                                        @PathVariable String serial,
                                        @RequestHeader(value = "Authorization", required = false) String authorization) {
        try {
            return pkpass(wallet.latestApplePass(serial, authorization));
        } catch (WalletPassService.NotConfigured ex) {
            return notConfigured(ex);
        }
    }

    @PostMapping("/apple/v1/log")
    public ResponseEntity<Map<String, Object>> log(@RequestBody(required = false) Map<String, Object> body) {
        log.info("Apple Wallet device log: {}", body == null ? "" : String.valueOf(body.get("logs")));
        return ResponseEntity.ok(new LinkedHashMap<String, Object>());
    }

    // ---------- helpers ----------

    private ResponseEntity<byte[]> pkpass(WalletPassService.ApplePass pass) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("application/vnd.apple.pkpass"));
        headers.setContentDispositionFormData("attachment", "stamp-card.pkpass");
        if (pass.updatedAt != null) {
            headers.set(HttpHeaders.LAST_MODIFIED, DateTimeFormatter.RFC_1123_DATE_TIME
                    .format(pass.updatedAt.atZone(ZoneOffset.UTC)));
        }
        return new ResponseEntity<byte[]>(pass.bytes, headers, HttpStatus.OK);
    }

    private ResponseEntity<Map<String, Object>> notConfigured(WalletPassService.NotConfigured ex) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("configured", Boolean.FALSE);
        out.put("platform", ex.platform);
        out.put("missing", ex.missing);
        out.put("message", ex.getMessage());
        out.put("status", wallet.status());
        return new ResponseEntity<Map<String, Object>>(out, HttpStatus.SERVICE_UNAVAILABLE);
    }

    private static String text(Map<String, Object> body, String key) {
        Object value = body == null ? null : body.get(key);
        return value == null ? "" : String.valueOf(value);
    }
}
