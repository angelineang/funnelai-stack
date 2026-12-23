package com.clinicbot.config;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.LeadType;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.ConversationService;
import com.clinicbot.service.RecoveredChatMergeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * One-off, idempotent backfill for a WhatsApp username customer whose first
 * webhook arrived before BSUID identity capture existed, so the chat was
 * stored with wa_user null and the bot reply failed with Meta #100
 * ("parameter to is required"). Angeline supplied the original Meta payload
 * and asked to store the identity directly instead of waiting for the
 * customer to message again.
 *
 * On startup this links the payload's BSUID + @username onto the existing
 * lead (matched by BSUID, then @username, then the unique lead with that
 * first name on WhatsApp; a recovered orphan thread is the fallback, and a
 * lead is created only when none exists), merges any recovered orphan
 * thread into that lead, and — only when the identity was newly linked in
 * this run — automatically retries the old identity-failed bubble(s) once.
 * Later restarts find the identity already stored and do nothing, so no
 * duplicate lead and no duplicate send. The BSUID is never logged.
 */
@Component
@Order(100)
public class DarrylWhatsAppIdentityBackfillRunner implements CommandLineRunner {

    private static final Logger log =
            LoggerFactory.getLogger(DarrylWhatsAppIdentityBackfillRunner.class);

    // From the Meta webhook payload Angeline supplied (metadata + contacts).
    private static final String PHONE_NUMBER_ID = "1462026270330045";
    private static final String USERNAME = "darryldrazen";
    private static final String BSUID = "MY.1647876780689455";
    private static final String FIRST_NAME = "Darryl";

    private final TenantRepository tenantRepository;
    private final LeadRepository leadRepository;
    private final ChatLogRepository chatLogRepository;
    private final RecoveredChatMergeService mergeService;
    private final ConversationService conversationService;
    private final OrphanChatIdentityRunner orphanRunner;

    private final String phoneNumberId;
    private final String username;
    private final String bsuid;
    private final String firstName;

    @Autowired
    public DarrylWhatsAppIdentityBackfillRunner(TenantRepository tenantRepository,
                                                LeadRepository leadRepository,
                                                ChatLogRepository chatLogRepository,
                                                RecoveredChatMergeService mergeService,
                                                ConversationService conversationService,
                                                OrphanChatIdentityRunner orphanRunner) {
        this(tenantRepository, leadRepository, chatLogRepository, mergeService,
                conversationService, orphanRunner,
                PHONE_NUMBER_ID, USERNAME, BSUID, FIRST_NAME);
    }

    DarrylWhatsAppIdentityBackfillRunner(TenantRepository tenantRepository,
                                         LeadRepository leadRepository,
                                         ChatLogRepository chatLogRepository,
                                         RecoveredChatMergeService mergeService,
                                         ConversationService conversationService,
                                         OrphanChatIdentityRunner orphanRunner,
                                         String phoneNumberId, String username,
                                         String bsuid, String firstName) {
        this.tenantRepository = tenantRepository;
        this.leadRepository = leadRepository;
        this.chatLogRepository = chatLogRepository;
        this.mergeService = mergeService;
        this.conversationService = conversationService;
        this.orphanRunner = orphanRunner;
        this.phoneNumberId = phoneNumberId;
        this.username = username;
        this.bsuid = bsuid;
        this.firstName = firstName;
    }

    @Override
    public void run(String... args) {
        try {
            backfill();
        } catch (RuntimeException ex) {
            // Never block startup (or leak the identity) over a one-off backfill.
            log.warn("WhatsApp username identity backfill skipped: {}", ex.getMessage());
        }
    }

