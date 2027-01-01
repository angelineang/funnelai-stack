package com.clinicbot.controller;

import com.clinicbot.domain.KnowledgeDocument;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.DocumentTextExtractor;
import com.clinicbot.service.KnowledgeIngestService;
import com.clinicbot.service.KnowledgeUploadService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.RagService;
import com.clinicbot.service.WhatsAppInboundService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AskController {

    private final RagService ragService;
    private final WhatsAppInboundService whatsAppInboundService;
    private final KnowledgeIngestService knowledgeIngestService;
    private final KnowledgeUploadService knowledgeUploadService;
    private final DocumentTextExtractor documentTextExtractor;
    private final PortalAuthService portalAuthService;

    public AskController(RagService ragService,
                         WhatsAppInboundService whatsAppInboundService,
                         KnowledgeIngestService knowledgeIngestService,
                         KnowledgeUploadService knowledgeUploadService,
                         DocumentTextExtractor documentTextExtractor,
                         PortalAuthService portalAuthService) {
        this.ragService = ragService;
        this.whatsAppInboundService = whatsAppInboundService;
        this.knowledgeIngestService = knowledgeIngestService;
        this.knowledgeUploadService = knowledgeUploadService;
        this.documentTextExtractor = documentTextExtractor;
        this.portalAuthService = portalAuthService;
    }

    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestHeader(value = "Authorization", required = false) String authorization,
                                   @RequestBody Map<String, String> body) {
        String tenantCode = body == null ? null : body.get("tenantCode");
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String question = body.get("question");
        String waUser = body.get("waUser");
        if (waUser == null || waUser.trim().isEmpty()) {
            waUser = "demo-user";
        }
        waUser = waUser.trim();
        RagService.AskResult result = ragService.ask(tenant, waUser, question);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("answer", result.getAnswer());
        out.put("emotion", result.getEmotion());
        out.put("cacheHit", result.isCacheHit());
        out.put("tokensUsed", result.getTokensUsed());
        out.put("lowConfidence", result.isLowConfidence());
        out.put("confidence", result.getConfidence());
        out.put("confidenceBand", result.getConfidenceBand());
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
    public Map<String, Object> ingest(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, body.get("tenantCode"));
        KnowledgeIngestService.IngestResult result = knowledgeIngestService.ingestTextResult(
                tenant, body.get("title"), body.get("content"), body.get("source"), null, null);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("status", "ok");
        out.put("chunks", result.getChunks());
        putIngestResult(out, result);
        return out;
    }

    /** Duplicate/replace outcome so Train the bot can warn instead of silently duplicating. */
    private static void putIngestResult(Map<String, Object> out,
                                        KnowledgeIngestService.IngestResult result) {
        out.put("duplicate", Boolean.valueOf(result.isDuplicate()));
        out.put("replacedChunks", Integer.valueOf(result.getReplacedChunks()));
        out.put("version", Integer.valueOf(result.getVersion()));
        out.put("documentHash", result.getDocumentHash());
        out.put("effectiveAt", result.getEffectiveAt() == null ? null : result.getEffectiveAt().toString());
        if (result.getWarning() != null) {
            out.put("warning", result.getWarning());
        }
        out.put("conflicts", result.getConflicts());
        out.put("supersededChunks", Integer.valueOf(result.getSupersededChunks()));
    }

    @PostMapping("/ingest/file")
    public Map<String, Object> ingestFile(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @RequestParam String tenantCode,
                                          @RequestParam(required = false) String title,
                                          @RequestParam(required = false) String replaceDocumentKey,
                                          @RequestParam("file") MultipartFile file) {
        String filename = file.getOriginalFilename() == null ? "upload.txt" : file.getOriginalFilename();
        if (file.getSize() > 15L * 1024L * 1024L) {
            throw new IllegalArgumentException("That file is larger than 15 MB.");
        }
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String usedTitle = title == null || title.trim().isEmpty() ? filename : title;
        KnowledgeDocument pending = knowledgeUploadService.begin(tenant, usedTitle, filename, file.getSize());
        try {
            byte[] bytes = file.getBytes();
            knowledgeUploadService.rememberSize(pending, bytes == null ? 0 : bytes.length);
            knowledgeUploadService.rememberFile(pending, filename, bytes);
            String content = documentTextExtractor.extract(filename, bytes);
            KnowledgeIngestService.IngestResult result =
                    knowledgeUploadService.completeResult(tenant, pending, usedTitle, content, filename, replaceDocumentKey);
            Map<String, Object> out = new HashMap<String, Object>();
            out.put("status", "ok");
            out.put("title", usedTitle);
            out.put("chunks", result.getChunks());
            putIngestResult(out, result);
            return out;
        } catch (RuntimeException ex) {
            knowledgeUploadService.fail(pending, ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            knowledgeUploadService.fail(pending, ex.getMessage());
            throw new IllegalArgumentException(KnowledgeUploadService.failureMessage(ex.getMessage()));
        }
    }
}
