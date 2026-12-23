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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    private static final Pattern STATED_NAME = Pattern.compile(
            "(?i)\\b(?:i'm|i am|my name is|this is)\\s+([A-Za-z][A-Za-z'\\-]{1,40}(?:\\s+[A-Za-z][A-Za-z'\\-]{1,40})?)");

    private final ChatLogRepository chatLogRepository;
    private final LeadRepository leadRepository;

    public OrphanChatIdentityRunner(ChatLogRepository chatLogRepository,
                                    LeadRepository leadRepository) {
        this.chatLogRepository = chatLogRepository;
        this.leadRepository = leadRepository;
    }

    @Override
    @Transactional
    public void run(String... args) {
        try {
            int linked = backfill();
            if (linked > 0) {
                log.info("Orphan chat identity backfill linked {} row(s).", linked);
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
            if (lead.getName() == null || lead.getWaUser() == null
                    || lead.getWaUser().startsWith("orphan:")) {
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
        if (question == null) {
            return null;
        }
        Matcher m = STATED_NAME.matcher(question);
        if (!m.find()) {
            return null;
        }
        String name = m.group(1).trim();
        // Trim trailing filler words captured after the name.
        String[] stop = {"and", "here", "from", "interested", "looking", "asking"};
        String lower = name.toLowerCase(Locale.ROOT);
        for (String word : stop) {
            if (lower.endsWith(" " + word)) {
                name = name.substring(0, name.length() - word.length() - 1).trim();
                break;
            }
        }
        return name.isEmpty() ? null : name;
    }
}
