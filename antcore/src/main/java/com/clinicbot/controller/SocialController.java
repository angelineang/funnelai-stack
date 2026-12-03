package com.clinicbot.controller;

import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.RagService;
import com.clinicbot.service.SocialAutoPosterService;
import com.clinicbot.service.SubscriptionBillingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/social")
public class SocialController {

    private final PortalAuthService portalAuthService;
    private final SocialAutoPosterService socialAutoPosterService;
    private final SubscriptionBillingService subscriptionBillingService;
    private final RagService ragService;

    public SocialController(PortalAuthService portalAuthService,
                            SocialAutoPosterService socialAutoPosterService,
                            SubscriptionBillingService subscriptionBillingService,
                            RagService ragService) {
        this.portalAuthService = portalAuthService;
        this.socialAutoPosterService = socialAutoPosterService;
        this.subscriptionBillingService = subscriptionBillingService;
        this.ragService = ragService;
    }

    @PostMapping("/schedule")
    public ResponseEntity<?> schedule(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @RequestBody Map<String, String> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
            if (!subscriptionBillingService.canUseBot(tenant)) {
                throw new IllegalStateException("Subscription is not active");
            }
            String platformName = body.get("platform") == null ? "FACEBOOK" : body.get("platform");
            SocialPlatform platform = SocialPlatform.valueOf(platformName);
            String rawWhen = body.get("scheduledAt");
            Instant when = rawWhen == null || rawWhen.trim().isEmpty() ? Instant.now() : Instant.parse(rawWhen.trim());
            return ResponseEntity.ok(socialAutoPosterService.schedule(
                    tenant,
                    platform,
                    body.get("locale"),
                    body.get("caption"),
                    body.get("mediaUrl"),
                    when,
                    body.get("campaign")
            ));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        } catch (DateTimeParseException ex) {
            return ResponseEntity.badRequest().body(error("Schedule time is not valid."));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        }
    }

    private static Map<String, Object> error(String message) {
        Map<String, Object> err = new HashMap<String, Object>();
        err.put("message", message);
        return err;
    }

    @PostMapping("/{postId}/publish")
    public SocialPost publish(@RequestHeader(value = "Authorization", required = false) String authorization,
                              @PathVariable Long postId) {
        Tenant tenant = portalAuthService.requireSession(authorization);
        return socialAutoPosterService.publishNow(tenant, postId);
    }

    @PostMapping("/reply")
    public Map<String, Object> reply(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
        RagService.AskResult result = ragService.ask(tenant, "social-reply", body.get("text"));
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("answer", result.getAnswer());
        out.put("emotion", result.getEmotion());
        out.put("platform", body.get("platform"));
        return out;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return socialAutoPosterService.listForTenant(tenant.getId());
    }
}