    /** Returns true when the identity was newly linked in this run. */
    boolean backfill() {
        Tenant tenant = resolveTenant();
        if (tenant == null) {
            log.warn("WhatsApp username identity backfill: tenant for payload phone number not found");
            return false;
        }
        // Recovered orphan rows/threads first, so the failed bubble is in
        // the real lead's thread before we link identity and retry it.
        if (orphanRunner != null) {
            orphanRunner.run();
        }

        List<Lead> candidates = findCandidates(tenant);
        Lead target = chooseCanonical(tenant, candidates);
        boolean created = false;
        if (target == null) {
            target = new Lead();
            target.setTenantId(tenant.getId());
            target.setWaUser(bsuid);
            target.setName(firstName);
            target.setStatus(LeadStatus.INTERESTED);
            target.setLeadType(LeadType.WARM);
            target.setChannel("whatsapp");
            target.setReferralSource("WhatsApp username");
            target.setCreatedAt(Instant.now());
            target.setLastMessageAt(Instant.now());
            created = true;
            candidates.add(target);
        }

        if (!blank(target.getWaBsuid()) && !bsuid.equals(target.getWaBsuid().trim())) {
            log.warn("WhatsApp username identity backfill: lead {} already has a different "
                    + "BSUID linked; not overwriting", target.getId());
            return false;
        }
        if (!blank(target.getWaUsername())
                && !username.equalsIgnoreCase(target.getWaUsername().trim())) {
            log.warn("WhatsApp username identity backfill: lead {} already has a different "
                    + "@username linked; not overwriting", target.getId());
            return false;
        }

        boolean newlyLinked = created || blank(target.getWaBsuid()) || blank(target.getWaUsername());
        boolean nameFixed = blank(target.getName())
                || "Unknown customer".equalsIgnoreCase(target.getName().trim());
        if (newlyLinked || nameFixed) {
            target.setWaBsuid(bsuid);
            target.setWaUsername(username);
            if (nameFixed) {
                target.setName(firstName);
            }
            if (blank(target.getChannel())) {
                target.setChannel("whatsapp");
            }
            target = leadRepository.save(target);
            if (newlyLinked) {
                log.info("Linked WhatsApp username identity (@{}) to lead {}",
                        username, target.getId());
            }
        }

        // Merge/delete every duplicate Darryl / Unknown-customer WhatsApp
        // thread (recovered orphan, stated-name thread, or empty duplicate
        // session) into the canonical lead, so Chatbot shows one session
        // with the actual @username and no empty thread.
        int merged = 0;
        for (Lead duplicate : candidates) {
            if (duplicate == target
                    || (duplicate.getId() != null && duplicate.getId().equals(target.getId()))) {
                continue;
            }
            if (!blank(duplicate.getWaBsuid())
                    && !bsuid.equals(duplicate.getWaBsuid().trim())) {
                log.warn("WhatsApp username identity backfill: duplicate lead {} has a "
                        + "different BSUID; left alone", duplicate.getId());
                continue;
            }
            if (!blank(duplicate.getWaUsername())
                    && !username.equalsIgnoreCase(duplicate.getWaUsername().trim())) {
                log.warn("WhatsApp username identity backfill: duplicate lead {} has a "
                        + "different @username; left alone", duplicate.getId());
                continue;
            }
            if (mergeService.mergeThreadInto(duplicate, target)) {
                merged++;
            }
        }
        // Any recovered orphan thread the candidate scan could not attribute
        // still folds in through the generic matcher.
        merged += mergeService.mergeRecoveredInto(target);
        if (merged > 0) {
            log.info("Merged {} duplicate WhatsApp thread(s) into lead {} (@{})",
                    merged, target.getId(), username);
            // Canonical name/identity may have been filled by a merge.
            if (blank(target.getName())
                    || "Unknown customer".equalsIgnoreCase(target.getName().trim())) {
                target.setName(firstName);
            }
            target.setWaBsuid(bsuid);
            target.setWaUsername(username);
            target.setChannel("whatsapp");
            target = leadRepository.save(target);
        }
        // Repair the empty-thread state: an earlier merge folded this
        // WhatsApp thread into the same person's Facebook lead (Darryl Lim),
        // stranding the rows under the Messenger PSID and copying @username
        // onto that lead, while the WhatsApp lead created here stayed empty.
        // Pull the WhatsApp rows back and clear the identity off the
        // other-channel lead. Idempotent: nothing stranded, nothing moves.
        int reclaimed = reclaimStrandedWhatsAppRows(tenant, target);
        if (reclaimed > 0) {
            log.info("Reclaimed {} stranded WhatsApp row(s) into lead {} (@{})",
                    reclaimed, target.getId(), username);
        }
        Lead finalLead = leadRepository.findByTenantIdAndWaBsuid(tenant.getId(), bsuid)
                .orElse(target);

        if (newlyLinked || merged > 0 || reclaimed > 0) {
            retryIdentityFailedBubbles(tenant, finalLead);
        }
        return newlyLinked || merged > 0 || reclaimed > 0;
    }

