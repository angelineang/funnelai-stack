package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.RagService;
import com.clinicbot.service.TenantService;
import com.clinicbot.service.WhatsAppInboundService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AskController {

    private final TenantService tenantService;
    private final RagService ragService;
    private final WhatsAppInboundService whatsAppInboundService;

    public AskController(TenantService tenantService,
                         RagService ragService,
                         WhatsAppInboundService whatsAppInboundService) {
        this.tenantService = tenantService;
        this.ragService = ragService;
        this.whatsAppInboundService = whatsAppInboundService;
    }

    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody Map<String, String> body) {
        String tenantCode = body.get("tenantCode");
        String question = body.get("question");
        String waUser = body.get("waUser");
        if (waUser == null) {
            waUser = "demo-user";
        }
        Tenant tenant = tenantService.requireByCode(tenantCode);
        RagService.AskResult result = ragService.ask(tenant, waUser, question);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("answer", result.getAnswer());
        out.put("emotion", result.getEmotion());
        out.put("cacheHit", result.isCacheHit());
        out.put("tokensUsed", result.getTokensUsed());
        out.put("lowConfidence", result.isLowConfidence());
        return out;
    }

    @PostMapping("/demo/whatsapp")
    public Map<String, Object> demoWhatsapp(@RequestBody Map<String, String> body) {
        String to = body.get("to");
        String from = body.get("from");
        String text = body.get("text");
        if (to == null) to = "60123456789";
        if (from == null) from = "60119998888";
        RagService.AskResult result = whatsAppInboundService.processIncoming(to, from, text);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("answer", result.getAnswer());
        out.put("emotion", result.getEmotion());
        out.put("cacheHit", result.isCacheHit());
        out.put("leadType", result.getLeadType());
        out.put("handover", result.isHandover());
        out.put("tags", result.getTags());
        out.put("botPaused", result.isBotPaused());
        return out;
    }

    @PostMapping("/ingest")
    public Map<String, Object> ingest(@RequestBody Map<String, String> body) {
        Tenant tenant = tenantService.requireByCode(body.get("tenantCode"));
        ragService.ingest(tenant, body.get("title"), body.get("content"), body.get("source"));
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("status", "ok");
        return out;
    }

    @PostMapping("/ingest/file")
    public Map<String, Object> ingestFile(@RequestParam String tenantCode,
                                          @RequestParam String title,
                                          @RequestParam("file") MultipartFile file) throws java.io.IOException {
        String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!filename.endsWith(".txt")) {
            throw new IllegalArgumentException("Only .txt files are accepted");
        }
        Tenant tenant = tenantService.requireByCode(tenantCode);
        String content = new String(file.getBytes(), StandardCharsets.UTF_8);
        ragService.ingest(tenant, title, content, filename);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("status", "ok");
        out.put("title", title);
        return out;
    }
}
