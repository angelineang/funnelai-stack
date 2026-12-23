package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Merges a recovered "orphan:{slug}" conversation (chat rows written before
 * WhatsApp username/BSUID identity was captured, e.g. Darryl's thread shown
 * as "Unknown customer") into the real CRM lead for the same person, so
 * Chatbot, CRM and retry-delivery all use one session with the linked
 * @username / BSUID instead of a duplicate unknown thread.
 *
 * A recovered thread matches a lead when the customer stated that lead's
 * name in the thread ("I m Darryl", "I'm Darryl"), or the recovered lead's
 * WhatsApp username starts with the lead's first name (darryldrazen ->
 * Darryl), unique in the tenant. Ambiguous matches are left alone.
 */
@Service
public class RecoveredChatMergeService {

    private static final Logger log = LoggerFactory.getLogger(RecoveredChatMergeService.class);
    private static final Pattern STATED_NAME = Pattern.compile(
            "(?i)\\b(?:i'm|i\\s*m|im|i am|my name is|this is)\\s+([A-Za-z][A-Za-z'\\-]{1,40}(?:\\s+[A-Za-z][A-Za-z'\\-]{1,40})?)");

    private final ChatLogRepository chatLogRepository;
    private final LeadRepository leadRepository;

    public RecoveredChatMergeService(ChatLogRepository chatLogRepository,
                                     LeadRepository leadRepository) {
        this.chatLogRepository = chatLogRepository;
        this.leadRepository = leadRepository;
    }

    public static String statedName(String question) {
        if (question == null) {
            return null;
        }
        Matcher m = STATED_NAME.matcher(question);
        if (!m.find()) {
            return null;
        }
        String name = m.group(1).trim();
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

    static boolean isRecoveredKey(String waUser) {
        return waUser != null && waUser.startsWith("orphan:");
    }

    /** Startup sweep: merge every recovered thread that now matches a lead. */
    @Transactional
    public int mergeAllRecovered() {
        int merged = 0;
        for (Lead orphan : leadRepository.findByWaUserStartingWith("orphan:")) {
            try {
                if (mergeRecovered(orphan)) {
                    merged++;
                }
            } catch (RuntimeException ex) {
                log.warn("Recovered chat merge skipped for {}: {}",
                        orphan.getWaUser(), ex.getMessage());
            }
        }
        return merged;
    }

    /**
     * After a username inbound links BSUID/@username onto the real lead,
     * pull any recovered thread for that person into the same session.
     */
    @Transactional
    public int mergeRecoveredInto(Lead target) {
        if (target == null || target.getTenantId() == null
                || isRecoveredKey(target.getWaUser())) {
            return 0;
        }
        int merged = 0;
        for (Lead orphan : leadRepository.findByTenantIdOrderByLastMessageAtDesc(target.getTenantId())) {
            if (!isRecoveredKey(orphan.getWaUser())
                    || (orphan.getId() != null && orphan.getId().equals(target.getId()))) {
                continue;
            }
            if (matchesLead(orphan, target)) {
                merge(orphan, target);
                merged++;
            }
        }
        return merged;
    }

    /** Merge one recovered lead into its matched CRM lead, if unique. */
    @Transactional
    public boolean mergeRecovered(Lead orphan) {
        if (orphan == null || !isRecoveredKey(orphan.getWaUser())) {
            return false;
        }
        Lead target = matchLead(orphan);
        if (target == null) {
            return false;
        }
        merge(orphan, target);
        return true;
    }

    private boolean matchesLead(Lead orphan, Lead target) {
        if (target.getName() == null) {
            return false;
        }
        String username = orphan.getWaUsername();
        if (username != null && target.getWaUsername() != null
                && username.equalsIgnoreCase(target.getWaUsername())) {
            return true;
        }
        String stated = statedNameInThread(orphan);
        if (stated != null && nameMatches(stated, target.getName())) {
            return true;
        }
        return username != null && usernameStartsWithFirstName(username, target.getName());
    }

    private Lead matchLead(Lead orphan) {
        String stated = statedNameInThread(orphan);
        String username = orphan.getWaUsername();
        if (stated == null && (username == null || username.trim().isEmpty())) {
            return null;
        }
        Lead exact = null;
        Lead candidate = null;
        int candidates = 0;
        for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(orphan.getTenantId())) {
            if (lead.getName() == null || isRecoveredKey(lead.getWaUser())
                    || (lead.getId() != null && lead.getId().equals(orphan.getId()))) {
                continue;
            }
            if (stated != null && lead.getName().trim().equalsIgnoreCase(stated.trim())) {
                if (exact != null) {
                    return null; // ambiguous
                }
                exact = lead;
            } else if ((stated != null && nameMatches(stated, lead.getName()))
                    || (username != null && usernameStartsWithFirstName(username, lead.getName()))) {
                candidate = lead;
                candidates++;
            }
        }
        if (exact != null) {
            return exact;
        }
        return candidates == 1 ? candidate : null;
    }