    /**
     * Move this customer's WhatsApp chat rows back under the canonical
     * WhatsApp session key from wherever an earlier cross-channel merge
     * stranded them: the BSUID key itself, a recovered orphan key, or a
     * Facebook/Instagram lead carrying this @username/BSUID. Genuine
     * Messenger rows (mid external ids, no WhatsApp markers) stay put.
     */
    private int reclaimStrandedWhatsAppRows(Tenant tenant, Lead target) {
        String targetKey = blank(target.getWaUser()) ? bsuid : target.getWaUser().trim();
        int moved = 0;
        Instant latest = target.getLastMessageAt();
        if (!bsuid.equals(targetKey)) {
            for (ChatLog row : rows(tenant, bsuid)) {
                latest = moveRow(row, targetKey, latest);
                moved++;
            }
        }
        for (String orphanKey : new String[] {"orphan:unknown",
                "orphan:" + firstName.toLowerCase(Locale.ROOT)}) {
            if (orphanKey.equals(targetKey)) continue;
            for (ChatLog row : rows(tenant, orphanKey)) {
                if (isWhatsAppRow(row)) {
                    latest = moveRow(row, targetKey, latest);
                    moved++;
                }
            }
        }
        List<Lead> all = leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        if (all != null) {
            for (Lead other : all) {
                if (other == target
                        || (other.getId() != null && other.getId().equals(target.getId()))
                        || RecoveredChatMergeService.isWhatsAppLead(other)) {
                    continue;
                }
                boolean carriesIdentity = bsuid.equals(trim(other.getWaBsuid()))
                        || username.equalsIgnoreCase(trim(other.getWaUsername()));
                if (!carriesIdentity) continue;
                for (ChatLog row : rows(tenant, other.getWaUser())) {
                    if (isWhatsAppRow(row)) {
                        latest = moveRow(row, targetKey, latest);
                        moved++;
                    }
                }
                // @username/BSUID belong to the WhatsApp lead only; leaving
                // them on the Facebook lead showed @username on Messenger
                // and routed new WhatsApp messages into that thread.
                if (bsuid.equals(trim(other.getWaBsuid()))) other.setWaBsuid(null);
                if (username.equalsIgnoreCase(trim(other.getWaUsername()))) {
                    other.setWaUsername(null);
                }
                leadRepository.save(other);
            }
        }
        if (moved > 0 && latest != null
                && (target.getLastMessageAt() == null
                        || latest.isAfter(target.getLastMessageAt()))) {
            target.setLastMessageAt(latest);
            leadRepository.save(target);
        }
        return moved;
    }

    private List<ChatLog> rows(Tenant tenant, String waUser) {
        if (blank(waUser)) return java.util.Collections.emptyList();
        List<ChatLog> found = chatLogRepository
                .findByTenantIdAndWaUserOrderByCreatedAtAsc(tenant.getId(), waUser);
        return found == null ? java.util.Collections.<ChatLog>emptyList() : found;
    }

    private Instant moveRow(ChatLog row, String targetKey, Instant latest) {
        row.setWaUser(targetKey);
        chatLogRepository.save(row);
        return row.getCreatedAt() != null
                && (latest == null || row.getCreatedAt().isAfter(latest))
                ? row.getCreatedAt() : latest;
    }

    /** Row originated on WhatsApp, not Messenger/Instagram sync. */
    private boolean isWhatsAppRow(ChatLog row) {
        if (row == null) return false;
        if (startsWithWamid(row.getExternalId())
                || startsWithWamid(row.getOutboundExternalId())
                || isIdentityFailed(row)) {
            return true;
        }
        String stated = RecoveredChatMergeService.statedName(row.getQuestion());
        if (stated != null && firstNameMatches(stated)) return true;
        return row.getQuestion() != null
                && "I interested on your nuvo clinic promo"
                        .equalsIgnoreCase(row.getQuestion().trim());
    }

    private static boolean startsWithWamid(String id) {
        return id != null && id.trim().toLowerCase(Locale.ROOT).startsWith("wamid");
    }

    private Tenant resolveTenant() {
        Optional<Tenant> tenant = tenantRepository.findByMetaPhoneNumberId(phoneNumberId);
        if (!tenant.isPresent()) {
            tenant = tenantRepository.findByWhatsappFrom(phoneNumberId);
        }
        return tenant.orElse(null);
    }

