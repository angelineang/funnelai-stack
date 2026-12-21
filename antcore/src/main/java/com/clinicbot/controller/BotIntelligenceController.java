package com.clinicbot.controller;

import com.clinicbot.domain.KnowledgeSuggestion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.BotEvalService;
import com.clinicbot.service.CorrectionLearningService;
import com.clinicbot.service.CustomerMemoryService;
import com.clinicbot.service.LearningDigestService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Owner-facing bot-intelligence endpoints: review what the bot learned from
 * human corrections/unanswered questions, approve it into knowledge, inspect
 * a customer's remembered context, and run the eval set for this tenant.
 * All endpoints require portal auth for the named tenant.
 */
@RestController
@RequestMapping("/api/bot")
public class BotIntelligenceController {

    private final PortalAuthService portalAuthService;
    private final CorrectionLearningService correctionLearningService;
    private final CustomerMemoryService customerMemoryService;
    private final BotEvalService botEvalService;
    private final LearningDigestService learningDigestService;

    public BotIntelligenceController(PortalAuthService portalAuthService,
                                     CorrectionLearningService correctionLearningService,
                                     CustomerMemoryService customerMemoryService,
                                     BotEvalService botEvalService,
                                     LearningDigestService learningDigestService) {
        this.portalAuthService = portalAuthService;
        this.correctionLearningService = correctionLearningService;
        this.customerMemoryService = customerMemoryService;
        this.botEvalService = botEvalService;
        this.learningDigestService = learningDigestService;
    }

    /** Pending knowledge suggestions + unanswered clusters, most-asked first. */
    @GetMapping("/{tenantCode}/suggestions")
    public Map<String, Object> suggestions(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<Map<String, Object>> queue = correctionLearningService.reviewQueue(tenant);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("count", queue.size());
        out.put("suggestions", queue);
        return out;
    }

    /** Approve a suggestion into knowledge. Body may carry an edited {@code answer}. */
    @PostMapping("/{tenantCode}/suggestions/{id}/approve")
    public Map<String, Object> approve(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String answer = body == null ? null : body.get("answer");
        KnowledgeSuggestion s = correctionLearningService.approve(tenant, id, answer);
        return view(s);
    }

    @PostMapping("/{tenantCode}/suggestions/{id}/reject")
    public Map<String, Object> reject(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return view(correctionLearningService.reject(tenant, id));
    }

    /**
     * Daily learning digest (09:00 Asia/Kuala_Lumpur snapshot, portal only).
     * Before the 9am run, today's digest is computed live.
     */
    @GetMapping("/{tenantCode}/learning-digest")
    public Map<String, Object> learningDigest(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return learningDigestService.digestFor(tenant);
    }

    /** Approve a legacy unanswered question with the owner's answer. */
    @PostMapping("/{tenantCode}/suggestions/approve-unanswered")
    public Map<String, Object> approveUnanswered(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String question = body == null ? null : body.get("question");
        String answer = body == null ? null : body.get("answer");
        return view(correctionLearningService.approveUnanswered(tenant, question, answer));
    }

    /** Reject a legacy unanswered question. */
    @PostMapping("/{tenantCode}/suggestions/reject-unanswered")
    public Map<String, Object> rejectUnanswered(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String question = body == null ? null : body.get("question");
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("rejected", correctionLearningService.rejectUnanswered(tenant, question));
        return out;
    }

    /** What the bot remembers about one customer of this tenant. */
    @GetMapping("/{tenantCode}/memory")
    public Map<String, Object> memory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @RequestParam String waUser) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("waUser", waUser);
        out.put("context", customerMemoryService.contextFor(tenant, waUser));
        return out;
    }

    /**
     * Run the eval set for this tenant's industry template.
     * Body: {@code {"maxCases": 9}} (optional; each case costs model tokens).
     */
    @PostMapping("/{tenantCode}/eval/run")
    public Map<String, Object> runEval(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        int maxCases = 0;
        if (body != null && body.get("maxCases") instanceof Number) {
            maxCases = ((Number) body.get("maxCases")).intValue();
        }
        return botEvalService.run(tenant, maxCases);
    }

    private static Map<String, Object> view(KnowledgeSuggestion s) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", s.getId());
        out.put("question", s.getQuestion());
        out.put("suggestedAnswer", s.getSuggestedAnswer());
        out.put("source", s.getSource());
        out.put("status", s.getStatus());
        out.put("hitCount", s.getHitCount());
        return out;
    }
}
