package com.clinicbot.controller;

import com.clinicbot.config.AppProperties;
import com.clinicbot.service.OpenAiClientService;
import com.clinicbot.service.RerankService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
public class DemoController {

    private final OpenAiClientService openAiClientService;
    private final RerankService rerankService;
    private final AppProperties appProperties;

    @Value("${RERANK_PROVIDER:}")
    private String rerankProvider;

    public DemoController(OpenAiClientService openAiClientService,
                          RerankService rerankService,
                          AppProperties appProperties) {
        this.openAiClientService = openAiClientService;
        this.rerankService = rerankService;
        this.appProperties = appProperties;
    }

    @GetMapping("/api/status")
    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("app", "clinic-whatsapp-bot");
        out.put("server", "embedded-tomcat");
        out.put("aiProvider", openAiClientService.provider());
        out.put("mockAi", Boolean.valueOf(appProperties.getMockAi().isEnabled()));
        String provider = rerankProvider == null ? "" : rerankProvider.trim();
        out.put("rerankProvider", provider.isEmpty() ? "" : provider);
        out.put("rerankModel", rerankService.resolvedModel());
        out.put("rerankEnabled", Boolean.valueOf(rerankService.enabled() && !appProperties.getMockAi().isEnabled()));
        // Tiered rerank metering since process start (complex questions only).
        out.put("rerankCalls", Long.valueOf(rerankService.calls()));
        out.put("rerankFailures", Long.valueOf(rerankService.failures()));
        out.put("rerankDocumentsRanked", Long.valueOf(rerankService.documentsRanked()));
        out.put("rerankEstimatedTokens", Long.valueOf(rerankService.estimatedTokens()));
        out.put("rerankAverageLatencyMs", Long.valueOf(rerankService.averageLatencyMs()));
        out.put("demo", "http://localhost:8080/");
        out.put("note", "MOCK means mock answers are on. Set OPENAI_API_KEY and APP_MOCK_AI=false to use ChatGPT. Probe ranking at /api/status/rerank.");
        return out;
    }

    /**
     * Live smoke test: ranks two short docs. ok=true means DashScope (or other provider)
     * returned indexes and put the relevant doc first. Failures keep BM25 in RAG.
     */
    @GetMapping("/api/status/rerank")
    public Map<String, Object> rerankProbe() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        boolean configured = rerankService.enabled() && !appProperties.getMockAi().isEnabled();
        out.put("configured", Boolean.valueOf(configured));
        out.put("provider", rerankProvider == null ? "" : rerankProvider.trim());
        out.put("model", rerankService.resolvedModel());
        if (!configured) {
            out.put("ok", Boolean.FALSE);
            out.put("reason", "rerank disabled (provider/key missing or APP_MOCK_AI=true)");
            return out;
        }
        String query = "How much is a facial treatment?";
        List<String> docs = Arrays.asList(
                "Facial treatment package costs RM 300 at the clinic.",
                "The weather in Kuala Lumpur is sunny today."
        );
        List<Integer> order = rerankService.rank(query, docs, 2);
        // Probe usage is not a customer reply; never attribute it to the next turn.
        rerankService.clearTurnUsage();
        out.put("order", order);
        out.put("error", rerankService.lastError());
        if (order == null || order.isEmpty()) {
            out.put("ok", Boolean.FALSE);
            out.put("reason", "provider call failed or empty results — RAG is using BM25/vector order");
            return out;
        }
        boolean relevantFirst = order.get(0).intValue() == 0;
        out.put("ok", Boolean.valueOf(relevantFirst));
        out.put("reason", relevantFirst
                ? "provider returned indexes; relevant facial price chunk ranked first"
                : "provider returned indexes but relevant chunk was not first");
        return out;
    }
}
