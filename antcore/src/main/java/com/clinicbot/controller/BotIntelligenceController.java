package com.clinicbot.controller;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.KnowledgeSuggestion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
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
    private final ChatLogRepository chatLogRepository;

    public BotIntelligenceController(PortalAuthService portalAuthService,
                                     CorrectionLearningService correctionLearningService,
                                     CustomerMemoryService customerMemoryService,
                                     BotEvalService botEvalService,
                                     LearningDigestService learningDigestService,
                                     ChatLogRepository chatLogRepository) {
        this.portalAuthService = portalAuthService;
        this.correctionLearningService = correctionLearningService;
        this.customerMemoryService = customerMemoryService;
        this.botEvalService = botEvalService;
        this.learningDigestService = learningDigestService;
        this.chatLogRepository = chatLogRepository;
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

    /** Stored eval runs for this tenant, newest first. */
    @GetMapping("/{tenantCode}/eval/history")
    public Map<String, Object> evalHistory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestParam(required = false, defaultValue = "10") int limit) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("runs", botEvalService.history(tenant, limit));
        return out;
    }

    /**
     * Staff-only "Why this answer" trace for one bot message: evidence chunks
     * with scores, model/route, knowledge version and context budget.
     * Tenant-scoped: another tenant's message id finds nothing. Old messages
     * (before Stage C) and replies that never retrieved return hasTrace=false
     * with an honest reason instead of a fabricated trace. Customers never
     * see this; it is not part of any customer-facing payload.
     */
    @GetMapping("/{tenantCode}/trace/{chatLogId}")
    public Map<String, Object> trace(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long chatLogId) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        ChatLog row = chatLogRepository.findByIdAndTenantId(chatLogId, tenant.getId()).orElse(null);
        if (row == null) {
            throw new IllegalArgumentException("Message not found");
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("chatLogId", row.getId());
        out.put("outcome", row.getOutcome());
        out.put("model", row.getReplyModel());
        out.put("route", row.getRouteStage());
        out.put("contextBudget", row.getContextBudget());
        String stored = row.getRetrievalTrace();
        if (stored == null || stored.trim().isEmpty()) {
            out.put("hasTrace", Boolean.FALSE);
            out.put("reason", "No retrieval trace was recorded for this message. "
                    + "Traces are recorded for new bot replies; older messages, staff replies "
                    + "and fixed/template answers have none.");
            out.put("trace", null);
            return out;
        }
        try {
            Map<String, Object> trace = new ObjectMapper().readValue(stored,
                    new TypeReference<Map<String, Object>>() { });
            out.put("hasTrace", Boolean.TRUE);
            out.put("reason", "");
            out.put("trace", trace);
        } catch (Exception ex) {
            out.put("hasTrace", Boolean.FALSE);
            out.put("reason", "A trace was recorded for this message but could not be read.");
            out.put("trace", null);
        }
        return out;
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
