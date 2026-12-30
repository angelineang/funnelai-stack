package com.clinicbot.controller;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CustomerMemory;
import com.clinicbot.domain.KnowledgeSuggestion;
import com.clinicbot.domain.MemoryProposal;
import com.clinicbot.domain.TenantMemory;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.clinicbot.service.BotEvalService;
import com.clinicbot.service.CorrectionLearningService;
import com.clinicbot.service.CustomerMemoryService;
import com.clinicbot.service.LearningDigestService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.MemorySeedService;
import com.clinicbot.service.TenantMemoryService;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.ArrayList;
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
    private TenantMemoryService tenantMemoryService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTenantMemoryService(TenantMemoryService tenantMemoryService) {
        this.tenantMemoryService = tenantMemoryService;
    }

    private MemorySeedService memorySeedService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setMemorySeedService(MemorySeedService memorySeedService) {
        this.memorySeedService = memorySeedService;
    }

    private TenantMemoryService memoryService() {
        if (tenantMemoryService == null) {
            throw new IllegalStateException("Curated memory is unavailable.");
        }
        return tenantMemoryService;
    }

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
        return CustomerMemoryService.view(tenant, waUser,
                customerMemoryService.findForStaff(tenant, waUser));
    }

    // ------------------------------------------------------------------
    // Curated tenant memory (Train bot > Memory tab)
    // ------------------------------------------------------------------

    /** Active curated facts (+ history when asked) and pending proposals. */
    @GetMapping("/{tenantCode}/tenant-memory")
    public Map<String, Object> tenantMemory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestParam(required = false, defaultValue = "false") boolean includeHistory) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        TenantMemoryService service = memoryService();
        // Auto-draft proposals from setup + knowledge on first load/refresh.
        // Deterministic, deduped, nothing auto-confirmed.
        MemorySeedService.SeedResult seed = null;
        if (memorySeedService != null) {
            try {
                seed = memorySeedService.ensureTenantProposals(tenant);
            } catch (RuntimeException ignored) {
                seed = null;
            }
        }
        List<Map<String, Object>> memories = new ArrayList<Map<String, Object>>();
        for (TenantMemory row : service.list(tenant, includeHistory)) {
            memories.add(TenantMemoryService.view(row));
        }
        List<Map<String, Object>> proposals = new ArrayList<Map<String, Object>>();
        if (memorySeedService != null) {
            for (MemoryProposal proposal : memorySeedService.pendingTenant(tenant)) {
                proposals.add(MemorySeedService.view(proposal));
            }
        }
        for (Map<String, Object> proposal : service.proposals(tenant)) {
            proposal.put("kind", "suggestion");
            proposals.add(proposal);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("categories", TenantMemoryService.CATEGORIES);
        out.put("memories", memories);
        out.put("activeCount", service.activeCount(tenant));
        out.put("proposals", proposals);
        out.put("proposalCount", proposals.size());
        out.put("seedCreated", seed == null ? 0 : seed.created);
        out.put("seedSkipped", seed == null ? 0 : seed.skipped);
        out.put("seedPending", seed == null ? proposals.size() : seed.pending);
        return out;
    }

    /** Re-run deterministic seeding from setup + knowledge. Deduped. */
    @PostMapping("/{tenantCode}/tenant-memory/seed")
    public Map<String, Object> seedTenantMemory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (memorySeedService == null) {
            throw new IllegalStateException("Memory seeding is unavailable.");
        }
        MemorySeedService.SeedResult seed = memorySeedService.ensureTenantProposals(tenant);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("created", seed.created);
        out.put("skipped", seed.skipped);
        out.put("pending", seed.pending);
        return out;
    }

    @PostMapping("/{tenantCode}/tenant-memory/seed-proposals/{id}/approve")
    public Map<String, Object> approveSeedProposal(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (memorySeedService == null) {
            throw new IllegalStateException("Memory seeding is unavailable.");
        }
        TenantMemory saved = memorySeedService.approveTenantProposal(tenant, id,
                body == null ? null : body.get("category"),
                body == null ? null : body.get("title"),
                body == null ? null : body.get("content"));
        return TenantMemoryService.view(saved);
    }

    @PostMapping("/{tenantCode}/tenant-memory/seed-proposals/{id}/reject")
    public Map<String, Object> rejectSeedProposal(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (memorySeedService == null) {
            throw new IllegalStateException("Memory seeding is unavailable.");
        }
        MemoryProposal rejected = memorySeedService.rejectProposal(
                tenant, id, MemoryProposal.SCOPE_TENANT);
        return MemorySeedService.view(rejected);
    }

    /** Add a fact; same category+title supersedes the previous version. */
    @PostMapping("/{tenantCode}/tenant-memory")
    public Map<String, Object> createTenantMemory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        TenantMemory saved = memoryService().create(tenant,
                body == null ? null : body.get("category"),
                body == null ? null : body.get("title"),
                body == null ? null : body.get("content"),
                body == null ? null : body.get("source"),
                body == null ? null : body.get("sourceRef"),
                parseInstant(body == null ? null : body.get("effectiveAt")));
        return TenantMemoryService.view(saved);
    }

    /** Edit creates a new version; the old version is superseded, not rewritten. */
    @PutMapping("/{tenantCode}/tenant-memory/{id}")
    public Map<String, Object> editTenantMemory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        TenantMemory saved = memoryService().edit(tenant, id,
                body == null ? null : body.get("category"),
                body == null ? null : body.get("title"),
                body == null ? null : body.get("content"),
                parseInstant(body == null ? null : body.get("effectiveAt")));
        return TenantMemoryService.view(saved);
    }

    /** Supersede with replacement text, or retire when content is blank. */
    @PostMapping("/{tenantCode}/tenant-memory/{id}/supersede")
    public Map<String, Object> supersedeTenantMemory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        TenantMemory saved = memoryService().supersede(tenant, id,
                body == null ? null : body.get("category"),
                body == null ? null : body.get("title"),
                body == null ? null : body.get("content"),
                parseInstant(body == null ? null : body.get("effectiveAt")));
        return TenantMemoryService.view(saved);
    }

    @DeleteMapping("/{tenantCode}/tenant-memory/{id}")
    public Map<String, Object> deleteTenantMemory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return TenantMemoryService.view(memoryService().delete(tenant, id));
    }

    @GetMapping("/{tenantCode}/tenant-memory/{id}/history")
    public Map<String, Object> tenantMemoryHistory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<Map<String, Object>> versions = new ArrayList<Map<String, Object>>();
        for (TenantMemory row : memoryService().history(tenant, id)) {
            versions.add(TenantMemoryService.view(row));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("versions", versions);
        return out;
    }

    /** Staff approve a correction/unanswered proposal into curated memory. */
    @PostMapping("/{tenantCode}/tenant-memory/proposals/{suggestionId}/approve")
    public Map<String, Object> approveMemoryProposal(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long suggestionId,
            @RequestBody(required = false) Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        TenantMemory saved = memoryService().approveProposal(tenant, suggestionId,
                body == null ? null : body.get("category"),
                body == null ? null : body.get("title"),
                body == null ? null : body.get("content"));
        return TenantMemoryService.view(saved);
    }

    @PostMapping("/{tenantCode}/tenant-memory/proposals/approve-unanswered")
    public Map<String, Object> approveUnansweredMemoryProposal(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        TenantMemory saved = memoryService().approveUnansweredProposal(tenant,
                body == null ? null : body.get("question"),
                body == null ? null : body.get("category"),
                body == null ? null : body.get("title"),
                body == null ? null : body.get("content"));
        return TenantMemoryService.view(saved);
    }

    // ------------------------------------------------------------------
    // Per-customer memory (Chatbot profile) + privacy controls
    // ------------------------------------------------------------------

    @GetMapping("/{tenantCode}/customer-memory")
    public Map<String, Object> customerMemory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @RequestParam String waUser) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = CustomerMemoryService.view(tenant, waUser,
                customerMemoryService.findForStaff(tenant, waUser));
        // Auto-drafted from lead facts, bookings and explicit chat preferences.
        List<Map<String, Object>> proposals = new ArrayList<Map<String, Object>>();
        if (memorySeedService != null) {
            try {
                for (MemoryProposal proposal : memorySeedService.ensureCustomerProposals(tenant, waUser)) {
                    proposals.add(MemorySeedService.view(proposal));
                }
            } catch (RuntimeException ignored) {
                proposals.clear();
            }
        }
        out.put("proposals", proposals);
        out.put("proposalCount", proposals.size());
        return out;
    }

    @PostMapping("/{tenantCode}/customer-memory/proposals/{id}/approve")
    public Map<String, Object> approveCustomerMemoryProposal(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (memorySeedService == null) {
            throw new IllegalStateException("Memory seeding is unavailable.");
        }
        CustomerMemory saved = memorySeedService.approveCustomerProposal(tenant, id,
                body == null ? null : body.get("content"));
        return CustomerMemoryService.view(tenant, saved.getWaUser(), saved);
    }

    @PostMapping("/{tenantCode}/customer-memory/proposals/{id}/reject")
    public Map<String, Object> rejectCustomerMemoryProposal(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (memorySeedService == null) {
            throw new IllegalStateException("Memory seeding is unavailable.");
        }
        MemoryProposal rejected = memorySeedService.rejectProposal(
                tenant, id, MemoryProposal.SCOPE_CUSTOMER);
        return MemorySeedService.view(rejected);
    }

    /** Staff edit shared customer memory. Body: waUser, factsText, language, bookingSummary, staffNote, optOut. */
    @PutMapping("/{tenantCode}/customer-memory")
    public Map<String, Object> saveCustomerMemory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = body == null || body.get("waUser") == null ? null : String.valueOf(body.get("waUser"));
        CustomerMemory saved = customerMemoryService.staffSave(tenant, waUser,
                stringOrNull(body, "factsText"), stringOrNull(body, "language"),
                stringOrNull(body, "bookingSummary"), stringOrNull(body, "staffNote"),
                body == null ? null : Boolean.valueOf(Boolean.TRUE.equals(body.get("optOut"))));
        return CustomerMemoryService.view(tenant, waUser, saved);
    }

    @PostMapping("/{tenantCode}/customer-memory/opt-out")
    public Map<String, Object> customerMemoryOptOut(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = body == null || body.get("waUser") == null ? null : String.valueOf(body.get("waUser"));
        boolean optOut = body == null || !Boolean.FALSE.equals(body.get("optOut"));
        CustomerMemory saved = customerMemoryService.setOptOut(tenant, waUser, optOut);
        return CustomerMemoryService.view(tenant, waUser, saved);
    }

    /** Privacy delete for the merged identity in this tenant only. */
    @DeleteMapping("/{tenantCode}/customer-memory")
    public Map<String, Object> deleteCustomerMemory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @RequestParam String waUser) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("waUser", waUser);
        out.put("deleted", customerMemoryService.deleteForStaff(tenant, waUser));
        return out;
    }

    private static String stringOrNull(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return null;
        }
        return String.valueOf(body.get(key));
    }

    private static Instant parseInstant(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String clean = value.trim();
        try {
            return Instant.parse(clean);
        } catch (Exception ex) {
            try {
                // Staff date input (yyyy-MM-dd) = start of day in Malaysia.
                return java.time.LocalDate.parse(clean)
                        .atStartOfDay(java.time.ZoneId.of("Asia/Kuala_Lumpur")).toInstant();
            } catch (Exception bad) {
                throw new IllegalArgumentException("Effective date must be yyyy-MM-dd.");
            }
        }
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
