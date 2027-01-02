package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.ImageGenerationService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI image studio (Gemini default, Social + ads). Viewing needs a
 * company session; generating/approving/discarding is owner/admin only.
 * Approving an image never publishes or spends — attaching it to a post
 * or a paused ad is a separate owner action.
 */
@RestController
@RequestMapping("/api/images")
public class ImageStudioController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final ImageGenerationService images;

    public ImageStudioController(PortalAuthService portalAuthService,
                                 PortalAccessService portalAccessService,
                                 ImageGenerationService images) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.images = images;
    }

    private Tenant requireOwnerAdmin(String auth, String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = portalAuthService.findSessionUser(auth);
        if (user == null || !(portalAccessService.isSuperuser(user)
                || portalAccessService.canManageUsers(user))) {
            throw new PortalForbiddenException("Only the company owner/admin can use the AI image studio.");
        }
        return tenant;
    }

    @GetMapping("/{tenantCode}/status")
    public Map<String, Object> status(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>(images.status(tenant));
        out.put("history", images.history(tenant));
        return out;
    }

    @PostMapping("/{tenantCode}/generate")
    public ResponseEntity<?> generate(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode,
                                      @RequestBody Map<String, String> body) {
        try {
            Tenant tenant = requireOwnerAdmin(auth, tenantCode);
            Map<String, String> b = body == null ? new LinkedHashMap<String, String>() : body;
            return ResponseEntity.ok(images.generate(tenant, b.get("surface"), b.get("operation"),
                    b.get("prompt"), b.get("size"), b.get("sourceUrl")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PostMapping("/{tenantCode}/{id}/approve")
    public ResponseEntity<?> approve(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @PathVariable String tenantCode, @PathVariable Long id) {
        try {
            return ResponseEntity.ok(images.approve(requireOwnerAdmin(auth, tenantCode), id));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PostMapping("/{tenantCode}/{id}/discard")
    public ResponseEntity<?> discard(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @PathVariable String tenantCode, @PathVariable Long id) {
        try {
            return ResponseEntity.ok(images.discard(requireOwnerAdmin(auth, tenantCode), id));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    /** Preview/approved image by unguessable token (Meta fetch after approve). */
    @GetMapping("/public/{token}")
    public ResponseEntity<byte[]> publicImage(@PathVariable String token) {
        byte[] bytes = images.publicBytes(token);
        if (bytes == null) return ResponseEntity.notFound().build();
        MediaType type = MediaType.IMAGE_JPEG;
        if (bytes.length > 4 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P') type = MediaType.IMAGE_PNG;
        else if (bytes.length > 12 && bytes[0] == 'R' && bytes[8] == 'W') type = MediaType.parseMediaType("image/webp");
        return ResponseEntity.ok().contentType(type).body(bytes);
    }

    private Map<String, Object> error(String message) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("error", message);
        out.put("message", message);
        return out;
    }
}
