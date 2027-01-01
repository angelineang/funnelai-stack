package com.clinicbot.service;

import com.clinicbot.config.QwenProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Optional second-stage reranker. RERANK_PROVIDER is dashscope, cohere or jina; blank turns it off.
 * Every failure returns null so the caller keeps the existing BM25 order.
 */
@Service
public class RerankService {

    private static final Logger log = LoggerFactory.getLogger(RerankService.class);

    /** International DashScope (matches QWEN_BASE_URL region used in Malaysia). */
    private static final String DASHSCOPE_URL =
            "https://dashscope-intl.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank";
    private static final String COHERE_URL = "https://api.cohere.com/v2/rerank";
    private static final String JINA_URL = "https://api.jina.ai/v1/rerank";

    /** Prefer qwen3-rerank on intl; gte-rerank-v2 is often China-region only. */
    private static final String DEFAULT_DASHSCOPE_MODEL = "qwen3-rerank";

    private final QwenProperties qwenProperties;
    private final RestTemplate restTemplate;

    @Value("${RERANK_PROVIDER:}")
    private String provider;
    @Value("${RERANK_MODEL:}")
    private String model;
    @Value("${RERANK_URL:}")
    private String url;
    @Value("${COHERE_API_KEY:}")
    private String cohereKey;
    @Value("${JINA_API_KEY:}")
    private String jinaKey;

    private volatile String lastError = "";

    // Auxiliary metering since process start. Rerank tokens are estimated from the
    // text actually sent (providers do not return a consistent usage block), and are
    // kept out of chat_log.tokens_used so LLM cost reporting is not distorted.
    private final AtomicLong calls = new AtomicLong();
    private final AtomicLong failures = new AtomicLong();
    private final AtomicLong documentsRanked = new AtomicLong();
    private final AtomicLong estimatedTokens = new AtomicLong();
    private final AtomicLong totalLatencyMs = new AtomicLong();

    /** Per-reply rerank usage accumulated on the calling thread until consumed at save. */
    public static class TurnUsage {
        public int calls;
        public int failures;
        public int documents;
        public long estimatedTokens;
        public long latencyMs;
    }

    private final ThreadLocal<TurnUsage> turnUsage = new ThreadLocal<TurnUsage>();

    /** Drop any unconsumed usage (new turn, draft, or probe) so it is never misattributed. */
    public void clearTurnUsage() {
        turnUsage.remove();
    }

    /** Take and clear this thread's accumulated rerank usage for persisting on the reply row. */
    public TurnUsage consumeTurnUsage() {
        TurnUsage usage = turnUsage.get();
        turnUsage.remove();
        return usage == null ? new TurnUsage() : usage;
    }

    private void recordTurnUsage(int documents, long estimated, long latency, boolean failed) {
        TurnUsage usage = turnUsage.get();
        if (usage == null) {
            usage = new TurnUsage();
            turnUsage.set(usage);
        }
        usage.calls++;
        if (failed) {
            usage.failures++;
        }
        usage.documents += Math.max(0, documents);
        usage.estimatedTokens += Math.max(0L, estimated);
        usage.latencyMs += Math.max(0L, latency);
    }

