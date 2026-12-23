package com.clinicbot.config;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.LeadType;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Backfills chat rows written with wa_user null/blank (identity capture was
 * not enforced, so the conversation existed in CRM data but no inbox/session
 * query could find it — Darryl's WhatsApp chat).
 *
 * Link rule, in order: system rows get a system identity; rows whose text
 * states a name ("I'm Darryl") link to the tenant's unique lead with that
 * name; anything else links to a recovered "orphan:{name}" lead so the chat
 * is visible in CRM + Chatbot instead of disappearing. Idempotent: only
 * null/blank rows are touched, so restarts are no-ops once clean.
 */
@Component
public class OrphanChatIdentityRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(OrphanChatIdentityRunner.class);

    private final ChatLogRepository chatLogRepository;
    private final LeadRepository leadRepository;
    private final com.clinicbot.service.RecoveredChatMergeService mergeService;

    public OrphanChatIdentityRunner(ChatLogRepository chatLogRepository,
                                    LeadRepository leadRepository,
                                    com.clinicbot.service.RecoveredChatMergeService mergeService) {
        this.chatLogRepository = chatLogRepository;
        this.leadRepository = leadRepository;
        this.mergeService = mergeService;
    }

    @Override
    @Transactional
    public void run(String... args) {
        try {
            int linked = backfill();
            if (linked > 0) {
                log.info("Orphan chat identity backfill linked {} row(s).", linked);
            }
            // Recovered threads from an earlier boot (e.g. Darryl shown as
            // "Unknown customer") merge into the real lead once the stated
            // name / @username matches it uniquely.
            int merged = mergeService.mergeAllRecovered();
            if (merged > 0) {
                log.info("Recovered chat merge folded {} thread(s) into CRM leads.", merged);
            }
        } catch (RuntimeException ex) {
            log.warn("Orphan chat identity backfill skipped: {}", ex.getMessage());
        }
    }

    int backfill() {
        List<ChatLog> orphans = chatLogRepository.findOrphanIdentityRows();
        if (orphans.isEmpty()) {
            return 0;
        }
        // Group by tenant + stated name so one conversation stays together.
        Map<String, List<ChatLog>> groups = new LinkedHashMap<String, List<ChatLog>>();
        for (ChatLog row : orphans) {
            if (isSystemRow(row)) {
                row.setWaUser("system:funnel-strategy");
                chatLogRepository.save(row);
                continue;
            }
            String name = statedName(row.getQuestion());
            String key = row.getTenantId() + "|" + (name == null ? "" : name.toLowerCase(Locale.ROOT));
            List<ChatLog> group = groups.get(key);
            if (group == null) {
                group = new ArrayList<ChatLog>();
                groups.put(key, group);
            }
            group.add(row);
        }
        // Unnamed rows ("Hi", "interested in promo") belong to the same
        // conversation as the named rows around them: when a tenant has
        // exactly one named group in this batch, fold the unnamed group
        // into it instead of creating a separate "Unknown customer".
        List<String> unnamedKeys = new ArrayList<String>();
        for (String key : groups.keySet()) {
            if (key.endsWith("|")) {
                unnamedKeys.add(key);
            }
        }
        for (String unnamedKey : unnamedKeys) {
            String tenantPrefix = unnamedKey.substring(0, unnamedKey.length() - 1);
            String namedKey = null;
            int namedCount = 0;
            for (String key : groups.keySet()) {
                if (key.startsWith(tenantPrefix) && !key.equals(unnamedKey)) {
                    namedKey = key;
                    namedCount++;
                }
            }
            if (namedCount == 1 && namedKey != null) {
                groups.get(namedKey).addAll(groups.remove(unnamedKey));
            }
        }
        int linked = 0;
        for (List<ChatLog> group : groups.values()) {
            Long tenantId = group.get(0).getTenantId();
            String name = null;
            for (ChatLog row : group) {
                name = statedName(row.getQuestion());
                if (name != null) {
                    break;
                }
            }
            Lead lead = matchLead(tenantId, name);
            if (lead == null) {
                lead = recoveredLead(tenantId, name);
            } else if (lead.getWaUser() == null || lead.getWaUser().trim().isEmpty()) {
                // Real lead without a session key yet: adopt the recovered
                // key so the thread and the lead stay one conversation.
                lead.setWaUser("orphan:" + name.trim().toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-z0-9]+", "-"));
                leadRepository.save(lead);
            }
            Instant latest = lead.getLastMessageAt();
            for (ChatLog row : group) {
                row.setWaUser(lead.getWaUser());
                chatLogRepository.save(row);
                linked++;
                if (row.getCreatedAt() != null
                        && (latest == null || row.getCreatedAt().isAfter(latest))) {
                    latest = row.getCreatedAt();
                }
            }
            if (latest != null) {
                lead.setLastMessageAt(latest);
                leadRepository.save(lead);
            }
        }
        return linked;
    }

    private boolean isSystemRow(ChatLog row) {
        return "funnel_strategy".equals(row.getIntent())
                || (row.getQuestion() != null
                    && row.getQuestion().startsWith("Funnel Builder strategy"));
    }

    /** Unique tenant lead whose name matches the stated name, else null. */
    private Lead matchLead(Long tenantId, String statedName) {
        if (statedName == null) {
            return null;
        }
        String wanted = statedName.trim().toLowerCase(Locale.ROOT);
        String wantedFirst = wanted.split("\\s+")[0];
        Lead exact = null;
        Lead firstOnly = null;
        int firstCount = 0;
        for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenantId)) {
            // Orphan rows are WhatsApp rows: never link them to a Facebook/
            // Instagram lead with the same first name (Darryl Lim), or the
            // thread disappears into the Messenger session.
            if (lead.getName() == null
                    || !com.clinicbot.service.RecoveredChatMergeService.isWhatsAppLead(lead)
                    || (lead.getWaUser() != null && lead.getWaUser().startsWith("orphan:"))) {
                continue;
            }
            String leadName = lead.getName().trim().toLowerCase(Locale.ROOT);
            if (leadName.equals(wanted)) {
                if (exact != null) {
                    return null; // ambiguous
                }
                exact = lead;
            } else if (leadName.split("\\s+")[0].equals(wantedFirst)) {
                firstOnly = lead;
                firstCount++;
            }
        }
        if (exact != null) {
            return exact;
        }
        return firstCount == 1 ? firstOnly : null;
    }

    private Lead recoveredLead(Long tenantId, String statedName) {
        String slug = statedName == null ? "unknown"
                : statedName.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        String waUser = "orphan:" + slug;
        Lead existing = leadRepository.findByTenantIdAndWaUser(tenantId, waUser).orElse(null);
        if (existing != null) {
            return existing;
        }
        Lead lead = new Lead();
        lead.setTenantId(tenantId);
        lead.setWaUser(waUser);
        lead.setName(statedName == null ? "Unknown customer" : statedName.trim());
        lead.setStatus(LeadStatus.INTERESTED);
        lead.setLeadType(LeadType.WARM);
        lead.setChannel("whatsapp");
        lead.setReferralSource("Recovered chat");
        lead.setCreatedAt(Instant.now());
        lead.setLastMessageAt(Instant.now());
        return leadRepository.save(lead);
    }

    static String statedName(String question) {
        return com.clinicbot.service.RecoveredChatMergeService.statedName(question);
    }
}
