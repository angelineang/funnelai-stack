package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.Branch;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CustomerMemory;
import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.MemoryProposal;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.TenantMemory;
import com.clinicbot.domain.WorkingHours;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.BookingServiceItemRepository;
import com.clinicbot.repository.BranchRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.MemoryProposalRepository;
import com.clinicbot.repository.WorkingHoursRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Auto-drafts memory proposals so staff never write memory from scratch.
 *
 * <p>Deterministic extraction only (no LLM cost): business setup/profile,
 * working hours/branches/services, knowledge chunk headings + fact lines,
 * and per-customer lead/booking/chat preference phrases. Proposals are
 * deduped by tenant+dedupe hash, categorized, source-linked, sensitive
 * detail masked/excluded, and nothing is confirmed until staff approve.
 * Rejected proposals stay rejected on re-seed; changed source content
 * hashes differently and may propose again.
 */
@Service
public class MemorySeedService {

    private static final Logger log = LoggerFactory.getLogger(MemorySeedService.class);
    static final int MAX_SEED_PROPOSALS = 10;
    static final int MAX_PER_CATEGORY = 3;
    static final int MAX_CHUNKS_SCANNED = 300;

    private final MemoryProposalRepository proposalRepository;
    private final TenantMemoryService tenantMemoryService;
    private final CustomerMemoryService customerMemoryService;
    private KnowledgeChunkRepository knowledgeChunkRepository;
    private WorkingHoursRepository workingHoursRepository;
    private BranchRepository branchRepository;
    private BookingServiceItemRepository serviceItemRepository;
    private LeadRepository leadRepository;
    private BookingRequestRepository bookingRepository;
    private ChatLogRepository chatLogRepository;

