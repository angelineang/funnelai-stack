package com.clinicbot.controller;

import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.RagService;
import com.clinicbot.service.SocialAutoPostService;
import com.clinicbot.service.SocialAutoPosterService;
import com.clinicbot.service.ChannelConnectService;
import com.clinicbot.service.FacebookLeadSyncService;
import com.clinicbot.service.InstagramSyncService;
import com.clinicbot.service.AutomationFlowService;
import com.clinicbot.service.CommentDmService;
import com.clinicbot.service.SocialCommentService;
import com.clinicbot.service.SocialInsightsService;
import com.clinicbot.service.SubscriptionBillingService;
import com.clinicbot.service.WeekdayPlanService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/social")
public class SocialController {

    private final PortalAuthService portalAuthService;
    private final SocialAutoPosterService socialAutoPosterService;
    private final SocialCommentService socialCommentService;
    private final FacebookLeadSyncService facebookLeadSyncService;
    private final InstagramSyncService instagramSyncService;
    private final ChannelConnectService channelConnectService;
    private final SocialAutoPostService socialAutoPostService;
    private final SubscriptionBillingService subscriptionBillingService;
    private final RagService ragService;
    private final WeekdayPlanService weekdayPlanService;
    private final CommentDmService commentDmService;
    private final SocialInsightsService socialInsightsService;
    private final AutomationFlowService automationFlowService;

    public SocialController(PortalAuthService portalAuthService,
                            SocialAutoPosterService socialAutoPosterService,
                            SocialCommentService socialCommentService,
                            FacebookLeadSyncService facebookLeadSyncService,
                            InstagramSyncService instagramSyncService,
                            ChannelConnectService channelConnectService,
                            SocialAutoPostService socialAutoPostService,
                            SubscriptionBillingService subscriptionBillingService,
                            RagService ragService,
                            WeekdayPlanService weekdayPlanService,
                            CommentDmService commentDmService,
                            SocialInsightsService socialInsightsService,
                            AutomationFlowService automationFlowService) {
        this.portalAuthService = portalAuthService;
        this.socialAutoPosterService = socialAutoPosterService;
        this.socialCommentService = socialCommentService;
        this.facebookLeadSyncService = facebookLeadSyncService;
        this.instagramSyncService = instagramSyncService;
        this.channelConnectService = channelConnectService;
        this.socialAutoPostService = socialAutoPostService;
        this.subscriptionBillingService = subscriptionBillingService;
        this.ragService = ragService;
        this.weekdayPlanService = weekdayPlanService;
        this.commentDmService = commentDmService;
        this.socialInsightsService = socialInsightsService;
        this.automationFlowService = automationFlowService;
    }