    public RerankService(QwenProperties qwenProperties, RestTemplateBuilder builder) {
        this.qwenProperties = qwenProperties;
        // Tiered routing only sends complex questions here, and a slow rerank must
        // never hold the reply: 3s read budget, then caller keeps vector order.
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(1))
                .setReadTimeout(Duration.ofSeconds(3))
                .build();
    }

    /** Configured provider name (dashscope/cohere/jina), empty when not set. Never a key. */
    public String providerName() {
        return provider();
    }

    public boolean enabled() {
        String p = provider();
        return ("dashscope".equals(p) && has(qwenProperties.getApiKey()))
                || ("cohere".equals(p) && has(cohereKey))
                || ("jina".equals(p) && has(jinaKey));
    }

    public String lastError() {
        return lastError == null ? "" : lastError;
    }

    public long calls() { return calls.get(); }
    public long failures() { return failures.get(); }
    public long documentsRanked() { return documentsRanked.get(); }
    public long estimatedTokens() { return estimatedTokens.get(); }
    public long averageLatencyMs() {
        long n = calls.get();
        return n == 0 ? 0L : totalLatencyMs.get() / n;
    }

    /** Rough token estimate for metering only: ~4 chars per token, CJK counts heavier. */
    static long estimateTokens(String query, List<String> documents) {
        long chars = query == null ? 0L : query.length();
        if (documents != null) {
            for (int i = 0; i < documents.size(); i++) {
                String doc = documents.get(i);
                chars += doc == null ? 0L : doc.length();
            }
        }
        return Math.max(1L, chars / 4L);
    }

    public String resolvedModel() {
        if (has(model)) {
            return model.trim();
        }
        if ("dashscope".equals(provider())) {
            return DEFAULT_DASHSCOPE_MODEL;
        }
        if ("cohere".equals(provider())) {
            return "rerank-multilingual-v3.0";
        }
        if ("jina".equals(provider())) {
            return "jina-reranker-v2-base-multilingual";
        }
        return "";
    }

    /** One reranked document: original index plus provider relevance score (may be null). */
    public static final class Scored {
        public final int index;
        public final Double score;

        Scored(int index, Double score) {
            this.index = index;
            this.score = score;
        }
    }

    /** Document indexes, best first, at most topN. Null when disabled or the call failed. */
    public List<Integer> rank(String query, List<String> documents, int topN) {
        List<Scored> scored = rankScored(query, documents, topN);
        if (scored == null) {
            return null;
        }
        List<Integer> out = new ArrayList<Integer>();
        for (Scored item : scored) {
            out.add(Integer.valueOf(item.index));
        }
        return out;
    }

    /**
     * Same call as {@link #rank}, keeping each provider relevance score so the
     * staff trace can show why a passage ranked where it did. Null when
     * disabled or the call failed; scores are null when a provider omits them.
     */
    @SuppressWarnings("unchecked")
    public List<Scored> rankScored(String query, List<String> documents, int topN) {
        lastError = "";
        if (!enabled() || documents == null || documents.isEmpty() || topN < 1) {
            lastError = "disabled or empty documents";
            return null;
        }
        String p = provider();
        long startedMs = System.currentTimeMillis();
        boolean failed = false;
        long estimated = estimateTokens(query, documents);
        calls.incrementAndGet();
        documentsRanked.addAndGet(documents.size());
        estimatedTokens.addAndGet(estimated);
        try {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            String endpoint;
            String key;
            if ("dashscope".equals(p)) {
                endpoint = has(url) ? url : DASHSCOPE_URL;
                key = qwenProperties.getApiKey();
                body.put("model", resolvedModel());
                Map<String, Object> input = new LinkedHashMap<String, Object>();
                input.put("query", query);
                input.put("documents", documents);
                body.put("input", input);
                Map<String, Object> params = new LinkedHashMap<String, Object>();
                params.put("top_n", topN);
                params.put("return_documents", false);
                body.put("parameters", params);
            } else {
                boolean cohere = "cohere".equals(p);
                endpoint = has(url) ? url : (cohere ? COHERE_URL : JINA_URL);
                key = cohere ? cohereKey : jinaKey;
                body.put("model", resolvedModel());
                body.put("query", query);
                body.put("documents", documents);
                body.put("top_n", topN);
            }
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(key.trim());
            Map<String, Object> response = restTemplate.postForObject(
                    endpoint, new HttpEntity<Map<String, Object>>(body, headers), Map.class);
            if (response != null && response.get("code") != null) {
                lastError = String.valueOf(response.get("code")) + ": " + String.valueOf(response.get("message"));
                failures.incrementAndGet();
                failed = true;
                log.warn("rerank via {} rejected: {}", p, lastError);
                return null;
            }
            List<Scored> indexes = readScored(response, documents.size());
            if (indexes == null) {
                lastError = "empty or unreadable results";
                failures.incrementAndGet();
                failed = true;
            }
            return indexes;
        } catch (RestClientResponseException ex) {
            failures.incrementAndGet();
            failed = true;
            lastError = "HTTP " + ex.getRawStatusCode() + " " + clip(ex.getResponseBodyAsString(), 240);
            log.warn("rerank via {} failed: {}", p, lastError);
            return null;
        } catch (RuntimeException ex) {
            failures.incrementAndGet();
            failed = true;
            lastError = ex.getClass().getSimpleName() + ": " + String.valueOf(ex.getMessage());
            log.warn("rerank via {} failed: {}", p, lastError);
            return null;
        } finally {
            long latency = Math.max(0L, System.currentTimeMillis() - startedMs);
            totalLatencyMs.addAndGet(latency);
            recordTurnUsage(documents.size(), estimated, latency, failed);
        }
    }

    /** DashScope nests results under output; Cohere and Jina return them at the top level. */
    @SuppressWarnings("unchecked")
    static List<Scored> readScored(Map<String, Object> response, int documentCount) {
        if (response == null) {
            return null;
        }
        Object results = response.get("results");
        if (results == null && response.get("output") instanceof Map) {
            results = ((Map<String, Object>) response.get("output")).get("results");
        }
        if (!(results instanceof List)) {
            return null;
        }
        List<Scored> out = new ArrayList<Scored>();
        List<Integer> seen = new ArrayList<Integer>();
        for (Object item : (List<Object>) results) {
            if (!(item instanceof Map)) {
                continue;
            }
            Map<String, Object> row = (Map<String, Object>) item;
            Object index = row.get("index");
            if (index instanceof Number) {
                int i = ((Number) index).intValue();
                if (i >= 0 && i < documentCount && !seen.contains(Integer.valueOf(i))) {
                    seen.add(Integer.valueOf(i));
                    Object score = row.get("relevance_score");
                    out.add(new Scored(i, score instanceof Number
                            ? Double.valueOf(((Number) score).doubleValue()) : null));
                }
            }
        }
        return out.isEmpty() ? null : out;
    }

    private String provider() {
        return provider == null ? "" : provider.trim().toLowerCase();
    }

    private static boolean has(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return "";
        }
        String trimmed = value.replace('\n', ' ').trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max) + "…";
    }
}