    public MemorySeedService(MemoryProposalRepository proposalRepository,
                             TenantMemoryService tenantMemoryService,
                             CustomerMemoryService customerMemoryService) {
        this.proposalRepository = proposalRepository;
        this.tenantMemoryService = tenantMemoryService;
        this.customerMemoryService = customerMemoryService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setKnowledgeChunkRepository(KnowledgeChunkRepository r) { this.knowledgeChunkRepository = r; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWorkingHoursRepository(WorkingHoursRepository r) { this.workingHoursRepository = r; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBranchRepository(BranchRepository r) { this.branchRepository = r; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setServiceItemRepository(BookingServiceItemRepository r) { this.serviceItemRepository = r; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setLeadRepository(LeadRepository r) { this.leadRepository = r; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBookingRepository(BookingRequestRepository r) { this.bookingRepository = r; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setChatLogRepository(ChatLogRepository r) { this.chatLogRepository = r; }

    // ------------------------------------------------------------------
    // Tenant seeding (first Memory tab load + refresh)
    // ------------------------------------------------------------------

    public static final class SeedResult {
        public int created;
        public int skipped;
        public long pending;
    }

    /**
     * Idempotent seed/refresh. Safe on every Memory tab load: existing
     * dedupe keys (pending/approved/rejected) are skipped, active memory
     * topics are skipped, caps keep the queue reviewable.
     */
    @Transactional
    public SeedResult ensureTenantProposals(Tenant tenant) {
        SeedResult result = new SeedResult();
        if (tenant == null || tenant.getId() == null) {
            return result;
        }
        retireStructuredDuplicates(tenant);
        List<Candidate> candidates = new ArrayList<Candidate>();
        candidates.addAll(setupCandidates(tenant));
        candidates.addAll(knowledgeCandidates(tenant));
        Set<String> activeTopics = new HashSet<String>();
        Set<String> activeContents = new HashSet<String>();
        for (TenantMemory row : tenantMemoryService.list(tenant, false)) {
            activeTopics.add(TenantMemoryService.topicKey(row.getCategory(), row.getTitle()));
            activeContents.add(normalize(row.getContent()));
        }
        Map<String, Integer> perCategory = new HashMap<String, Integer>();
        for (MemoryProposal pending : pendingTenant(tenant)) {
            Integer n = perCategory.get(pending.getCategory());
            perCategory.put(pending.getCategory(), n == null ? 1 : n + 1);
        }
        long pendingCount = proposalRepository.countByTenantIdAndScopeAndStatus(
                tenant.getId(), MemoryProposal.SCOPE_TENANT, MemoryProposal.STATUS_PENDING);
        for (Candidate c : candidates) {
            if (pendingCount >= MAX_SEED_PROPOSALS) {
                result.skipped++;
                continue;
            }
            Integer inCategory = perCategory.get(c.category);
            if (inCategory != null && inCategory.intValue() >= MAX_PER_CATEGORY) {
                result.skipped++;
                continue;
            }
            if (activeTopics.contains(TenantMemoryService.topicKey(c.category, c.title))
                    || activeContents.contains(normalize(c.content))) {
                result.skipped++;
                continue;
            }
            if (saveProposal(tenant, MemoryProposal.SCOPE_TENANT, null, null, c)) {
                result.created++;
                pendingCount++;
                perCategory.put(c.category, inCategory == null ? 1 : inCategory + 1);
            } else {
                result.skipped++;
            }
        }
        result.pending = pendingCount;
        if (result.created > 0) {
            log.info("Memory seed proposals created={} skipped={} pending={} tenant={}",
                    result.created, result.skipped, result.pending, tenant.getCode());
        }
        return result;
    }

    /** Pending proposals duplicating structured settings are retired, not shown for approval. */
    void retireStructuredDuplicates(Tenant tenant) {
        try {
            for (MemoryProposal pending : pendingTenant(tenant)) {
                if (isStructuredDuplicate(pending.getSourceRef(), pending.getTitle())
                        || isLowQualityProposal(pending)) {
                    pending.setStatus(MemoryProposal.STATUS_REJECTED);
                    pending.setUpdatedAt(Instant.now());
                    proposalRepository.save(pending);
                }
            }
        } catch (RuntimeException ignored) {
            // Cleanup must never break the Memory tab.
        }
    }

    static boolean isStructuredDuplicate(String sourceRef, String title) {
        String ref = sourceRef == null ? "" : sourceRef;
        String t = title == null ? "" : title.toLowerCase(Locale.ROOT);
        return "setup:workingHours".equals(ref) || "setup:services".equals(ref)
                || (ref.startsWith("setup:branch:") && ref.endsWith(":hours"))
                || t.equals("opening hours") || t.endsWith(" opening hours")
                || t.equals("services offered");
    }

    @Transactional(readOnly = true)
    public List<MemoryProposal> pendingTenant(Tenant tenant) {
        List<MemoryProposal> rows = proposalRepository
                .findByTenantIdAndScopeAndStatusOrderByCreatedAtAsc(
                        tenant.getId(), MemoryProposal.SCOPE_TENANT, MemoryProposal.STATUS_PENDING);
        return rows == null ? Collections.<MemoryProposal>emptyList() : rows;
    }

    @Transactional(readOnly = true)
    public long pendingTenantCount(Tenant tenant) {
        return tenant == null || tenant.getId() == null ? 0L
                : proposalRepository.countByTenantIdAndScopeAndStatus(
                        tenant.getId(), MemoryProposal.SCOPE_TENANT, MemoryProposal.STATUS_PENDING);
    }

    /** Approve (optionally edited) into curated memory the bot trusts first. */
    @Transactional
    public TenantMemory approveTenantProposal(Tenant tenant, Long proposalId,
                                              String category, String title, String content) {
        MemoryProposal proposal = requireProposal(tenant, proposalId, MemoryProposal.SCOPE_TENANT);
        String cat = blank(category) ? proposal.getCategory() : category;
        String cleanTitle = blank(title) ? proposal.getTitle() : title;
        String cleanContent = blank(content) ? proposal.getContent() : content;
        TenantMemory saved = tenantMemoryService.create(tenant, cat, cleanTitle, cleanContent,
                MemoryProposal.SOURCE_KNOWLEDGE.equals(proposal.getSource())
                        ? TenantMemory.SOURCE_KNOWLEDGE : TenantMemory.SOURCE_MANUAL,
                proposal.getSourceRef(), null);
        proposal.setStatus(MemoryProposal.STATUS_APPROVED);
        proposal.setUpdatedAt(Instant.now());
        proposalRepository.save(proposal);
        return saved;
    }

    @Transactional
    public MemoryProposal rejectProposal(Tenant tenant, Long proposalId, String scope) {
        MemoryProposal proposal = requireProposal(tenant, proposalId, scope);
        proposal.setStatus(MemoryProposal.STATUS_REJECTED);
        proposal.setUpdatedAt(Instant.now());
        return proposalRepository.save(proposal);
    }

    // ------------------------------------------------------------------
    // Setup extraction
    // ------------------------------------------------------------------

    List<Candidate> setupCandidates(Tenant tenant) {
        List<Candidate> out = new ArrayList<Candidate>();
        String name = blank(tenant.getName()) ? "this business" : tenant.getName().trim();
        add(out, TenantMemory.CAT_GENERAL, "About " + name, tenant.getBusinessDescription(),
                MemoryProposal.SOURCE_SETUP, "setup:businessDescription");
        add(out, TenantMemory.CAT_OPERATIONS, "Location / address", tenant.getBusinessAddress(),
                MemoryProposal.SOURCE_SETUP, "setup:businessAddress");
        String contact = joinNonBlank(" · ", tenant.getBusinessPhone(), tenant.getBusinessWebsite());
        add(out, TenantMemory.CAT_OPERATIONS, "Contact", contact,
                MemoryProposal.SOURCE_SETUP, "setup:businessContact");
        String tone = !blank(tenant.getBrandVoice()) ? tenant.getBrandVoice() : tenant.getPersonaPrompt();
        add(out, TenantMemory.CAT_TONE, "Reply tone", clip(tone, 400),
                MemoryProposal.SOURCE_SETUP, "setup:brandVoice");
        if (tenant.getPaymentsDepositPercent() != null || tenant.getPaymentsDepositFreeCancelHours() != null) {
            StringBuilder policy = new StringBuilder();
            if (tenant.getPaymentsDepositPercent() != null) {
                policy.append("Booking deposit: ").append(tenant.getPaymentsDepositPercent()).append("%. ");
            }
            if (tenant.getPaymentsDepositFreeCancelHours() != null) {
                policy.append("Free cancellation up to ")
                        .append(tenant.getPaymentsDepositFreeCancelHours()).append(" hours before.");
            }
            add(out, TenantMemory.CAT_POLICIES, "Deposit & cancellation", policy.toString(),
                    MemoryProposal.SOURCE_SETUP, "setup:paymentsPolicy");
        }
        if (!blank(tenant.getLoyaltyReward())) {
            add(out, TenantMemory.CAT_SERVICES, "Loyalty reward",
                    (blank(tenant.getLoyaltyCardName()) ? "Stamp card" : tenant.getLoyaltyCardName())
                            + ": " + tenant.getLoyaltyReward()
                            + (tenant.getLoyaltyGoal() == null ? "" : " after " + tenant.getLoyaltyGoal() + " stamps"),
                    MemoryProposal.SOURCE_SETUP, "setup:loyalty");
        }
        // Opening/rest hours and services live in Booking calendar settings
        // (structured) - never duplicate them into Memory proposals.
        if (branchRepository != null) {
            try {
                for (Branch branch : branchRepository
                        .findByTenantIdAndActiveTrueOrderByDefaultBranchDescNameAsc(tenant.getId())) {
                    if (branch == null || blank(branch.getName())) continue;
                    add(out, TenantMemory.CAT_OPERATIONS, branch.getName() + " address",
                            branch.getAddress(), MemoryProposal.SOURCE_SETUP,
                            "setup:branch:" + branch.getId() + ":address");
                }
            } catch (RuntimeException ignored) {
            }
        }
        return out;
    }

    public static String summarizeHours(List<WorkingHours> hours) {
        if (hours == null || hours.isEmpty()) {
            return "";
        }
        String[] days = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        Map<String, List<String>> byRange = new LinkedHashMap<String, List<String>>();
        for (WorkingHours h : hours) {
            if (h == null || h.getDayOfWeek() < 1 || h.getDayOfWeek() > 7) continue;
            if (h.getBranchId() != null || h.getResourceId() != null) continue;
            String range = h.isClosed() ? "closed"
                    : nullToEmpty(h.getOpenTime()) + "-" + nullToEmpty(h.getCloseTime())
                    + (blank(h.getBreakStartTime()) ? ""
                            : " (break " + h.getBreakStartTime() + "-" + nullToEmpty(h.getBreakEndTime()) + ")");
            List<String> list = byRange.get(range);
            if (list == null) {
                list = new ArrayList<String>();
                byRange.put(range, list);
            }
            list.add(days[h.getDayOfWeek() - 1]);
        }
        List<String> parts = new ArrayList<String>();
        for (Map.Entry<String, List<String>> e : byRange.entrySet()) {
            parts.add(String.join("/", e.getValue()) + " " + e.getKey());
        }
        return parts.isEmpty() ? "" : "Opening hours: " + String.join("; ", parts) + ".";
    }

    private static String formatSen(Long sen) {
        long value = sen == null ? 0L : sen.longValue();
        return value % 100 == 0 ? String.valueOf(value / 100)
                : String.format(Locale.ROOT, "%.2f", value / 100.0d);
    }

    // ------------------------------------------------------------------
    // Knowledge extraction
    // ------------------------------------------------------------------

    List<Candidate> knowledgeCandidates(Tenant tenant) {
        List<Candidate> out = new ArrayList<Candidate>();
        if (knowledgeChunkRepository == null) {
            return out;
        }
        List<KnowledgeChunk> chunks;
        try {
            chunks = knowledgeChunkRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        } catch (RuntimeException ex) {
            return out;
        }
        if (chunks == null) {
            return out;
        }
        Set<String> seen = new HashSet<String>();
        int scanned = 0;
        for (KnowledgeChunk chunk : chunks) {
            if (scanned++ >= MAX_CHUNKS_SCANNED || out.size() >= MAX_SEED_PROPOSALS) {
                break;
            }
            if (chunk == null || chunk.getSupersededAt() != null || blank(chunk.getContent())) {
                continue;
            }
            for (Candidate candidate : extractFromChunk(chunk)) {
                String key = normalize(candidate.category + "|" + candidate.title + "|" + candidate.content);
                if (seen.add(key)) {
                    out.add(candidate);
                }
            }
        }
        return out;
    }

    /** Fact lines from one chunk, categorized by topic keywords EN/BM/ZH. */
    static List<Candidate> extractFromChunk(KnowledgeChunk chunk) {
        List<Candidate> out = new ArrayList<Candidate>();
        String docTitle = !blank(chunk.getDocumentTitle()) ? chunk.getDocumentTitle().trim()
                : (!blank(chunk.getTitle()) ? chunk.getTitle().trim() : "Knowledge");
        String section = blank(chunk.getSectionPath()) ? "" : chunk.getSectionPath().trim();
        String sourceRef = "chunk:" + chunk.getId()
                + (blank(chunk.getDocumentKey()) ? "" : " doc:" + chunk.getDocumentKey())
                + " title:" + clip(docTitle, 80);
        Map<String, List<String>> linesByCategory = new LinkedHashMap<String, List<String>>();
        for (String rawLine : chunk.getContent().split("\\r?\\n")) {
            String line = cleanLine(rawLine);
            if (line.length() < 12 || line.length() > 320) {
                continue;
            }
            if (MemorySafety.containsIdentifierOrSecret(line)) {
                continue;
            }
            if (!isCompleteFact(line)) {
                continue;
            }
            String category = factCategory(line);
            if (category == null) {
                continue;
            }
            List<String> lines = linesByCategory.get(category);
            if (lines == null) {
                lines = new ArrayList<String>();
                linesByCategory.put(category, lines);
            }
            if (lines.size() < 3 && !lines.contains(line)) {
                lines.add(line);
            }
        }
        for (Map.Entry<String, List<String>> e : linesByCategory.entrySet()) {
            // Plain topic title only - never a document heading fragment.
            String title = topicTitle(e.getKey());
            Candidate c = new Candidate(e.getKey(), title,
                    clip(String.join(" ", e.getValue()), 600),
                    MemoryProposal.SOURCE_KNOWLEDGE, sourceRef);
            if (!blank(c.content)) {
                out.add(c);
            }
        }
        return out;
    }

    /**
     * Complete fact only: a full statement a customer could be told.
     * Headings ("Services Include"), fragments and staff instructions
     * ("If unsure, inform customer:") are not facts and never proposed.
     */
    static boolean isCompleteFact(String line) {
        if (line == null) return false;
        String t = line.trim();
        String lower = t.toLowerCase(Locale.ROOT);
        if (t.length() < 25 || t.length() > 320) return false;
        if (t.endsWith(":") || t.endsWith("-") || t.endsWith(",")) return false;
        String[] instructions = {"if ", "inform ", "tell ", "ask ", "note:", "please ",
                "do not", "don't", "always ", "never ", "when customer", "when the customer",
                "make sure", "remember to", "you should", "bot should", "reply with",
                "say ", "respond ", "escalate", "hand over", "handover"};
        for (String prefix : instructions) {
            if (lower.startsWith(prefix)) return false;
        }
        if (lower.contains("inform customer") || lower.contains("tell the customer")
                || lower.contains("ask the customer")) return false;
        boolean sentence = t.endsWith(".") || t.endsWith("!") || t.endsWith("?");
        boolean priced = Pattern.compile("(?i)rm\\s?\\d").matcher(t).find();
        boolean valued = t.contains(": ") && t.substring(t.indexOf(": ") + 2).trim().length() >= 8;
        int words = t.split("\\s+").length;
        return words >= 5 && (sentence || priced || valued);
    }

    static boolean isLowQualityProposal(MemoryProposal pending) {
        if (!MemoryProposal.SOURCE_KNOWLEDGE.equals(pending.getSource())) return false;
        String content = pending.getContent() == null ? "" : pending.getContent().trim();
        // Multi-line joins were checked line by line at seed time; a stored
        // proposal is low quality when no sentence in it is a complete fact.
        for (String part : content.split("(?<=[.!?])\\s+")) {
            if (isCompleteFact(part.trim())) return false;
        }
        return true;
    }

    /** Category when a line states a durable fact, else null. */
    static String factCategory(String line) {
        String t = line.toLowerCase(Locale.ROOT);
        boolean hours = containsAny(t, "opening hour", "open daily", "open from", "closed on",
                "business hour", "waktu operasi", "dibuka", "营业时间", "几点开", "休息")
                || (containsAny(t, "am", "pm") && containsAny(t, "open", "close", "buka", "tutup", "营业"));
        // Hours/rest are structured Booking calendar settings; a document
        // line about them must not become a Memory fact that can go stale.
        if (hours) return null;
        if (containsAny(t, "cancel", "refund", "reschedule", "deposit", "no-show", "no show",
                "polisi", "pembatalan", "退款", "取消", "改期", "订金", "政策")) {
            return TenantMemory.CAT_POLICIES;
        }
        if (t.contains("rm") && containsAny(t, "price", "harga", "fee", "from rm", "rm ",
                "价格", "价钱", "收费") || Pattern.compile("(?i)rm\\s?\\d").matcher(line).find()
                && containsAny(t, "trial", "package", "treatment", "service", "menu", "pakej", "套餐", "疗程")) {
            return TenantMemory.CAT_PRICING;
        }
        if (containsAny(t, "located at", "address", "parking", "near ", "alamat", "地址", "停车", "位于")) {
            return TenantMemory.CAT_OPERATIONS;
        }
        if (containsAny(t, "we offer", "services include", "treatment include", "menu include",
                "perkhidmatan", "服务包括", "提供")) {
            return TenantMemory.CAT_SERVICES;
        }
        return null;
    }

    private static String topicTitle(String category) {
        if (TenantMemory.CAT_POLICIES.equals(category)) return "Policy";
        if (TenantMemory.CAT_PRICING.equals(category)) return "Pricing notes";
        if (TenantMemory.CAT_SERVICES.equals(category)) return "Services";
        if (TenantMemory.CAT_OPERATIONS.equals(category)) return "Hours / location";
        return "Business fact";
    }

    // ------------------------------------------------------------------
    // Per-customer auto-proposals (chats / bookings / lead facts)
    // ------------------------------------------------------------------

    /**
     * Auto-propose durable customer preferences. Customer never writes these;
     * staff approve/edit/reject in the Chatbot profile. Opted-out customers
     * get no proposals. Already-remembered facts are skipped.
     */
    @Transactional
    public List<MemoryProposal> ensureCustomerProposals(Tenant tenant, String waUser) {
        if (tenant == null || tenant.getId() == null || blank(waUser)) {
            return Collections.emptyList();
        }
        CustomerMemory memory = customerMemoryService.findForStaff(tenant, waUser);
        if (memory != null && Boolean.TRUE.equals(memory.getMemoryOptOut())) {
            return Collections.emptyList();
        }
        Map<String, String> remembered = memory == null
                ? Collections.<String, String>emptyMap()
                : CustomerMemoryService.parseFacts(memory.getFacts());
        Long customerId = memory == null ? null : memory.getCustomerId();
        List<Candidate> candidates = new ArrayList<Candidate>();

        Lead lead = null;
        if (leadRepository != null) {
            lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
            if (lead != null && customerId == null) {
                customerId = lead.getCustomerId();
            }
        }
        if (lead != null) {
            addCustomerFact(candidates, remembered, "Name", lead.getName());
            addCustomerFact(candidates, remembered, "Interest", lead.getInterestTreatment());
            addCustomerFact(candidates, remembered, "Preferred day", lead.getPreferredDay());
            addCustomerFact(candidates, remembered, "Preferred time", lead.getPreferredTime());
            addCustomerFact(candidates, remembered, "Location", lead.getLocation());
            addCustomerFact(candidates, remembered, "Visit type", lead.getVisitType());
        }
        if (bookingRepository != null) {
            try {
                List<String> bookings = new ArrayList<String>();
                for (BookingRequest booking : bookingRepository
                        .findByTenantIdAndWaUserAndStatusInOrderByCreatedAtDesc(
                                tenant.getId(), waUser,
                                Arrays.asList(BookingRequest.CONFIRMED))) {
                    if (booking == null || booking.getSlotStart() == null) continue;
                    String label = (blank(booking.getTreatment()) ? "Booking" : booking.getTreatment().trim())
                            + " on " + booking.getSlotStart().toString().substring(0, 10);
                    if (!bookings.contains(label)) bookings.add(label);
                    if (bookings.size() >= 5) break;
                }
                if (!bookings.isEmpty()) {
                    String summary = String.join("\n", bookings);
                    if (memory == null || !summary.equals(nullToEmpty(memory.getBookingSummary()).trim())) {
                        candidates.add(new Candidate(TenantMemory.CAT_GENERAL, "Booking history",
                                summary, MemoryProposal.SOURCE_BOOKING, "booking:" + waUser));
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }
        if (chatLogRepository != null) {
            try {
                List<ChatLog> logs = chatLogRepository
                        .findByTenantIdAndWaUserOrderByIdDesc(tenant.getId(), waUser,
                                org.springframework.data.domain.PageRequest.of(0, 100));
                for (ChatLog logRow : logs == null ? Collections.<ChatLog>emptyList() : logs) {
                    String preference = extractPreference(logRow == null ? null : logRow.getQuestion());
                    if (preference != null) {
                        candidates.add(new Candidate(TenantMemory.CAT_GENERAL, "Preference",
                                preference, MemoryProposal.SOURCE_CUSTOMER_CHAT,
                                "chat:" + logRow.getId()));
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }
        for (Candidate c : candidates) {
            saveProposal(tenant, MemoryProposal.SCOPE_CUSTOMER, waUser, customerId, c);
        }
        return pendingCustomer(tenant, waUser, customerId);
    }

    @Transactional(readOnly = true)
    public List<MemoryProposal> pendingCustomer(Tenant tenant, String waUser, Long customerId) {
        Map<Long, MemoryProposal> byId = new LinkedHashMap<Long, MemoryProposal>();
        List<MemoryProposal> byWa = proposalRepository
                .findByTenantIdAndScopeAndWaUserAndStatusOrderByCreatedAtAsc(
                        tenant.getId(), MemoryProposal.SCOPE_CUSTOMER, waUser,
                        MemoryProposal.STATUS_PENDING);
        if (byWa != null) {
            for (MemoryProposal p : byWa) byId.put(p.getId(), p);
        }
        if (customerId != null) {
            List<MemoryProposal> byCustomer = proposalRepository
                    .findByTenantIdAndScopeAndCustomerIdAndStatusOrderByCreatedAtAsc(
                            tenant.getId(), MemoryProposal.SCOPE_CUSTOMER, customerId,
                            MemoryProposal.STATUS_PENDING);
            if (byCustomer != null) {
                for (MemoryProposal p : byCustomer) byId.put(p.getId(), p);
            }
        }
        return new ArrayList<MemoryProposal>(byId.values());
    }

    /** Approve (optionally edited) into shared customer memory. */
    @Transactional
    public CustomerMemory approveCustomerProposal(Tenant tenant, Long proposalId, String editedContent) {
        MemoryProposal proposal = requireProposal(tenant, proposalId, MemoryProposal.SCOPE_CUSTOMER);
        String content = blank(editedContent) ? proposal.getContent() : editedContent.trim();
        MemorySafety.requireSafeCustomerMemory(content);
        CustomerMemory current = customerMemoryService.findForStaff(tenant, proposal.getWaUser());
        Map<String, String> facts = current == null
                ? new LinkedHashMap<String, String>()
                : new LinkedHashMap<String, String>(CustomerMemoryService.parseFacts(current.getFacts()));
        String bookingSummary = current == null ? null : current.getBookingSummary();
        String staffNote = current == null ? null : current.getStaffNote();
        if ("Booking history".equals(proposal.getTitle())) {
            bookingSummary = content;
        } else if ("Preference".equals(proposal.getTitle())) {
            facts.put("Preference", content);
        } else {
            // Title is the fact key; content may be "Key: value" or bare value.
            String value = content;
            String prefix = proposal.getTitle() + ":";
            if (value.startsWith(prefix)) {
                value = value.substring(prefix.length()).trim();
            }
            facts.put(proposal.getTitle(), value);
        }
        CustomerMemory saved = customerMemoryService.staffSave(tenant, proposal.getWaUser(),
                CustomerMemoryService.writeFacts(facts),
                current == null ? null : current.getLanguage(),
                bookingSummary, staffNote, Boolean.FALSE);
        proposal.setStatus(MemoryProposal.STATUS_APPROVED);
        proposal.setUpdatedAt(Instant.now());
        proposalRepository.save(proposal);
        return saved;
    }

    private void addCustomerFact(List<Candidate> candidates, Map<String, String> remembered,
                                 String key, String value) {
        if (blank(value) || MemorySafety.unsafeForCustomerMemory(value)) {
            return;
        }
        if (value.trim().equals(remembered.get(key))) {
            return;
        }
        candidates.add(new Candidate(TenantMemory.CAT_GENERAL, key,
                key + ": " + value.trim(), MemoryProposal.SOURCE_LEAD, "lead:" + key));
    }

    private static final Pattern PREFERENCE = Pattern.compile(
            "(?i)(i prefer|i usually|i always|please remember|my preference is|saya lebih suka|saya suka|"
                    + "tolong ingat|我偏好|我喜欢|请记住|我通常)(.{3,90})");

    /** Explicit durable preference stated by the customer, else null. */
    static String extractPreference(String question) {
        if (blank(question) || MemorySafety.unsafeForCustomerMemory(question)) {
            return null;
        }
        String text = question.trim();
        if (text.length() > 200 || "[staff]".equals(text) || "(voice message)".equals(text)) {
            return null;
        }
        Matcher matcher = PREFERENCE.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        String preference = clip(text.replaceAll("\\s+", " "), 160);
        return MemorySafety.unsafeForCustomerMemory(preference) ? null : preference;
    }

    // ------------------------------------------------------------------
    // Shared helpers
    // ------------------------------------------------------------------

    private MemoryProposal requireProposal(Tenant tenant, Long id, String scope) {
        if (id == null) {
            throw new IllegalArgumentException("Proposal id is required.");
        }
        MemoryProposal proposal = proposalRepository.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found."));
        if (!scope.equals(proposal.getScope())
                || !MemoryProposal.STATUS_PENDING.equals(proposal.getStatus())) {
            throw new IllegalArgumentException("Proposal not found.");
        }
        return proposal;
    }

    /** Insert when dedupe key is new; returns false when already known. */
    private boolean saveProposal(Tenant tenant, String scope, String waUser,
                                 Long customerId, Candidate c) {
        String content = MemorySafety.mask(c.content == null ? "" : c.content.trim());
        if (content.isEmpty() || MemorySafety.containsIdentifierOrSecret(content)) {
            return false;
        }
        if (MemoryProposal.SCOPE_CUSTOMER.equals(scope)
                && MemorySafety.unsafeForCustomerMemory(content)) {
            return false;
        }
        String dedupe = dedupeKey(scope, waUser, c.category, c.title, content);
        if (proposalRepository.findByTenantIdAndDedupeKey(tenant.getId(), dedupe).isPresent()) {
            return false;
        }
        MemoryProposal proposal = new MemoryProposal();
        proposal.setTenantId(tenant.getId());
        proposal.setScope(scope);
        proposal.setWaUser(waUser);
        proposal.setCustomerId(customerId);
        proposal.setCategory(TenantMemoryService.normalizeCategory(c.category));
        proposal.setTitle(clip(c.title, 191));
        proposal.setContent(clip(content, 2000));
        proposal.setSource(c.source);
        proposal.setSourceRef(clip(c.sourceRef, 255));
        proposal.setDedupeKey(dedupe);
        proposal.setStatus(MemoryProposal.STATUS_PENDING);
        proposal.setCreatedAt(Instant.now());
        proposal.setUpdatedAt(Instant.now());
        proposalRepository.save(proposal);
        return true;
    }

    static String dedupeKey(String scope, String waUser, String category, String title, String content) {
        String raw = scope + "|" + nullToEmpty(waUser) + "|" + category + "|"
                + normalize(title) + "|" + normalize(content);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format(Locale.ROOT, "%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            return String.valueOf(raw.hashCode());
        }
    }

    public static Map<String, Object> view(MemoryProposal p) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", p.getId());
        out.put("kind", "seed");
        out.put("scope", p.getScope());
        out.put("waUser", p.getWaUser());
        out.put("category", p.getCategory());
        out.put("suggestedCategory", p.getCategory());
        out.put("title", p.getTitle());
        out.put("suggestedTitle", p.getTitle());
        out.put("question", p.getTitle());
        out.put("content", p.getContent());
        out.put("suggestedAnswer", p.getContent());
        out.put("source", p.getSource());
        out.put("sourceRef", p.getSourceRef());
        out.put("status", p.getStatus());
        out.put("hitCount", 1);
        out.put("needsAnswer", Boolean.FALSE);
        out.put("sensitive", Boolean.FALSE);
        out.put("createdAt", p.getCreatedAt() == null ? null : p.getCreatedAt().toString());
        return out;
    }

    private static void add(List<Candidate> out, String category, String title, String content,
                            String source, String sourceRef) {
        if (blank(content) || MemorySafety.containsIdentifierOrSecret(content)) {
            return;
        }
        out.add(new Candidate(category, title, clip(content.trim(), 800), source, sourceRef));
    }

    static String cleanLine(String line) {
        if (line == null) return "";
        return line.replaceAll("^[#>*\\-•\\s]+", "").replaceAll("\\s+", " ").trim();
    }

    static String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static boolean containsAny(String text, String... needles) {
        for (String n : needles) {
            if (text.contains(n)) return true;
        }
        return false;
    }

    private static String joinNonBlank(String separator, String... parts) {
        List<String> kept = new ArrayList<String>();
        for (String part : parts) {
            if (!blank(part)) kept.add(part.trim());
        }
        return String.join(separator, kept);
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    static String clip(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    static final class Candidate {
        final String category;
        final String title;
        final String content;
        final String source;
        final String sourceRef;
        Candidate(String category, String title, String content, String source, String sourceRef) {
            this.category = category;
            this.title = title;
            this.content = content;
            this.source = source;
            this.sourceRef = sourceRef;
        }
    }
}
