package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.AdsManagementService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Meta Ads management. Viewing needs a company session; every write
 * (create/edit/pause/resume) is owner/admin only. Campaigns are created
 * paused and activation needs the owner-confirm flag — no auto-spend.
 */
@RestController
@RequestMapping("/api/analytics/{tenantCode}/ads")
public class AdsController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final AdsManagementService ads;

    public AdsController(PortalAuthService portalAuthService,
                         PortalAccessService portalAccessService,
                         AdsManagementService ads) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.ads = ads;
    }

    private Tenant requireOwnerAdmin(String auth, String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = portalAuthService.findSessionUser(auth);
        if (user == null || !(portalAccessService.isSuperuser(user)
                || portalAccessService.canManageUsers(user))) {
            throw new PortalForbiddenException("Only the company owner/admin can manage ads.");
        }
        return tenant;
    }

    @GetMapping
    public Map<String, Object> view(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode,
                                    @RequestParam(value = "range", required = false) String range,
                                    @RequestParam(value = "accountId", required = false) String accountId) {
        return ads.view(portalAuthService.requireTenant(auth, tenantCode), range, accountId);
    }

    @GetMapping("/{kind}/{id}/detail")
    public Map<String, Object> detail(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @PathVariable String kind, @PathVariable String id,
            @RequestParam(value = "range", required = false) String range,
            @RequestParam(value = "accountId", required = false) String accountId) {
        return ads.detail(portalAuthService.requireTenant(auth, tenantCode), kind, id, range, accountId);
    }

    @GetMapping("/targeting/search")
    public Map<String, Object> targetingSearch(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "q", required = false) String q) {
        return ads.targetingSearch(portalAuthService.requireTenant(auth, tenantCode), type, q);
    }

    @GetMapping("/posts")
    public Map<String, Object> pagePosts(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode) {
        return ads.pagePosts(portalAuthService.requireTenant(auth, tenantCode));
    }

    @GetMapping("/lead-forms")
    public Map<String, Object> leadForms(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode) {
        return ads.leadForms(portalAuthService.requireTenant(auth, tenantCode));
    }

    @PostMapping("/creative-image")
    public Map<String, Object> uploadImage(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "accountId", required = false) String accountId) throws java.io.IOException {
        return ads.uploadImage(requireOwnerAdmin(auth, tenantCode),
                file.getOriginalFilename(), file.getContentType(), file.getBytes(), accountId);
    }

    @PostMapping("/campaigns")
    public Map<String, Object> createCampaign(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        return ads.createCampaign(requireOwnerAdmin(auth, tenantCode), body);
    }

    @PostMapping("/create")
    public Map<String, Object> createFull(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        return ads.createFull(requireOwnerAdmin(auth, tenantCode), body);
    }

    @PatchMapping("/campaigns/{id}")
    public Map<String, Object> updateCampaign(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body) {
        return ads.update(requireOwnerAdmin(auth, tenantCode), "campaigns", id, body);
    }

    @PatchMapping("/adsets/{id}")
    public Map<String, Object> updateAdset(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body) {
        return ads.update(requireOwnerAdmin(auth, tenantCode), "adsets", id, body);
    }

    @PatchMapping("/ads/{id}")
    public Map<String, Object> updateAd(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body) {
        return ads.update(requireOwnerAdmin(auth, tenantCode), "ads", id, body);
    }

    @PostMapping("/{kind}/{id}/duplicate")
    public Map<String, Object> duplicate(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @PathVariable String kind, @PathVariable String id) {
        return ads.duplicate(requireOwnerAdmin(auth, tenantCode), kind, id);
    }

    @PostMapping("/{kind}/{id}/pause")
    public Map<String, Object> pause(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @PathVariable String kind, @PathVariable String id) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("status", "PAUSED");
        return ads.update(requireOwnerAdmin(auth, tenantCode), kind, id, body);
    }

    @PostMapping("/{kind}/{id}/resume")
    public Map<String, Object> resume(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @PathVariable String kind, @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        if (body != null) payload.putAll(body);
        payload.put("status", "ACTIVE");
        // confirmed flag must come from the owner confirm modal; service enforces it.
        return ads.update(requireOwnerAdmin(auth, tenantCode), kind, id, payload);
    }
}
