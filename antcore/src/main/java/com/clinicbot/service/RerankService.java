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

    public RerankService(QwenProperties qwenProperties, RestTemplateBuilder builder) {
        this.qwenProperties = qwenProperties;
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(8))
                .build();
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

    /** Document indexes, best first, at most topN. Null when disabled or the call failed. */
    @SuppressWarnings("unchecked")
    public List<Integer> rank(String query, List<String> documents, int topN) {
        lastError = "";
        if (!enabled() || documents == null || documents.isEmpty() || topN < 1) {
            lastError = "disabled or empty documents";
            return null;
        }
        String p = provider();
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
                log.warn("rerank via {} rejected: {}", p, lastError);
                return null;
            }
            List<Integer> indexes = readIndexes(response, documents.size());
            if (indexes == null) {
                lastError = "empty or unreadable results";
            }
            return indexes;
        } catch (RestClientResponseException ex) {
            lastError = "HTTP " + ex.getRawStatusCode() + " " + clip(ex.getResponseBodyAsString(), 240);
            log.warn("rerank via {} failed: {}", p, lastError);
            return null;
        } catch (RuntimeException ex) {
            lastError = ex.getClass().getSimpleName() + ": " + String.valueOf(ex.getMessage());
            log.warn("rerank via {} failed: {}", p, lastError);
            return null;
        }
    }

    /** DashScope nests results under output; Cohere and Jina return them at the top level. */
    @SuppressWarnings("unchecked")
    private List<Integer> readIndexes(Map<String, Object> response, int documentCount) {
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
        List<Integer> out = new ArrayList<Integer>();
        for (Object item : (List<Object>) results) {
            if (!(item instanceof Map)) {
                continue;
            }
            Object index = ((Map<String, Object>) item).get("index");
            if (index instanceof Number) {
                int i = ((Number) index).intValue();
                if (i >= 0 && i < documentCount && !out.contains(Integer.valueOf(i))) {
                    out.add(Integer.valueOf(i));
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