    private String statedNameInThread(Lead orphan) {
        List<ChatLog> rows = chatLogRepository
                .findByTenantIdAndWaUserOrderByCreatedAtAsc(orphan.getTenantId(), orphan.getWaUser());
        for (ChatLog row : rows) {
            String name = statedName(row.getQuestion());
            if (name != null) {
                return name;
            }
        }
        return null;
    }

    static boolean nameMatches(String stated, String leadName) {
        if (stated == null || leadName == null) {
            return false;
        }
        String a = stated.trim().toLowerCase(Locale.ROOT);
        String b = leadName.trim().toLowerCase(Locale.ROOT);
        return a.equals(b) || a.split("\\s+")[0].equals(b.split("\\s+")[0]);
    }

    static boolean usernameStartsWithFirstName(String username, String leadName) {
        if (username == null || leadName == null) {
            return false;
        }
        String first = leadName.trim().toLowerCase(Locale.ROOT).split("\\s+")[0];
        return first.length() >= 3
                && username.trim().toLowerCase(Locale.ROOT).startsWith(first);
    }

    private void merge(Lead orphan, Lead target) {
        String targetKey = target.getWaUser() != null && !target.getWaUser().trim().isEmpty()
                ? target.getWaUser().trim() : orphan.getWaUser();
        target.setWaUser(targetKey);
        Instant latest = target.getLastMessageAt();
        for (ChatLog row : chatLogRepository
                .findByTenantIdAndWaUserOrderByCreatedAtAsc(orphan.getTenantId(), orphan.getWaUser())) {
            row.setWaUser(targetKey);
            chatLogRepository.save(row);
            if (row.getCreatedAt() != null
                    && (latest == null || row.getCreatedAt().isAfter(latest))) {
                latest = row.getCreatedAt();
            }
        }
        if (blank(target.getWaBsuid())) target.setWaBsuid(orphan.getWaBsuid());
        if (blank(target.getWaUsername())) target.setWaUsername(orphan.getWaUsername());
        if (blank(target.getPhone())) target.setPhone(orphan.getPhone());
        if (blank(target.getChannel())) target.setChannel(orphan.getChannel());
        if (blank(target.getInterestTreatment())) target.setInterestTreatment(orphan.getInterestTreatment());
        if (blank(target.getMainConcern())) target.setMainConcern(orphan.getMainConcern());
        if (orphan.isHandover() && !target.isHandover()) {
            target.setHandover(Boolean.TRUE);
            target.setHandoverReason(orphan.getHandoverReason());
            target.setHandoverAt(orphan.getHandoverAt());
        }
        if (latest != null) {
            target.setLastMessageAt(latest);
        }
        leadRepository.save(target);
        leadRepository.delete(orphan);
        log.info("Merged recovered chat {} into lead {} (@{})",
                orphan.getWaUser(), targetKey, target.getWaUsername());
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
