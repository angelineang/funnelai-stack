package com.clinicbot.service;

import com.clinicbot.domain.CustomerIdentity;
import com.clinicbot.domain.CustomerMemory;
import com.clinicbot.domain.CustomerMergeAudit;
import com.clinicbot.domain.CustomerMergeDismissal;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LoyaltyCard;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.CustomerPayment;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.CustomerIdentityRepository;
import com.clinicbot.repository.CustomerPaymentRepository;
import com.clinicbot.repository.CustomerMemoryRepository;
import com.clinicbot.repository.CustomerMergeAuditRepository;
import com.clinicbot.repository.CustomerMergeDismissalRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.LoyaltyCardRepository;
import com.clinicbot.util.PhoneNumbers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cross-channel customer identity. One person may arrive as a Facebook lead,
 * a WhatsApp lead and an Instagram lead; each channel lead points at one
 * CustomerIdentity so the stamp card, bot memory, bookings and payments are
 * shared. Strong evidence (same canonical phone / email) auto-merges; weak
 * evidence (similar name) only ever produces a staff-confirmed suggestion.
 * Strictly tenant-scoped: merges never cross tenants.
 */
@Service
public class CustomerIdentityService {

    private final LeadRepository leadRepository;
    private final CustomerIdentityRepository customerRepository;
    private final CustomerMergeAuditRepository auditRepository;
    private final CustomerMergeDismissalRepository dismissalRepository;
    private final LoyaltyCardRepository loyaltyCardRepository;
    private final CustomerMemoryRepository memoryRepository;
    private final BookingRequestRepository bookingRepository;
    private final CustomerPaymentRepository paymentRepository;
    private final ChatLogRepository chatLogRepository;

    public CustomerIdentityService(LeadRepository leadRepository,
                                   CustomerIdentityRepository customerRepository,
                                   CustomerMergeAuditRepository auditRepository,
                                   CustomerMergeDismissalRepository dismissalRepository,
                                   LoyaltyCardRepository loyaltyCardRepository,
                                   CustomerMemoryRepository memoryRepository,
                                   BookingRequestRepository bookingRepository,
                                   CustomerPaymentRepository paymentRepository,
                                   ChatLogRepository chatLogRepository) {
        this.leadRepository = leadRepository;
        this.customerRepository = customerRepository;
        this.auditRepository = auditRepository;
        this.dismissalRepository = dismissalRepository;
        this.loyaltyCardRepository = loyaltyCardRepository;
        this.memoryRepository = memoryRepository;
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.chatLogRepository = chatLogRepository;
    }

    // ---------- identity assignment / backfill ----------

    /** Give the lead a customer if it has none; refresh known phone/name. */
    @Transactional
    public CustomerIdentity ensureCustomer(Lead lead) {
        if (lead == null || lead.getTenantId() == null) return null;
        CustomerIdentity customer = lead.getCustomerId() == null ? null
                : customerRepository.findById(lead.getCustomerId()).orElse(null);
        if (customer != null && !lead.getTenantId().equals(customer.getTenantId())) {
            customer = null; // never trust a cross-tenant pointer
        }
        if (customer == null) {
            customer = new CustomerIdentity();
            customer.setTenantId(lead.getTenantId());
            customer.setPrimaryLeadId(lead.getId());
            customer = customerRepository.save(customer);
            lead.setCustomerId(customer.getId());
            leadRepository.save(lead);
        }
        boolean dirty = false;
        String phone = phoneOf(lead);
        if (phone != null && customer.getPhone() == null) { customer.setPhone(phone); dirty = true; }
        if (blank(customer.getDisplayName()) && !blank(lead.getName())
                && !"Unknown customer".equalsIgnoreCase(lead.getName().trim())) {
            customer.setDisplayName(lead.getName().trim()); dirty = true;
        }
        if (customer.getPrimaryLeadId() == null) { customer.setPrimaryLeadId(lead.getId()); dirty = true; }
        if (dirty) { customer.setUpdatedAt(Instant.now()); customerRepository.save(customer); }
        return customer;
    }