    @PostMapping("/{tenantCode}/command")
    public ResponseEntity<?> command(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode,
                                     @RequestBody Map<String, String> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            if (!subscriptionBillingService.canUseBot(tenant)) {
                throw new IllegalStateException("Subscription is not active");
            }
            String text = body == null ? null : body.get("text");
            return ResponseEntity.ok(weekdayPlanService.run(tenant, text));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        }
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
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.putAll(socialAutoPosterService.listForTenant(tenant.getId()));
        Map<String, Object> firstPosts = socialAutoPosterService.postsPage(tenant.getId(), 0, 20);
        out.put("posts", firstPosts.get("posts"));
        out.put("postsTotal", firstPosts.get("total"));
        out.put("postsHasMore", firstPosts.get("hasMore"));
        out.putAll(socialCommentService.statusFor(tenant));
        out.putAll(socialAutoPostService.statusFor(tenant));
        out.putAll(instagramSyncService.statusFor(tenant));
        Map<String, Object> firstComments = socialCommentService.commentsPage(tenant, 0, 20, null);
        out.put("comments", firstComments.get("comments"));
        out.put("commentsTotal", firstComments.get("total"));
        out.put("commentsHasMore", firstComments.get("hasMore"));
        out.put("automationStats", commentDmService.statsFor(tenant, null));
        out.put("automationPendingMatched",
                Integer.valueOf(commentDmService.pendingMatched(tenant).size()));
        return out;
    }

    /** Infinite scroll: next page of posts, 20 per page. */
    @GetMapping("/{tenantCode}/posts")
    public Map<String, Object> postsPage(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @PathVariable String tenantCode,
                                         @RequestParam(value = "page", defaultValue = "0") int page,
                                         @RequestParam(value = "size", defaultValue = "20") int size) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return socialAutoPosterService.postsPage(tenant.getId(), page, size);
    }

    /** Infinite scroll: next page of comments, 20 per page, optional platform=FACEBOOK|INSTAGRAM. */
    @GetMapping("/{tenantCode}/comments")
    public Map<String, Object> commentsPage(@RequestHeader(value = "Authorization", required = false) String authorization,
                                            @PathVariable String tenantCode,
                                            @RequestParam(value = "page", defaultValue = "0") int page,
                                            @RequestParam(value = "size", defaultValue = "20") int size,
                                            @RequestParam(value = "platform", required = false) String platform) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return socialCommentService.commentsPage(tenant, page, size, platform);
    }

    /** One post's comments + replies already sent, for the post pop-out. */
    @GetMapping("/{tenantCode}/posts/{postId}/comments")
    public ResponseEntity<?> postComments(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode,
                                          @PathVariable Long postId) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            return ResponseEntity.ok(socialCommentService.commentsForPost(tenant, postId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    /** Who liked/reacted to one post, for the post pop-out (FB reactions; IG honest unavailable). */
    @GetMapping("/{tenantCode}/posts/{postId}/likers")
    public ResponseEntity<?> postLikers(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @PathVariable Long postId) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            return ResponseEntity.ok(socialCommentService.likersForPost(tenant, postId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    /** Per-post/story Meta insights for the post pop-out (cached + live refresh). */
    @GetMapping("/{tenantCode}/posts/{postId}/insights")
    public ResponseEntity<?> postInsights(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode,
                                          @PathVariable Long postId) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            return ResponseEntity.ok(socialInsightsService.postInsights(tenant, postId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PutMapping("/{tenantCode}/auto-post")
    public ResponseEntity<?> setAutoPost(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @PathVariable String tenantCode,
                                         @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            boolean enabled = false;
            if (body != null && body.get("enabled") != null) {
                Object raw = body.get("enabled");
                if (raw instanceof Boolean) {
                    enabled = ((Boolean) raw).booleanValue();
                } else {
                    enabled = Boolean.parseBoolean(String.valueOf(raw));
                }
            }
            List<Integer> days = null;
            if (body != null && body.get("days") instanceof List) {
                days = new ArrayList<Integer>();
                List<?> rawDays = (List<?>) body.get("days");
                for (int i = 0; i < rawDays.size(); i++) {
                    Object item = rawDays.get(i);
                    if (item instanceof Number) {
                        days.add(Integer.valueOf(((Number) item).intValue()));
                    } else if (item != null) {
                        try {
                            days.add(Integer.valueOf(String.valueOf(item).trim()));
                        } catch (NumberFormatException ignored) {
                            // skip
                        }
                    }
                }
            }
            Integer hour = null;
            if (body != null && body.get("hour") instanceof Number) {
                hour = Integer.valueOf(((Number) body.get("hour")).intValue());
            }
            Integer minute = null;
            if (body != null && body.get("minute") instanceof Number) {
                minute = Integer.valueOf(((Number) body.get("minute")).intValue());
            }
            String content = null;
            if (body != null && body.get("content") != null) {
                content = String.valueOf(body.get("content"));
            } else if (body != null && body.get("contentDescription") != null) {
                content = String.valueOf(body.get("contentDescription"));
            }
            // Accept "time": "HH:mm" as a convenience alongside hour/minute.
            if (body != null && body.get("time") != null) {
                String[] parts = String.valueOf(body.get("time")).trim().split(":");
                if (parts.length == 2) {
                    try {
                        hour = Integer.valueOf(Integer.parseInt(parts[0].trim()));
                        minute = Integer.valueOf(Integer.parseInt(parts[1].trim()));
                    } catch (NumberFormatException ex) {
                        throw new IllegalArgumentException("Auto-post time must be HH:mm.");
                    }
                }
            }
            return ResponseEntity.ok(socialAutoPostService.setAutoPost(tenant, enabled, days, hour, minute, content));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PostMapping("/{tenantCode}/comments/sync")
    public ResponseEntity<?> syncComments(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            String fbError = null;
            try {
                out.putAll(socialCommentService.syncComments(tenant));
            } catch (IllegalStateException ex) {
                fbError = ex.getMessage();
            }
            // Same Refresh pulls real IG media + comments when connected;
            // IG not connected is reported, never faked.
            out.putAll(instagramSyncService.statusFor(tenant));
            if (Boolean.TRUE.equals(out.get("instagramConnected"))) {
                try {
                    Map<String, Object> ig = instagramSyncService.sync(tenant);
                    out.put("instagramCommentsSeen", ig.get("commentsSeen"));
                    if (ig.get("errors") != null) {
                        out.put("instagramErrors", ig.get("errors"));
                    }
                } catch (RuntimeException ex) {
                    out.put("instagramError", ex.getMessage());
                }
            }
            try {
                out.put("automation", commentDmService.runPending(tenant, 10));
            } catch (RuntimeException ex) {
                out.put("automationError", ex.getMessage());
            }
            out.put("comments", socialCommentService.listComments(tenant, 100));
            out.putAll(socialCommentService.statusFor(tenant));
            out.putAll(instagramSyncService.statusFor(tenant));
            if (fbError != null && !Boolean.TRUE.equals(out.get("instagramConnected"))) {
                throw new IllegalStateException(fbError);
            }
            if (fbError != null) {
                out.put("facebookError", fbError);
            }
            return ResponseEntity.ok(out);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    /** Sync Facebook Messenger conversations + Page comments into CRM leads. Lead Ads gated until leads_retrieval approved. */
    @PostMapping("/{tenantCode}/facebook-leads/sync")
    public ResponseEntity<?> syncFacebookLeads(@RequestHeader(value = "Authorization", required = false) String authorization,
                                               @PathVariable String tenantCode) {
        try {
            Tenant tenant = portalAuthService.requireChannelEditor(authorization, tenantCode);
            return ResponseEntity.accepted().body(facebookLeadSyncService.startSync(tenant));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @GetMapping("/{tenantCode}/facebook-leads")
    public Map<String, Object> facebookLeads(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return facebookLeadSyncService.statusFor(tenant);
    }

    /** Sync Instagram media comments + DMs into CRM leads/inbox. */
    @PostMapping("/{tenantCode}/instagram-leads/sync")
    public ResponseEntity<?> syncInstagramLeads(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                @PathVariable String tenantCode) {
        try {
            Tenant tenant = portalAuthService.requireChannelEditor(authorization, tenantCode);
            return ResponseEntity.accepted().body(instagramSyncService.startSync(tenant));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    /** Enable Instagram from the connected Facebook Page token when Meta allows it. */
    @PostMapping("/{tenantCode}/instagram/from-facebook")
    public ResponseEntity<?> instagramFromFacebook(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                   @PathVariable String tenantCode) {
        try {
            Tenant tenant = portalAuthService.requireChannelEditor(authorization, tenantCode);
            Map<String, Object> out = new LinkedHashMap<String, Object>(
                    channelConnectService.enableInstagramFromFacebook(tenant));
            out.putAll(instagramSyncService.statusFor(tenant));
            return ResponseEntity.ok(out);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @GetMapping("/{tenantCode}/instagram-leads")
    public Map<String, Object> instagramLeads(@RequestHeader(value = "Authorization", required = false) String authorization,
                                              @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return instagramSyncService.statusFor(tenant);
    }

    @PutMapping("/{tenantCode}/auto-reply")
    public ResponseEntity<?> setAutoReply(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode,
                                          @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            boolean enabled = false;
            if (body != null && body.get("enabled") != null) {
                Object raw = body.get("enabled");
                if (raw instanceof Boolean) {
                    enabled = ((Boolean) raw).booleanValue();
                } else {
                    enabled = Boolean.parseBoolean(String.valueOf(raw));
                }
            }
            return ResponseEntity.ok(socialCommentService.setAutoReply(tenant, enabled));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        }
    }

    @PostMapping("/comments/{commentId}/reply")
    public ResponseEntity<?> replyComment(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable Long commentId,
                                          @RequestBody(required = false) Map<String, String> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
            String text = body == null ? null : body.get("text");
            return ResponseEntity.ok(socialCommentService.replyToComment(tenant, commentId, text));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        }
    }

    // --- Comment-to-DM automation (Automation tab) ---

    @GetMapping("/{tenantCode}/automation")
    public Map<String, Object> automation(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return commentDmService.overview(tenant);
    }

    @PostMapping("/{tenantCode}/automation/rules")
    public ResponseEntity<?> createAutomationRule(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                  @PathVariable String tenantCode,
                                                  @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            return ResponseEntity.ok(commentDmService.createRule(tenant, body));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PutMapping("/{tenantCode}/automation/rules/{ruleId}")
    public ResponseEntity<?> updateAutomationRule(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                  @PathVariable String tenantCode,
                                                  @PathVariable Long ruleId,
                                                  @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            return ResponseEntity.ok(commentDmService.updateRule(tenant, ruleId, body));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PutMapping("/{tenantCode}/automation/rules/{ruleId}/enabled")
    public ResponseEntity<?> setAutomationRuleEnabled(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                      @PathVariable String tenantCode,
                                                      @PathVariable Long ruleId,
                                                      @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            boolean enabled = body != null && Boolean.TRUE.equals(body.get("enabled"));
            return ResponseEntity.ok(commentDmService.setEnabled(tenant, ruleId, enabled));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @DeleteMapping("/{tenantCode}/automation/rules/{ruleId}")
    public ResponseEntity<?> deleteAutomationRule(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                  @PathVariable String tenantCode,
                                                  @PathVariable Long ruleId) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            commentDmService.deleteRule(tenant, ruleId);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("deleted", Boolean.TRUE);
            return ResponseEntity.ok(out);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    /** Run enabled rules over pending matched comments now. */
    @PostMapping("/{tenantCode}/automation/run")
    public ResponseEntity<?> runAutomation(@RequestHeader(value = "Authorization", required = false) String authorization,
                                           @PathVariable String tenantCode) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("summary", commentDmService.runPending(tenant, 50));
            out.putAll(commentDmService.overview(tenant));
            out.put("comments", socialCommentService.listComments(tenant, 100));
            return ResponseEntity.ok(out);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        }
    }

    /** Test simulator: dry-run a comment, nothing is sent. */
    @PostMapping("/{tenantCode}/automation/simulate")
    public ResponseEntity<?> simulateAutomation(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                @PathVariable String tenantCode,
                                                @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            return ResponseEntity.ok(commentDmService.simulate(tenant, body));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    // --- Chat keyword flows (same Automation tab, below Comment-to-DM) ---

    @GetMapping("/{tenantCode}/automation/flows")
    public Map<String, Object> flows(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return automationFlowService.overview(tenant);
    }

    @PostMapping("/{tenantCode}/automation/flows")
    public ResponseEntity<?> createFlow(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            return ResponseEntity.ok(automationFlowService.createFlow(tenant, body));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PutMapping("/{tenantCode}/automation/flows/{flowId}")
    public ResponseEntity<?> updateFlow(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @PathVariable Long flowId,
                                        @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            return ResponseEntity.ok(automationFlowService.updateFlow(tenant, flowId, body));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PutMapping("/{tenantCode}/automation/flows/{flowId}/enabled")
    public ResponseEntity<?> setFlowEnabled(@RequestHeader(value = "Authorization", required = false) String authorization,
                                            @PathVariable String tenantCode,
                                            @PathVariable Long flowId,
                                            @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            boolean enabled = body != null && Boolean.TRUE.equals(body.get("enabled"));
            return ResponseEntity.ok(automationFlowService.setEnabled(tenant, flowId, enabled));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @DeleteMapping("/{tenantCode}/automation/flows/{flowId}")
    public ResponseEntity<?> deleteFlow(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @PathVariable Long flowId) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            automationFlowService.deleteFlow(tenant, flowId);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("deleted", Boolean.TRUE);
            return ResponseEntity.ok(out);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    /** Test preview: sample message only, nothing is sent or saved. */
    @PostMapping("/{tenantCode}/automation/flows/simulate")
    public ResponseEntity<?> simulateFlow(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode,
                                          @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
            return ResponseEntity.ok(automationFlowService.simulate(tenant, body));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }
}
