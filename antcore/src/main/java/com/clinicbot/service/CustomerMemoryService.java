package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.CustomerMemory;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CustomerMemoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-customer memory across conversations, strictly scoped to one tenant.
 *
 * <p>Facts come only from what the customer stated (already extracted onto the
 * {@link Lead}) plus their reply language and last booking. The memory block
 * is injected into the RAG extra instructions so a returning customer is
 * greeted with context instead of starting from zero. Memory is never shared
 * across tenants: every read/write is keyed by (tenantId, waUser).
 */
@Service
public class CustomerMemoryService {

    private final CustomerMemoryRepository repository;
    private com.clinicbot.repository.LeadRepository leadRepository;

    public CustomerMemoryService(CustomerMemoryRepository repository) {
        this.repository = repository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setLeadRepository(com.clinicbot.repository.LeadRepository leadRepository) {
        this.leadRepository = leadRepository;
    }

    /** Merged customer memory is shared: resolve via customer identity. */
    private CustomerMemory findShared(Tenant tenant, String waUser, Long customerId) {
        if (customerId != null) {
            CustomerMemory byCustomer = repository
                    .findFirstByTenantIdAndCustomerId(tenant.getId(), customerId).orElse(null);
            if (byCustomer != null) return byCustomer;
        }
        if (leadRepository != null && waUser != null) {
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
            if (lead != null && lead.getCustomerId() != null) {
                CustomerMemory byCustomer = repository
                        .findFirstByTenantIdAndCustomerId(tenant.getId(), lead.getCustomerId()).orElse(null);
                if (byCustomer != null) return byCustomer;
                for (Lead sibling : leadRepository.findByTenantIdAndCustomerId(tenant.getId(), lead.getCustomerId())) {
                    CustomerMemory m = repository.findByTenantIdAndWaUser(tenant.getId(), sibling.getWaUser()).orElse(null);
                    if (m != null) return m;
                }
            }
        }
        return waUser == null ? null
                : repository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
    }

    /** Prompt block for this customer, or empty when nothing is remembered yet. */
    @Transactional(readOnly = true)
    public String contextFor(Tenant tenant, String waUser) {
        if (tenant == null || tenant.getId() == null || waUser == null) {
            return "";
        }
        CustomerMemory memory = findShared(tenant, waUser, null);
        if (memory == null || Boolean.TRUE.equals(memory.getMemoryOptOut())) {
            return "";
        }
        return contextBlock(memory);
    }

    static String contextBlock(CustomerMemory memory) {
        if (memory == null || Boolean.TRUE.equals(memory.getMemoryOptOut())) {
            return "";
        }
        Map<String, String> facts = safeFacts(parseFacts(memory.getFacts()));
        if (facts.isEmpty() && blank(memory.getLastBooking()) && blank(memory.getLanguage())
                && blank(memory.getBookingSummary()) && blank(memory.getStaffNote())) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(PromptBuilder.memoryLabel()).append("\n");
        if (!blank(memory.getLanguage())) {
            sb.append("- Preferred language: ").append(memory.getLanguage()).append("\n");
        }
        // Context diet: short facts only, capped count/length.
        int shown = 0;
        for (Map.Entry<String, String> e : facts.entrySet()) {
            if (shown++ >= 6) {
                break;
            }
            String value = e.getValue() == null ? "" : e.getValue().trim();
            if (value.length() > 80) {
                value = value.substring(0, 80);
            }
            sb.append("- ").append(e.getKey()).append(": ").append(value).append("\n");
        }
        if (!blank(memory.getLastBooking())) {
            sb.append("- Last booking: ").append(MemorySafety.mask(memory.getLastBooking())).append("\n");
        }
        if (!blank(memory.getBookingSummary())) {
            String summary = MemorySafety.mask(memory.getBookingSummary().trim());
            if (summary.length() > 240) {
                summary = summary.substring(0, 240);
            }
            sb.append("- Booking history: ").append(summary.replace("\n", "; ")).append("\n");
        }
        if (!blank(memory.getStaffNote())
                && !MemorySafety.unsafeForCustomerMemory(memory.getStaffNote())) {
            String note = memory.getStaffNote().trim();
            if (note.length() > 160) {
                note = note.substring(0, 160);
            }
            sb.append("- Staff correction: ").append(note).append("\n");
        }
        if (memory.getInteractionCount() > 1) {
            sb.append("- Previous conversations with us: ")
                    .append(memory.getInteractionCount()).append("\n");
        }
        return sb.toString();
    }

    /**
     * Merges the customer's currently-known facts into memory. Called after a
     * bot reply so the next conversation (even weeks later) has context.
     */
    @Transactional
    public CustomerMemory remember(Tenant tenant, Lead lead, String replyLanguage, BookingRequest booking) {
        if (tenant == null || tenant.getId() == null || lead == null || blank(lead.getWaUser())) {
            return null;
        }
        CustomerMemory found = findShared(tenant, lead.getWaUser(), lead.getCustomerId());
        if (found != null && Boolean.TRUE.equals(found.getMemoryOptOut())) {
            return found;
        }
        CustomerMemory memory = found != null ? found : new CustomerMemory();
        if (found == null) {
            memory.setTenantId(tenant.getId());
            memory.setWaUser(lead.getWaUser());
        }
        if (lead.getCustomerId() != null) memory.setCustomerId(lead.getCustomerId());
        Map<String, String> facts = parseFacts(memory.getFacts());
        put(facts, "Name", lead.getName());
        put(facts, "Interest", lead.getInterestTreatment());
        put(facts, "Main concern", lead.getMainConcern());
        put(facts, "Preferred day", lead.getPreferredDay());
        put(facts, "Preferred time", lead.getPreferredTime());
        put(facts, "Location", lead.getLocation());
        put(facts, "Budget", lead.getBudget());
        put(facts, "Visit type", lead.getVisitType());
        memory.setFacts(writeFacts(safeFacts(facts)));
        if (!blank(replyLanguage)) {
            memory.setLanguage(replyLanguage.trim());
        }
        if (booking != null && BookingRequest.CONFIRMED.equals(booking.getStatus())
                && booking.getSlotStart() != null) {
            String label = booking.getSlotStart().toString();
            if (!blank(booking.getTreatment())) {
                label = booking.getTreatment().trim() + " on " + label;
            }
            memory.setLastBooking(label);
            memory.setBookingSummary(appendBookingSummary(memory.getBookingSummary(), label));
        }
        memory.setInteractionCount(memory.getInteractionCount() + 1);
        memory.setUpdatedAt(Instant.now());
        return repository.save(memory);
    }

    static Map<String, String> parseFacts(String stored) {
        Map<String, String> facts = new LinkedHashMap<String, String>();
        if (stored == null) {
            return facts;
        }
        for (String line : stored.split("\n")) {
            int eq = line.indexOf('=');
            if (eq > 0) {
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                if (!key.isEmpty() && !value.isEmpty()) {
                    facts.put(key, value);
                }
            }
        }
        return facts;
    }

    static String writeFacts(Map<String, String> facts) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : facts.entrySet()) {
            // One fact per line; strip newlines so a value cannot forge new facts.
            String value = e.getValue().replace('\n', ' ').replace('\r', ' ').trim();
            if (value.length() > 200) {
                value = value.substring(0, 200);
            }
            sb.append(e.getKey()).append('=').append(value).append('\n');
        }
        return sb.toString();
    }

    private static void put(Map<String, String> facts, String key, String value) {
        // IC/payment/medical detail is never memorised, even if a lead field holds it.
        if (!blank(value) && !MemorySafety.unsafeForCustomerMemory(value)) {
            facts.put(key, value.trim());
        }
    }

    /** Drop sensitive facts (including legacy rows) before storing or prompting. */
    static Map<String, String> safeFacts(Map<String, String> facts) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (facts != null) {
            for (Map.Entry<String, String> e : facts.entrySet()) {
                if (e.getKey() != null && !blank(e.getValue())
                        && !MemorySafety.unsafeForCustomerMemory(e.getKey() + " " + e.getValue())) {
                    out.put(e.getKey(), MemorySafety.mask(e.getValue().trim()));
                }
            }
        }
        return out;
    }

    /** Keep at most the 5 newest distinct booking summary lines. */
    static String appendBookingSummary(String existing, String label) {
        List<String> lines = new ArrayList<String>();
        if (existing != null) {
            for (String line : existing.split("\n")) {
                if (!line.trim().isEmpty() && !lines.contains(line.trim())) {
                    lines.add(line.trim());
                }
            }
        }
        String clean = label == null ? "" : MemorySafety.mask(label.trim());
        if (!clean.isEmpty() && !lines.contains(clean)) {
            lines.add(clean);
        }
        while (lines.size() > 5) {
            lines.remove(0);
        }
        return String.join("\n", lines);
    }

    // ------------------------------------------------------------------
    // Staff view / edit / privacy controls (Chatbot profile)
    // ------------------------------------------------------------------

    /** Shared (merged-identity) memory row for staff, or null. Tenant-scoped. */
    @Transactional(readOnly = true)
    public CustomerMemory findForStaff(Tenant tenant, String waUser) {
        if (tenant == null || tenant.getId() == null || blank(waUser)) {
            return null;
        }
        return findShared(tenant, waUser, null);
    }

    public static Map<String, Object> view(Tenant tenant, String waUser, CustomerMemory memory) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant == null ? null : tenant.getCode());
        out.put("waUser", waUser);
        out.put("exists", Boolean.valueOf(memory != null));
        out.put("optOut", Boolean.valueOf(memory != null && Boolean.TRUE.equals(memory.getMemoryOptOut())));
        out.put("customerId", memory == null ? null : memory.getCustomerId());
        out.put("language", memory == null ? null : memory.getLanguage());
        Map<String, String> facts = memory == null
                ? new LinkedHashMap<String, String>() : safeFacts(parseFacts(memory.getFacts()));
        out.put("facts", facts);
        StringBuilder lines = new StringBuilder();
        for (Map.Entry<String, String> e : facts.entrySet()) {
            lines.append(e.getKey()).append("=").append(e.getValue()).append("\n");
        }
        out.put("factsText", lines.toString().trim());
        out.put("lastBooking", memory == null ? null : MemorySafety.mask(memory.getLastBooking()));
        out.put("bookingSummary", memory == null ? null : MemorySafety.mask(memory.getBookingSummary()));
        out.put("staffNote", memory == null ? null : memory.getStaffNote());
        out.put("interactionCount", memory == null ? 0 : memory.getInteractionCount());
        out.put("updatedAt", memory == null || memory.getUpdatedAt() == null
                ? null : memory.getUpdatedAt().toString());
        out.put("context", memory == null ? "" : contextBlock(memory));
        return out;
    }

    /**
     * Staff edit of the shared memory. Creates the row when absent (keyed by
     * this waUser, linked to the merged customer id when the lead has one).
     * Sensitive detail is rejected, not silently stored.
     */
    @Transactional
    public CustomerMemory staffSave(Tenant tenant, String waUser, String factsText, String language,
                                    String bookingSummary, String staffNote, Boolean optOut) {
        if (blank(waUser)) {
            throw new IllegalArgumentException("Customer is required.");
        }
        MemorySafety.requireSafeCustomerMemory(
                (factsText == null ? "" : factsText) + "\n" + (staffNote == null ? "" : staffNote));
        CustomerMemory memory = findShared(tenant, waUser, null);
        if (memory == null) {
            memory = new CustomerMemory();
            memory.setTenantId(tenant.getId());
            memory.setWaUser(waUser);
            if (leadRepository != null) {
                Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
                if (lead != null) {
                    memory.setCustomerId(lead.getCustomerId());
                }
            }
        }
        if (Boolean.TRUE.equals(optOut)) {
            return applyOptOut(memory);
        }
        memory.setMemoryOptOut(Boolean.FALSE);
        if (factsText != null) {
            memory.setFacts(writeFacts(safeFacts(parseFacts(factsText))));
        }
        if (language != null) {
            String lang = language.trim().toLowerCase(java.util.Locale.ROOT);
            memory.setLanguage(lang.isEmpty() ? null : clip(lang, 8));
        }
        if (bookingSummary != null) {
            MemorySafety.requireSafeCustomerMemory(bookingSummary);
            memory.setBookingSummary(clip(bookingSummary.trim(), 1000));
        }
        if (staffNote != null) {
            memory.setStaffNote(clip(staffNote.trim(), 500));
        }
        memory.setUpdatedAt(Instant.now());
        return repository.save(memory);
    }

    /** Opt-out clears remembered detail and stops future remembering for the identity. */
    @Transactional
    public CustomerMemory setOptOut(Tenant tenant, String waUser, boolean optOut) {
        if (blank(waUser)) {
            throw new IllegalArgumentException("Customer is required.");
        }
        CustomerMemory memory = findShared(tenant, waUser, null);
        if (memory == null) {
            memory = new CustomerMemory();
            memory.setTenantId(tenant.getId());
            memory.setWaUser(waUser);
            if (leadRepository != null) {
                Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
                if (lead != null) {
                    memory.setCustomerId(lead.getCustomerId());
                }
            }
        }
        if (optOut) {
            return applyOptOut(memory);
        }
        memory.setMemoryOptOut(Boolean.FALSE);
        memory.setUpdatedAt(Instant.now());
        return repository.save(memory);
    }

    private CustomerMemory applyOptOut(CustomerMemory memory) {
        memory.setMemoryOptOut(Boolean.TRUE);
        memory.setFacts("");
        memory.setLanguage(null);
        memory.setLastBooking(null);
        memory.setBookingSummary(null);
        memory.setStaffNote(null);
        memory.setUpdatedAt(Instant.now());
        return repository.save(memory);
    }

    /**
     * Privacy delete: removes every memory row for this merged identity in
     * this tenant (other tenants and the lead/conversation are untouched).
     * Returns rows deleted.
     */
    @Transactional
    public int deleteForStaff(Tenant tenant, String waUser) {
        if (blank(waUser)) {
            throw new IllegalArgumentException("Customer is required.");
        }
        Map<Long, CustomerMemory> rows = new LinkedHashMap<Long, CustomerMemory>();
        CustomerMemory shared = findShared(tenant, waUser, null);
        if (shared != null && shared.getId() != null) {
            rows.put(shared.getId(), shared);
        }
        Long customerId = shared == null ? null : shared.getCustomerId();
        if (customerId == null && leadRepository != null) {
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
            if (lead != null) {
                customerId = lead.getCustomerId();
            }
        }
        if (customerId != null) {
            List<CustomerMemory> byCustomer =
                    repository.findByTenantIdAndCustomerId(tenant.getId(), customerId);
            if (byCustomer != null) {
                for (CustomerMemory row : byCustomer) {
                    if (row.getId() != null) {
                        rows.put(row.getId(), row);
                    }
                }
            }
            if (leadRepository != null) {
                for (Lead sibling : leadRepository.findByTenantIdAndCustomerId(tenant.getId(), customerId)) {
                    repository.findByTenantIdAndWaUser(tenant.getId(), sibling.getWaUser())
                            .ifPresent(row -> rows.put(row.getId(), row));
                }
            }
        }
        repository.findByTenantIdAndWaUser(tenant.getId(), waUser)
                .ifPresent(row -> rows.put(row.getId(), row));
        for (CustomerMemory row : rows.values()) {
            repository.delete(row);
        }
        return rows.size();
    }

    private static String clip(String s, int max) {
        if (s == null) return null;
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
