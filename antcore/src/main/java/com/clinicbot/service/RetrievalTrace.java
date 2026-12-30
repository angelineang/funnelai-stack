package com.clinicbot.service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Stage C staff-only "why this answer" trace.
 *
 * <p>One JSON document per bot reply, stored on {@code chat_log.retrieval_trace}
 * and shown only in the portal (tenant-scoped). Customers never see it: no
 * citation footnotes are added to WhatsApp/Messenger answers.
 *
 * <p>The builder is deliberately dependency-free (manual JSON with proper
 * escaping) so it can be unit-tested offline and can never fail a customer
 * reply because a serializer was unhappy. Snippets are clipped; full chunk
 * text stays in the knowledge base, not duplicated per message.
 */
public final class RetrievalTrace {

    /** Passages recorded per reply. The prompt keeps at most TopK; 10 is headroom. */
    static final int MAX_PASSAGES = 10;
    static final int SNIPPET_CHARS = 240;

    private RetrievalTrace() {
    }

    /**
     * Build the trace JSON for one reply. {@code passages} are the evidence
     * passages that actually entered the prompt (after trim + budget packing),
     * in prompt order. Any argument may be null/empty; the trace records that
     * honestly instead of inventing values.
     */
    public static String build(List<RagPassage> passages, String model, String routeStage,
                               String knowledgeVersion, String contextBudget,
                               double confidence, String outcome) {
        StringBuilder out = new StringBuilder(1024);
        out.append("{\"v\":1");
        out.append(",\"at\":").append(quoted(Instant.now().toString()));
        out.append(",\"outcome\":").append(quoted(blankToNull(outcome)));
        out.append(",\"model\":").append(quoted(blankToNull(model)));
        out.append(",\"route\":").append(quoted(blankToNull(routeStage)));
        out.append(",\"knowledgeVersion\":").append(quoted(blankToNull(knowledgeVersion)));
        out.append(",\"confidence\":");
        if (confidence < 0.0d || Double.isNaN(confidence)) {
            out.append("null");
        } else {
            out.append(number(confidence));
        }
        out.append(",\"contextBudget\":").append(quoted(blankToNull(contextBudget)));
        out.append(",\"passages\":[");
        int written = 0;
        if (passages != null) {
            for (int i = 0; i < passages.size() && written < MAX_PASSAGES; i++) {
                RagPassage p = passages.get(i);
                if (p == null) {
                    continue;
                }
                if (written > 0) {
                    out.append(',');
                }
                written++;
                out.append("{\"rank\":").append(written);
                out.append(",\"chunkId\":").append(p.getChunkId() == null ? "null" : p.getChunkId().toString());
                out.append(",\"title\":").append(quoted(blankToNull(p.getTitle())));
                out.append(",\"source\":").append(quoted(blankToNull(p.getSource())));
                out.append(",\"documentKey\":").append(quoted(blankToNull(p.getDocumentKey())));
                out.append(",\"section\":").append(quoted(blankToNull(p.getSectionPath())));
                out.append(",\"version\":").append(p.getVersion() == null ? "null" : p.getVersion().toString());
                out.append(",\"effectiveAt\":").append(quoted(p.getEffectiveAt() == null ? null : p.getEffectiveAt().toString()));
                out.append(",\"uploadedAt\":").append(quoted(p.getUploadedAt() == null ? null : p.getUploadedAt().toString()));
                out.append(",\"cosine\":").append(number(p.getCosine()));
                out.append(",\"keywordScore\":").append(number(p.getLexical()));
                out.append(",\"score\":").append(number(p.getScore()));
                out.append(",\"rerankScore\":").append(p.getRerankScore() == null ? "null" : number(p.getRerankScore().doubleValue()));
                out.append(",\"keyword\":").append(p.isKeyword());
                out.append(",\"neighbor\":").append(p.isNeighbor());
                out.append(",\"superseded\":").append(p.isSuperseded());
                out.append(",\"curatedMemory\":").append(p.isCuratedMemory());
                out.append(",\"memoryId\":").append(p.getMemoryId() == null ? "null" : p.getMemoryId().toString());
                out.append(",\"memoryCategory\":").append(quoted(blankToNull(p.getMemoryCategory())));
                out.append(",\"memoryVersion\":").append(p.getMemoryVersion() == null ? "null" : p.getMemoryVersion().toString());
                out.append(",\"snippet\":").append(quoted(snippet(p.getContent())));
                out.append('}');
            }
        }
        out.append("],\"memories\":[");
        int memoryWritten = 0;
        if (passages != null) {
            for (RagPassage p : passages) {
                if (p == null || !p.isCuratedMemory()) {
                    continue;
                }
                if (memoryWritten > 0) {
                    out.append(',');
                }
                memoryWritten++;
                out.append("{\"memoryId\":").append(p.getMemoryId() == null ? "null" : p.getMemoryId().toString());
                out.append(",\"category\":").append(quoted(blankToNull(p.getMemoryCategory())));
                out.append(",\"version\":").append(p.getMemoryVersion() == null ? "null" : p.getMemoryVersion().toString());
                out.append(",\"title\":").append(quoted(blankToNull(p.getTitle())));
                out.append(",\"source\":").append(quoted(blankToNull(p.getSource())));
                out.append('}');
            }
        }
        out.append("]}");
        return out.toString();
    }

    static String snippet(String content) {
        if (content == null) {
            return null;
        }
        String flat = content.replaceAll("\\s+", " ").trim();
        if (flat.isEmpty()) {
            return null;
        }
        return flat.length() <= SNIPPET_CHARS ? flat : flat.substring(0, SNIPPET_CHARS) + "…";
    }

    private static String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static String number(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return "null";
        }
        return String.format(Locale.ROOT, "%.4f", value);
    }

    private static String quoted(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                case '\b': out.append("\\b"); break;
                case '\f': out.append("\\f"); break;
                default:
                    if (c < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
            }
        }
        out.append('"');
        return out.toString();
    }
}
