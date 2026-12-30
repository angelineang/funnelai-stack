package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.CustomerMemory;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CustomerMemoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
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
        if (memory == null) {
            return "";
        }
        return contextBlock(memory);
    }

    static String contextBlock(CustomerMemory memory) {
        Map<String, String> facts = parseFacts(memory.getFacts());
        if (facts.isEmpty() && blank(memory.getLastBooking()) && blank(memory.getLanguage())) {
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
            sb.append("- Last booking: ").append(memory.getLastBooking()).append("\n");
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
        memory.setFacts(writeFacts(facts));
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
        if (!blank(value)) {
            facts.put(key, value.trim());
        }
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
