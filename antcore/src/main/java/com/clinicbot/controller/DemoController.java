package com.clinicbot.controller;

import com.clinicbot.service.OpenAiClientService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class DemoController {

    private final OpenAiClientService openAiClientService;

    public DemoController(OpenAiClientService openAiClientService) {
        this.openAiClientService = openAiClientService;
    }

    @GetMapping("/api/status")
    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("app", "clinic-whatsapp-bot");
        out.put("server", "embedded-tomcat");
        out.put("aiProvider", openAiClientService.provider());
        out.put("demo", "http://localhost:8080/");
        out.put("note", "MOCK means mock answers are on. Set OPENAI_API_KEY and APP_MOCK_AI=false to use ChatGPT.");
        return out;
    }
}
