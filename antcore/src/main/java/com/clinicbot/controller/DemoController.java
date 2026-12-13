package com.clinicbot.controller;

import com.clinicbot.config.AppProperties;
import com.clinicbot.service.OpenAiClientService;
import com.clinicbot.service.RerankService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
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
        out.put("rerankEnabled", Boolean.valueOf(rerankService.enabled() && !appProperties.getMockAi().isEnabled()));
        out.put("demo", "http://localhost:8080/");
        out.put("note", "MOCK means mock answers are on. Set OPENAI_API_KEY and APP_MOCK_AI=false to use ChatGPT.");
        return out;
    }
}