    /** One customer per existing lead, then strong-match auto-merge scan.
     *  Idempotent; safe on old DBs (new nullable column + new tables). */
    @Transactional
    public Map<String, Object> backfill(Tenant tenant) {
        List<Lead> leads = leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        int created = 0;
        for (Lead lead : leads) {
            if (lead.getCustomerId() == null) { ensureCustomer(lead); created++; }
        }
        int merged = strongMatchScan(tenant);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("leads", Integer.valueOf(leads.size()));
        out.put("customersCreated", Integer.valueOf(created));
        out.put("autoMerged", Integer.valueOf(merged));
        return out;
    }

    /** Auto-merge leads sharing a canonical phone or email. Returns merges. */
    @Transactional
    public int strongMatchScan(Tenant tenant) {
        List<Lead> leads = leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        int merges = 0;
        // Same external person id under different lead keys is the same
        // person, not a suggestion: Messenger PSID lead + fb-comment:{psid}
        // lead, IG DM lead (username known) + ig-comment:{username} lead,
        // or exact duplicate waUser rows from a sync race.
        Map<String, Lead> byExternal = new HashMap<String, Lead>();
        for (Lead lead : leads) {
            ensureCustomer(lead);
            String key = externalKey(lead);
            if (key == null) continue;
            Lead first = byExternal.get(key);
            if (first == null) { byExternal.put(key, lead); continue; }
            Lead freshFirst = leadRepository.findById(first.getId()).orElse(first);
            Lead freshLead = leadRepository.findById(lead.getId()).orElse(lead);
            if (!freshFirst.getCustomerId().equals(freshLead.getCustomerId())) {
                mergeLeads(tenant, freshFirst, freshLead, "auto-strong", "same external id");
                merges++;
                byExternal.put(key, leadRepository.findById(freshFirst.getId()).orElse(freshFirst));
            }
        }
        Map<String, Lead> byPhone = new HashMap<String, Lead>();
        for (Lead lead : leads) {
            ensureCustomer(lead);
            String phone = phoneOf(lead);
            if (phone == null) continue;
            Lead first = byPhone.get(phone);
            if (first == null) { byPhone.put(phone, lead); continue; }
            if (!first.getCustomerId().equals(lead.getCustomerId())) {
                mergeLeads(tenant, first, lead, "auto-strong", "same phone " + maskPhone(phone));
                merges++;
                // Keep the surviving lead as the phone anchor.
                byPhone.put(phone, leadRepository.findById(first.getId()).orElse(first));
            }
        }
        return merges;
    }

    /** Canonical phone for a lead: captured phone, else WhatsApp number key. */
    static String phoneOf(Lead lead) {
        if (lead == null) return null;
        String phone = PhoneNumbers.canonical(lead.getPhone());
        if (phone != null) return phone;
        String channel = lead.getChannel() == null ? "" : lead.getChannel().trim().toLowerCase();
        if (channel.isEmpty() || "whatsapp".equals(channel)) {
            return PhoneNumbers.canonical(lead.getWaUser());
        }
        return null;
    }

    /** Person-level external id, normalised across lead-key prefixes.
     *  fb-lead:{id} is a form-submission id, not a person id, so it never
     *  auto-merges. Returns null when no person id is known. */
    static String externalKey(Lead lead) {
        if (lead == null) return null;
        String channel = lead.getChannel() == null ? "" : lead.getChannel().trim().toLowerCase();
        String wa = lead.getWaUser() == null ? "" : lead.getWaUser().trim();
        if ("facebook".equals(channel)) {
            if (wa.startsWith("fb-comment:")) wa = wa.substring("fb-comment:".length());
            if (wa.isEmpty() || wa.startsWith("fb-lead:")) return null;
            return "facebook:" + wa;
        }
        if ("instagram".equals(channel)) {
            if (wa.startsWith("ig-comment:")) {
                return "instagram-user:" + wa.substring("ig-comment:".length()).toLowerCase();
            }
            // IG DM leads carry "@username" as name when Graph gives no
            // display name; that username is the person id comment leads use.
            if (!blank(lead.getName()) && lead.getName().trim().startsWith("@")) {
                return "instagram-user:" + lead.getName().trim().substring(1).toLowerCase();
            }
            return wa.isEmpty() ? null : "instagram:" + wa;
        }
        return wa.isEmpty() ? null : channel + ":" + wa;
    }

    static String maskPhone(String phone) {
        if (phone == null || phone.length() < 4) return "***";
        return "***" + phone.substring(phone.length() - 4);
    }

    // ---------- merge / unmerge ----------


