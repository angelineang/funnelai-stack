package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.KnowledgeChunkRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Stores admin text in the company knowledge base. Long text is split so search can use each part.
 * The included allowance is checked here, before any row is written.
 * Demo seeding calls {@link RagService#ingest} directly and is not capped.
 */
@Service
public class KnowledgeIngestService {

    static final int PART_CHARS = 1800;
    static final int MAX_PARTS = 40;
    /** Neighboring chunks share this many characters so a sentence cut at the boundary is still in the next chunk. */
    static final int OVERLAP_CHARS = 200;

    private final RagService ragService;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final SubscriptionBillingService subscriptionBillingService;

    public KnowledgeIngestService(RagService ragService,
                                  KnowledgeChunkRepository knowledgeChunkRepository,
                                  SubscriptionBillingService subscriptionBillingService) {
        this.ragService = ragService;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.subscriptionBillingService = subscriptionBillingService;
    }

    public int ingestText(Tenant tenant, String title, String content, String source) {
        return ingestText(tenant, title, content, source, null);
    }

    public int ingestText(Tenant tenant, String title, String content, String source, String documentKey) {
        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) {
            throw new IllegalArgumentException("Add a title for this knowledge.");
        }
        if (cleanTitle.length() > 220) {
            cleanTitle = cleanTitle.substring(0, 220);
        }
        List<String> parts = split(content);
        String cleanSource = source == null || source.trim().isEmpty() ? "manual" : source.trim();
        if (cleanSource.length() > 255) {
            cleanSource = cleanSource.substring(0, 255);
        }
        long stored = knowledgeChunkRepository.countByTenantId(tenant.getId());
        KnowledgeQuota.requireRoom(stored, parts.size(), KnowledgeQuota.limit(tenant.getKnowledgePlan()));
        String key = documentKey == null ? "" : documentKey.trim();
        if (key.isEmpty()) {
            key = UUID.randomUUID().toString();
        } else if (key.length() > 64) {
            key = key.substring(0, 64);
        }
        for (int i = 0; i < parts.size(); i++) {
            String partTitle = parts.size() == 1 ? cleanTitle : cleanTitle + " (" + (i + 1) + ")";
            ragService.ingest(tenant, partTitle, parts.get(i), cleanSource, key, cleanTitle);
        }
        return parts.size();
    }

    static List<String> split(String content) {
        String text = content == null ? "" : content.replace('\u0000', ' ').trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("No text could be read. Type the update, or upload a file that contains text.");
        }
        List<String> parts = new ArrayList<String>();
        int start = 0;
        while (start < text.length()) {
            if (parts.size() == MAX_PARTS) {
                throw new IllegalArgumentException("That update is too long. Split it into smaller files and upload those.");
            }
            int end = Math.min(start + PART_CHARS, text.length());
            if (end < text.length()) {
                int breakAt = text.lastIndexOf('\n', end);
                if (breakAt > start + 400) {
                    end = breakAt;
                }
            }
            String part = text.substring(start, end).trim();
            if (!part.isEmpty()) {
                parts.add(part);
            }
            if (end >= text.length()) {
                break;
            }
            int next = end - OVERLAP_CHARS;
            start = next > start ? next : end;
        }
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("No text could be read. Type the update, or upload a file that contains text.");
        }
        return parts;
    }
}