    /**
     * Every WhatsApp lead/thread that is this person: identity/username
     * match, lead named Darryl, a thread stating "I m Darryl", or the
     * recovered "Unknown customer" thread carrying the payload message /
     * identity-failed bubble. Facebook/Instagram/comment leads are a
     * different channel session and are never merged here.
     */
    private List<Lead> findCandidates(Tenant tenant) {
        List<Lead> candidates = new ArrayList<Lead>();
        for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (!isWhatsAppLead(lead)) {
                continue;
            }
            boolean identity = bsuid.equals(trim(lead.getWaBsuid()))
                    || username.equalsIgnoreCase(trim(lead.getWaUsername()));
            boolean named = firstNameMatches(lead.getName());
            boolean unknown = lead.getName() != null
                    && "Unknown customer".equalsIgnoreCase(lead.getName().trim());
            boolean recovered = RecoveredChatMergeService.isRecoveredKey(lead.getWaUser());
            if (identity || named) {
                candidates.add(lead);
            } else if ((unknown || recovered) && threadBelongsToPerson(tenant, lead)) {
                candidates.add(lead);
            }
        }
        return candidates;
    }

    private boolean isWhatsAppLead(Lead lead) {
        String key = trim(lead.getWaUser());
        if (key == null || key.startsWith("fb-") || key.startsWith("ig-")
                || key.startsWith("system:")) {
            return false;
        }
        String channel = trim(lead.getChannel());
        return channel == null || "whatsapp".equalsIgnoreCase(channel);
    }

    private boolean threadBelongsToPerson(Tenant tenant, Lead lead) {
        for (ChatLog row : chatLogRepository.findByTenantIdAndWaUserOrderByCreatedAtAsc(
                tenant.getId(), lead.getWaUser())) {
            String stated = RecoveredChatMergeService.statedName(row.getQuestion());
            if (stated != null && firstNameMatches(stated)) {
                return true;
            }
            if (row.getQuestion() != null
                    && "I interested on your nuvo clinic promo"
                            .equalsIgnoreCase(row.getQuestion().trim())) {
                return true;
            }
            if (isIdentityFailed(row)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Canonical session: identity lead first, then the named Darryl WhatsApp
     * lead (even when its thread is still empty — the Unknown thread's chats
     * merge into it), then a stated-name thread with chats.
     */
    private Lead chooseCanonical(Tenant tenant, List<Lead> candidates) {
        Lead best = null;
        int bestScore = -1;
        for (Lead lead : candidates) {
            int score = 0;
            if (bsuid.equals(trim(lead.getWaBsuid()))) score += 100;
            if (username.equalsIgnoreCase(trim(lead.getWaUsername()))) score += 90;
            if (firstNameMatches(lead.getName())) score += 80;
            if (!RecoveredChatMergeService.isRecoveredKey(lead.getWaUser())) score += 10;
            if (chatLogRepository.existsByTenantIdAndWaUser(tenant.getId(), lead.getWaUser())) {
                score += 5;
            }
            if (score > bestScore) {
                bestScore = score;
                best = lead;
            }
        }
        return best;
    }

    private boolean firstNameMatches(String name) {
        return name != null && name.trim().toLowerCase(Locale.ROOT)
                .split("\\s+")[0].equals(firstName.toLowerCase(Locale.ROOT));
    }

    /**
     * One automatic retry of the bubble(s) that failed only because no
     * identity was linked. Runs solely in the startup that newly linked the
     * identity, so restarts never resend. A failure here leaves the manual
     * Retry send button as the fallback.
     */
    private void retryIdentityFailedBubbles(Tenant tenant, Lead lead) {
        if (lead == null || blank(lead.getWaUser())) {
            return;
        }
        int retried = 0;
        for (ChatLog row : chatLogRepository.findByTenantIdAndWaUserOrderByCreatedAtAsc(
                tenant.getId(), lead.getWaUser())) {
            if (!isIdentityFailed(row)) {
                continue;
            }
            try {
                conversationService.retryDelivery(tenant, row.getId());
                retried++;
            } catch (RuntimeException ex) {
                log.warn("Auto-retry of identity-failed bubble {} failed: {}",
                        row.getId(), ex.getMessage());
            }
        }
        if (retried > 0) {
            log.info("Auto-retried {} identity-failed bubble(s) for lead {} after "
                    + "linking @{}", retried, lead.getId(), username);
        }
    }

    static boolean isIdentityFailed(ChatLog row) {
        if (row == null || !"failed".equals(row.getDeliveryStatus())
                || !blank(row.getOutboundExternalId())) {
            return false;
        }
        String error = row.getDeliveryError() == null ? ""
                : row.getDeliveryError().toLowerCase(Locale.ROOT);
        return error.contains("parameter to")
                || error.contains("no number/identity is linked")
                || error.contains("no identity is linked")
                || error.contains("whatsapp username");
    }

    private static String trim(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