    /** Read-only preview for the manual merge confirm pop-out. Tenant-scoped;
     *  self / already-linked pairs report canMerge=false instead of merging. */
    @Transactional
    public Map<String, Object> mergePreview(Tenant tenant, Long leadId, List<Long> otherLeadIds) {
        Lead primary = requireLead(tenant, leadId);
        ensureCustomer(primary);
        List<Lead> others = new ArrayList<Lead>();
        Set<Long> seen = new HashSet<Long>();
        if (otherLeadIds != null) {
            for (Long id : otherLeadIds) {
                if (id == null || id.equals(leadId) || !seen.add(id)) continue;
                Lead other = requireLead(tenant, id);
                ensureCustomer(other);
                others.add(other);
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("primary", customerSummary(tenant, primary));
        List<Map<String, Object>> secondary = new ArrayList<Map<String, Object>>();
        Set<Long> secondaryCustomers = new HashSet<Long>();
        boolean alreadyLinked = false;
        for (Lead other : others) {
            if (primary.getCustomerId().equals(other.getCustomerId())) { alreadyLinked = true; continue; }
            if (secondaryCustomers.add(other.getCustomerId())) {
                secondary.add(customerSummary(tenant, other));
            }
        }
        out.put("secondary", secondary);
        out.put("alreadyLinked", Boolean.valueOf(alreadyLinked && secondary.isEmpty()));
        out.put("canMerge", Boolean.valueOf(!secondary.isEmpty()));
        if (others.isEmpty()) out.put("reason", "Choose a different customer to merge.");
        else if (secondary.isEmpty()) out.put("reason", "These accounts are already linked as one person.");
        return out;
    }

    private Map<String, Object> customerSummary(Tenant tenant, Lead anchor) {
        ensureCustomer(anchor);
        List<Lead> leads = leadRepository.findByTenantIdAndCustomerId(tenant.getId(), anchor.getCustomerId());
        if (leads.isEmpty()) leads.add(anchor);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        List<String> channels = new ArrayList<String>();
        List<Long> leadIds = new ArrayList<Long>();
        String phone = null;
        int stamps = 0;
        long messages = 0L;
        long payments = 0L;
        long paidSen = 0L;
        Instant last = null;
        for (Lead lead : leads) {
            rows.add(leadRow(lead));
            leadIds.add(lead.getId());
            String channel = rowChannel(lead);
            if (!channels.contains(channel)) channels.add(channel);
            if (phone == null) phone = phoneOf(lead);
            if (lead.getLoyaltyStamps() != null) stamps = Math.max(stamps, lead.getLoyaltyStamps().intValue());
            if (lead.getWaUser() != null) messages += chatLogRepository.countByTenantIdAndWaUser(tenant.getId(), lead.getWaUser());
            for (CustomerPayment payment : paymentRepository.findByTenantIdAndLeadIdOrderByCreatedAtDesc(tenant.getId(), lead.getId())) {
                payments++;
                if (CustomerPayment.PAID.equals(payment.getStatus())) paidSen += payment.getAmountSen();
            }
            if (lead.getLastMessageAt() != null && (last == null || lead.getLastMessageAt().isAfter(last))) last = lead.getLastMessageAt();
        }
        long bookings = leadIds.isEmpty() ? 0L
                : bookingRepository.countByTenantIdAndLeadIdInAndStatusNotIn(
                        tenant.getId(), leadIds, Collections.<String>emptyList());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("leadId", anchor.getId());
        out.put("customerId", anchor.getCustomerId());
        out.put("name", anchor.getName());
        out.put("username", anchor.getWaUsername());
        out.put("phone", phone);
        out.put("channels", channels);
        out.put("accounts", Integer.valueOf(leads.size()));
        out.put("leads", rows);
        out.put("messages", Long.valueOf(messages));
        out.put("bookings", Long.valueOf(bookings));
        out.put("payments", Long.valueOf(payments));
        out.put("paidSen", Long.valueOf(paidSen));
        out.put("loyaltyStamps", Integer.valueOf(stamps));
        out.put("lastMessageAt", last);
        return out;
    }

    @Transactional
    public Map<String, Object> mergeByLeadIds(Tenant tenant, Long leadId, Long otherLeadId, String kind) {
        Lead a = requireLead(tenant, leadId);
        Lead b = requireLead(tenant, otherLeadId);
        if (a.getId().equals(b.getId())) throw new IllegalArgumentException("Choose a different customer to merge.");
        ensureCustomer(a); ensureCustomer(b);
        if (a.getCustomerId().equals(b.getCustomerId())) {
            return view(tenant, a);
        }
        mergeLeads(tenant, a, b, kind == null ? "manual" : kind, "staff confirmed");
        return view(tenant, leadRepository.findById(a.getId()).orElse(a));
    }

    /** Merge every listed lead's customer into leadId's customer (Merge all). */
    @Transactional
    public Map<String, Object> mergeMany(Tenant tenant, Long leadId, List<Long> otherLeadIds) {
        Lead a = requireLead(tenant, leadId);
        if (otherLeadIds != null) {
            for (Long otherId : otherLeadIds) {
                if (otherId == null || otherId.equals(leadId)) continue;
                Lead b = requireLead(tenant, otherId);
                Lead freshA = leadRepository.findById(a.getId()).orElse(a);
                ensureCustomer(freshA); ensureCustomer(b);
                if (!freshA.getCustomerId().equals(b.getCustomerId())) {
                    mergeLeads(tenant, freshA, b, "manual", "staff confirmed merge all");
                }
            }
        }
        return view(tenant, leadRepository.findById(a.getId()).orElse(a));
    }

    /** Move every lead of source customer into target; consolidate stamps. */
    @Transactional
    public CustomerMergeAudit mergeLeads(Tenant tenant, Lead targetLead, Lead sourceLead, String kind, String reason) {
        CustomerIdentity target = ensureCustomer(targetLead);
        CustomerIdentity source = ensureCustomer(sourceLead);
        if (target.getId().equals(source.getId())) return null;
        if (!tenant.getId().equals(target.getTenantId()) || !tenant.getId().equals(source.getTenantId())) {
            throw new IllegalArgumentException("Customers belong to different companies.");
        }
        List<Lead> moving = leadRepository.findByTenantIdAndCustomerId(tenant.getId(), source.getId());
        // Primary = lowest lead id across both, matching LoyaltyService.
        Lead primary = primaryLead(tenant, target);
        for (Lead l : moving) {
            if (l.getId().longValue() < primary.getId().longValue()) primary = l;
        }
        target.setPrimaryLeadId(primary.getId());

        CustomerMergeAudit audit = new CustomerMergeAudit();
        audit.setTenantId(tenant.getId());
        audit.setSourceCustomerId(source.getId());
        audit.setTargetCustomerId(target.getId());
        audit.setKind(kind);
        audit.setReason(reason);

        StringBuilder movedIds = new StringBuilder();
        StringBuilder leadStamps = new StringBuilder();
        for (Lead lead : moving) {
            if (movedIds.length() > 0) movedIds.append(',');
            movedIds.append(lead.getId());
            leadStamps.append(lead.getId()).append('|')
                    .append(lead.getLoyaltyStamps() == null ? 0 : lead.getLoyaltyStamps().intValue()).append('\n');
        }
        audit.setMovedLeadIds(movedIds.toString());
        audit.setLeadStampSnapshot(leadStamps.toString());
        audit.setStampSnapshot(consolidateStamps(tenant, primary, moving));
        audit = auditRepository.save(audit);

        for (Lead lead : moving) {
            lead.setCustomerId(target.getId());
            leadRepository.save(lead);
        }
        mergeMemory(tenant, primary, moving);
        if (target.getPhone() == null) target.setPhone(source.getPhone());
        if (target.getEmail() == null) target.setEmail(source.getEmail());
        if (blank(target.getDisplayName())) target.setDisplayName(source.getDisplayName());
        target.setUpdatedAt(Instant.now());
        customerRepository.save(target);
        // Source identity stays as an empty shell so Unmerge can restore it.
        return audit;
    }

    /** Sum stamp cards per program+month onto the primary lead's card.
     *  Returns the pre-merge snapshot for Unmerge. Redeemed/expired history
     *  rows keep their status; only active balances combine. */
    private String consolidateStamps(Tenant tenant, Lead primary, List<Lead> moving) {
        StringBuilder snapshot = new StringBuilder();
        Set<String> waUsers = new HashSet<String>();
        waUsers.add(primary.getWaUser());
        for (Lead lead : moving) waUsers.add(lead.getWaUser());
        List<LoyaltyCard> cards = loyaltyCardRepository.findByTenantIdAndWaUserIn(tenant.getId(), waUsers);
        Map<String, LoyaltyCard> primaryCards = new HashMap<String, LoyaltyCard>();
        for (LoyaltyCard card : cards) {
            snapshot.append(card.getId()).append('|').append(card.getWaUser()).append('|')
                    .append(card.getProgramId()).append('|').append(card.getYearMonth()).append('|')
                    .append(card.getStamps()).append('|')
                    .append(card.getStatus() == null ? "" : card.getStatus()).append('\n');
            if (primary.getWaUser().equals(card.getWaUser()) && isActive(card)) {
                primaryCards.put(card.getProgramId() + "|" + card.getYearMonth(), card);
            }
        }
        int primaryTotal = primary.getLoyaltyStamps() == null ? 0 : primary.getLoyaltyStamps().intValue();
        for (LoyaltyCard card : cards) {
            if (primary.getWaUser().equals(card.getWaUser()) || !isActive(card) || card.getStamps() <= 0) continue;
            String key = card.getProgramId() + "|" + card.getYearMonth();
            LoyaltyCard into = primaryCards.get(key);
            if (into == null) {
                // No primary card for this program/month: re-key this card to
                // the primary lead so it becomes the one shared card.
                card.setWaUser(primary.getWaUser());
                card.setCustomerId(primary.getCustomerId());
                loyaltyCardRepository.save(card);
                primaryCards.put(key, card);
            } else {
                int moved = card.getStamps();
                into.setStamps(into.getStamps() + moved);
                into.setCustomerId(primary.getCustomerId());
                loyaltyCardRepository.save(into);
                card.setStamps(0);
                card.setStatus("merged");
                loyaltyCardRepository.save(card);
                primaryTotal += moved;
                continue;
            }
            primaryTotal += card.getStamps();
        }
        for (LoyaltyCard card : cards) {
            if (card.getCustomerId() == null) {
                card.setCustomerId(primary.getCustomerId());
                loyaltyCardRepository.save(card);
            }
        }
        primary.setLoyaltyStamps(Integer.valueOf(primaryTotal));
        leadRepository.save(primary);
        return snapshot.toString();
    }

    private static boolean isActive(LoyaltyCard card) {
        String s = card.getStatus();
        return s == null || s.trim().isEmpty() || "active".equals(s);
    }

    private void mergeMemory(Tenant tenant, Lead primary, List<Lead> moving) {
        CustomerMemory into = memoryRepository.findByTenantIdAndWaUser(tenant.getId(), primary.getWaUser()).orElse(null);
        for (Lead lead : moving) {
            if (primary.getWaUser().equals(lead.getWaUser())) continue;
            CustomerMemory from = memoryRepository.findByTenantIdAndWaUser(tenant.getId(), lead.getWaUser()).orElse(null);
            if (from == null) continue;
            if (into == null) {
                from.setWaUser(primary.getWaUser());
                from.setCustomerId(primary.getCustomerId());
                into = memoryRepository.save(from);
                continue;
            }
            Map<String, String> facts = CustomerMemoryService.parseFacts(into.getFacts());
            for (Map.Entry<String, String> e : CustomerMemoryService.parseFacts(from.getFacts()).entrySet()) {
                if (!facts.containsKey(e.getKey())) facts.put(e.getKey(), e.getValue());
            }
            into.setFacts(CustomerMemoryService.writeFacts(facts));
            if (blank(into.getLanguage())) into.setLanguage(from.getLanguage());
            if (blank(into.getLastBooking())) into.setLastBooking(from.getLastBooking());
            into.setInteractionCount(into.getInteractionCount() + from.getInteractionCount());
            into.setCustomerId(primary.getCustomerId());
            into.setUpdatedAt(Instant.now());
            memoryRepository.save(into);
            memoryRepository.delete(from);
        }
        if (into != null && into.getCustomerId() == null) {
            into.setCustomerId(primary.getCustomerId());
            memoryRepository.save(into);
        }
    }

    @Transactional
    public Map<String, Object> unmerge(Tenant tenant, Long auditId, Long leadId) {
        CustomerMergeAudit audit = null;
        if (auditId != null) {
            audit = auditRepository.findById(auditId).orElse(null);
        } else if (leadId != null) {
            Lead lead = requireLead(tenant, leadId);
            ensureCustomer(lead);
            List<CustomerMergeAudit> audits = auditRepository
                    .findByTenantIdAndTargetCustomerIdAndUndoneAtIsNullOrderByIdDesc(tenant.getId(), lead.getCustomerId());
            if (!audits.isEmpty()) audit = audits.get(0);
        }
        if (audit == null || !tenant.getId().equals(audit.getTenantId()) || audit.getUndoneAt() != null) {
            throw new IllegalArgumentException("No merge to undo for this customer.");
        }
        // Restore stamp cards from snapshot.
        if (audit.getStampSnapshot() != null) {
            for (String line : audit.getStampSnapshot().split("\n")) {
                String[] f = line.split("\\|", -1);
                if (f.length < 6) continue;
                LoyaltyCard card = loyaltyCardRepository.findById(Long.valueOf(f[0])).orElse(null);
                if (card == null || !tenant.getId().equals(card.getTenantId())) continue;
                card.setWaUser(f[1]);
                card.setStamps(Integer.parseInt(f[4]));
                card.setStatus(f[5].isEmpty() ? null : f[5]);
                loyaltyCardRepository.save(card);
            }
        }
        if (audit.getLeadStampSnapshot() != null) {
            for (String line : audit.getLeadStampSnapshot().split("\n")) {
                String[] f = line.split("\\|", -1);
                if (f.length < 2) continue;
                Lead lead = leadRepository.findById(Long.valueOf(f[0])).orElse(null);
                if (lead != null && tenant.getId().equals(lead.getTenantId())) {
                    lead.setLoyaltyStamps(Integer.valueOf(f[1]));
                    leadRepository.save(lead);
                }
            }
        }
        Long restoreCustomerId = audit.getSourceCustomerId();
        if (restoreCustomerId == null || !customerRepository.existsById(restoreCustomerId)) {
            CustomerIdentity restored = new CustomerIdentity();
            restored.setTenantId(tenant.getId());
            restoreCustomerId = customerRepository.save(restored).getId();
        }
        Lead firstRestored = null;
        if (audit.getMovedLeadIds() != null) {
            for (String id : audit.getMovedLeadIds().split(",")) {
                if (id.trim().isEmpty()) continue;
                Lead lead = leadRepository.findById(Long.valueOf(id.trim())).orElse(null);
                if (lead != null && tenant.getId().equals(lead.getTenantId())) {
                    lead.setCustomerId(restoreCustomerId);
                    leadRepository.save(lead);
                    if (firstRestored == null) firstRestored = lead;
                }
            }
        }
        audit.setUndoneAt(Instant.now());
        auditRepository.save(audit);
        return firstRestored == null ? new LinkedHashMap<String, Object>() : view(tenant, firstRestored);
    }

    // ---------- suggestions (weak match, never auto) ----------

    @Transactional
    public List<Map<String, Object>> suggestions(Tenant tenant, Lead lead) {
        ensureCustomer(lead);
        Set<String> dismissed = new HashSet<String>();
        for (CustomerMergeDismissal d : dismissalRepository.findByTenantId(tenant.getId())) {
            dismissed.add(pairKey(d.getLeadAId(), d.getLeadBId()));
        }
        // One banner per distinct person, not per lead: the same person can
        // hold several leads (Messenger + comment + Lead Ads + a second
        // WhatsApp number), and each used to raise its own identical banner.
        Map<String, Map<String, Object>> groups = new LinkedHashMap<String, Map<String, Object>>();
        for (Lead other : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (other.getId().equals(lead.getId())) continue;
            ensureCustomer(other);
            if (lead.getCustomerId().equals(other.getCustomerId())) continue;
            if (dismissed.contains(pairKey(lead.getId(), other.getId()))) continue;
            String reason = weakReason(lead, other);
            if (reason == null) continue;
            String key = suggestionGroupKey(other);
            Map<String, Object> row = groups.get(key);
            if (row == null) {
                if (groups.size() >= 5) continue;
                row = leadRow(other);
                row.put("reason", reason);
                row.put("leadIds", new ArrayList<Long>());
                row.put("channels", new ArrayList<String>());
                groups.put(key, row);
            }
            @SuppressWarnings("unchecked")
            List<Long> ids = (List<Long>) row.get("leadIds");
            if (!ids.contains(other.getId())) ids.add(other.getId());
            @SuppressWarnings("unchecked")
            List<String> channels = (List<String>) row.get("channels");
            String channel = String.valueOf(rowChannel(other));
            if (!channels.contains(channel)) channels.add(channel);
            row.put("count", Integer.valueOf(ids.size()));
        }
        return new ArrayList<Map<String, Object>>(groups.values());
    }

    /** Group key for suggestions/search: same normalised name = one banner. */
    static String suggestionGroupKey(Lead lead) {
        String name = normName(lead.getName());
        if (!name.isEmpty()) return "name:" + name;
        if (!blank(lead.getWaUsername())) return "user:" + lead.getWaUsername().trim().toLowerCase();
        return "lead:" + lead.getId();
    }

    private static String rowChannel(Lead lead) {
        return lead.getChannel() == null || lead.getChannel().trim().isEmpty()
                ? "whatsapp" : lead.getChannel().trim().toLowerCase();
    }

    /** Weak evidence only. Strong phone/email is handled by auto-merge. */
    static String weakReason(Lead a, Lead b) {
        String na = normName(a.getName());
        String nb = normName(b.getName());
        if (na.isEmpty() || nb.isEmpty()) return null;
        if (na.equals(nb)) return "same name";
        String[] pa = na.split(" ");
        String[] pb = nb.split(" ");
        // Darryl vs Darryl Lim: one name is the other's first name.
        if (pa.length == 1 && pb.length > 1 && pa[0].equals(pb[0])) return "similar name";
        if (pb.length == 1 && pa.length > 1 && pb[0].equals(pa[0])) return "similar name";
        if (pa.length > 1 && pb.length > 1 && pa[0].equals(pb[0])
                && !blank(a.getInterestTreatment())
                && a.getInterestTreatment().equalsIgnoreCase(b.getInterestTreatment() == null ? "" : b.getInterestTreatment())) {
            return "similar name and interest";
        }
        return null;
    }

    static String normName(String name) {
        if (name == null) return "";
        String n = name.trim().toLowerCase().replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        return "unknown customer".equals(n) ? "" : n;
    }

    @Transactional
    public void dismiss(Tenant tenant, Long leadId, Long otherLeadId) {
        requireLead(tenant, leadId);
        requireLead(tenant, otherLeadId);
        long a = Math.min(leadId.longValue(), otherLeadId.longValue());
        long b = Math.max(leadId.longValue(), otherLeadId.longValue());
        for (CustomerMergeDismissal d : dismissalRepository.findByTenantId(tenant.getId())) {
            if (d.getLeadAId().longValue() == a && d.getLeadBId().longValue() == b) return;
        }
        CustomerMergeDismissal d = new CustomerMergeDismissal();
        d.setTenantId(tenant.getId());
        d.setLeadAId(Long.valueOf(a));
        d.setLeadBId(Long.valueOf(b));
        dismissalRepository.save(d);
    }

    /** Dismiss a whole suggestion group so no duplicate banner returns. */
    @Transactional
    public void dismissMany(Tenant tenant, Long leadId, List<Long> otherLeadIds) {
        if (otherLeadIds == null) return;
        for (Long otherId : otherLeadIds) {
            if (otherId != null && !otherId.equals(leadId)) dismiss(tenant, leadId, otherId);
        }
    }

    private static String pairKey(Long a, Long b) {
        return Math.min(a.longValue(), b.longValue()) + ":" + Math.max(a.longValue(), b.longValue());
    }

    // ---------- views / search ----------

    @Transactional
    public Map<String, Object> view(Tenant tenant, Lead lead) {
        CustomerIdentity customer = ensureCustomer(lead);
        List<Lead> leads = leadRepository.findByTenantIdAndCustomerId(tenant.getId(), customer.getId());
        Collections.sort(leads, new Comparator<Lead>() {
            public int compare(Lead x, Lead y) { return x.getId().compareTo(y.getId()); }
        });
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        int stamps = 0;
        for (Lead l : leads) {
            rows.add(leadRow(l));
            if (l.getLoyaltyStamps() != null) stamps = Math.max(stamps, l.getLoyaltyStamps().intValue());
        }
        List<CustomerMergeAudit> audits = auditRepository
                .findByTenantIdAndTargetCustomerIdAndUndoneAtIsNullOrderByIdDesc(tenant.getId(), customer.getId());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("customerId", customer.getId());
        out.put("displayName", customer.getDisplayName());
        out.put("phone", customer.getPhone());
        out.put("primaryLeadId", customer.getPrimaryLeadId());
        out.put("leads", rows);
        out.put("merged", Boolean.valueOf(leads.size() > 1));
        out.put("loyaltyStamps", Integer.valueOf(stamps));
        out.put("lastMergeAuditId", audits.isEmpty() ? null : audits.get(0).getId());
        out.put("suggestions", suggestions(tenant, lead));
        return out;
    }

    @Transactional
    public List<Map<String, Object>> search(Tenant tenant, String query, Long excludeLeadId) {
        String q = query == null ? "" : query.trim().toLowerCase();
        Long excludeCustomerId = null;
        if (excludeLeadId != null) {
            Lead excluded = leadRepository.findById(excludeLeadId).orElse(null);
            if (excluded != null && tenant.getId().equals(excluded.getTenantId())) {
                ensureCustomer(excluded);
                excludeCustomerId = excluded.getCustomerId();
            }
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        Map<String, Map<String, Object>> byGroup = new LinkedHashMap<String, Map<String, Object>>();
        for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (excludeLeadId != null && excludeLeadId.equals(lead.getId())) continue;
            ensureCustomer(lead);
            // Already linked to the selected person: not a merge candidate.
            if (excludeCustomerId != null && excludeCustomerId.equals(lead.getCustomerId())) continue;
            String hay = ((lead.getName() == null ? "" : lead.getName()) + " "
                    + (lead.getPhone() == null ? "" : lead.getPhone()) + " "
                    + (lead.getWaUsername() == null ? "" : lead.getWaUsername())).toLowerCase();
            if (!q.isEmpty() && !hay.contains(q)) continue;
            String key = suggestionGroupKey(lead) + "|" + rowChannel(lead);
            Map<String, Object> existing = byGroup.get(key);
            if (existing != null) {
                @SuppressWarnings("unchecked")
                List<Long> ids = (List<Long>) existing.get("leadIds");
                if (!ids.contains(lead.getId())) ids.add(lead.getId());
                existing.put("count", Integer.valueOf(ids.size()));
                continue;
            }
            if (out.size() >= 20) break;
            Map<String, Object> row = leadRow(lead);
            List<Long> ids = new ArrayList<Long>();
            ids.add(lead.getId());
            row.put("leadIds", ids);
            row.put("count", Integer.valueOf(1));
            byGroup.put(key, row);
            out.add(row);
        }
        return out;
    }

    static Map<String, Object> leadRow(Lead lead) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("leadId", lead.getId());
        row.put("customerId", lead.getCustomerId());
        row.put("name", lead.getName());
        row.put("channel", lead.getChannel() == null || lead.getChannel().trim().isEmpty()
                ? "whatsapp" : lead.getChannel().trim().toLowerCase());
        row.put("waUser", lead.getWaUser());
        row.put("username", lead.getWaUsername());
        row.put("phone", lead.getPhone());
        row.put("lastMessageAt", lead.getLastMessageAt());
        return row;
    }

    public Lead primaryLead(Tenant tenant, CustomerIdentity customer) {
        if (customer.getPrimaryLeadId() != null) {
            Lead primary = leadRepository.findById(customer.getPrimaryLeadId()).orElse(null);
            if (primary != null && tenant.getId().equals(primary.getTenantId())) return primary;
        }
        List<Lead> leads = leadRepository.findByTenantIdAndCustomerId(tenant.getId(), customer.getId());
        if (!leads.isEmpty()) return leads.get(0);
        throw new IllegalArgumentException("Customer has no conversation.");
    }

    public Lead requireLead(Tenant tenant, Long leadId) {
        if (leadId == null) throw new IllegalArgumentException("leadId is required");
        Lead lead = leadRepository.findById(leadId).orElse(null);
        if (lead == null || !tenant.getId().equals(lead.getTenantId())) {
            throw new IllegalArgumentException("Customer not found in this company.");
        }
        return lead;
    }

    static boolean blank(String s) { return s == null || s.trim().isEmpty(); }
}
